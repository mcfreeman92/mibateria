package com.mibateria.app.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.mibateria.protocol.BatteryInfo
import com.mibateria.protocol.CalibrationFailure
import com.mibateria.protocol.CalibrationOp
import com.mibateria.protocol.CalibrationResult
import com.mibateria.protocol.CalibrationRules
import com.mibateria.protocol.JbdFrame
import com.mibateria.protocol.JbdFrameAssembler
import com.mibateria.protocol.JbdParser
import com.mibateria.protocol.JbdProtocol
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Bluetooth LE client for JBD / Xiaoxiang BMS boards.
 *
 * Most boards expose service 0xFF00 with notify characteristic 0xFF01 and write characteristic
 * 0xFF02. Some clones use a single 0xFFE1 characteristic inside service 0xFFE0 for both; that
 * layout is handled too.
 *
 * Callers must hold BLUETOOTH_SCAN / BLUETOOTH_CONNECT (Android 12+) or location (older) before
 * calling [startScan] / [connect]; a missing permission is reported through [errors].
 */
@SuppressLint("MissingPermission")
class BleBmsClient(private val context: Context) : BmsClient {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private val _connection = MutableStateFlow(ConnectionState.Disconnected)
    private val _scanning = MutableStateFlow(false)
    private val _scanResults = MutableStateFlow<List<ScannedDevice>>(emptyList())
    private val _device = MutableStateFlow<ScannedDevice?>(null)
    private val _battery = MutableStateFlow<BatteryInfo?>(null)
    private val _cells = MutableStateFlow<List<Double>>(emptyList())
    private val _hardware = MutableStateFlow<String?>(null)
    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 8)

    override val connection: StateFlow<ConnectionState> = _connection.asStateFlow()
    override val scanning: StateFlow<Boolean> = _scanning.asStateFlow()
    override val scanResults: StateFlow<List<ScannedDevice>> = _scanResults.asStateFlow()
    override val device: StateFlow<ScannedDevice?> = _device.asStateFlow()
    override val battery: StateFlow<BatteryInfo?> = _battery.asStateFlow()
    override val cells: StateFlow<List<Double>> = _cells.asStateFlow()
    override val hardwareVersion: StateFlow<String?> = _hardware.asStateFlow()
    override val errors: SharedFlow<String> = _errors.asSharedFlow()

    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private var pollJob: Job? = null
    private var writerJob: Job? = null
    private var reconnectJob: Job? = null
    private var userRequestedDisconnect = false
    private var reconnectAttempts = 0
    private var pollIntervalMs = 1_000L

    /** When true a lost link is retried indefinitely (background monitoring); otherwise a few times. */
    @Volatile var keepReconnecting = false

    private val assembler = JbdFrameAssembler()

    /** Replies a coroutine is waiting for, keyed by the command / register they answer. */
    private val waiters = ConcurrentHashMap<Int, CompletableDeferred<JbdFrame>>()
    private val calibrationLock = Mutex()

    /** While true the periodic reads are skipped so they cannot interleave with a factory-mode sequence. */
    @Volatile private var pollPaused = false
    private val writeQueue = Channel<ByteArray>(Channel.UNLIMITED)
    private val writeDone = Channel<Unit>(Channel.CONFLATED)

    // ---- Scanning -------------------------------------------------------------------------

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.scanRecord?.deviceName ?: runCatching { result.device.name }.getOrNull()
            if (name.isNullOrBlank()) return
            val found = ScannedDevice(name, result.device.address, result.rssi)
            _scanResults.update { list ->
                (list.filterNot { it.address == found.address } + found).sortedByDescending { it.rssi }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            _scanning.value = false
            _errors.tryEmit("No se pudo buscar dispositivos (código $errorCode)")
        }
    }

    override fun startScan() {
        val scanner = adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner ?: run {
            _errors.tryEmit("Bluetooth no está disponible o está apagado")
            return
        }
        if (_scanning.value) return
        _scanResults.value = emptyList()
        try {
            scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scanCallback)
            _scanning.value = true
            // Stop automatically so a forgotten scan does not drain the battery.
            scope.launch {
                delay(SCAN_TIMEOUT_MS)
                stopScan()
            }
        } catch (e: SecurityException) {
            _errors.tryEmit("Falta el permiso de Bluetooth")
        }
    }

    override fun stopScan() {
        if (!_scanning.value) return
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
        _scanning.value = false
    }

    // ---- Connection -----------------------------------------------------------------------

    override fun connect(device: ScannedDevice) {
        stopScan()
        reconnectJob?.cancel()
        teardown() // drop a previous link before opening a new one
        _battery.value = null
        _cells.value = emptyList()
        userRequestedDisconnect = false
        reconnectAttempts = 0
        _device.value = device
        openGatt(device)
    }

    private fun openGatt(device: ScannedDevice) {
        val remote: BluetoothDevice = try {
            adapter?.getRemoteDevice(device.address) ?: return
        } catch (e: IllegalArgumentException) {
            _errors.tryEmit("Dirección Bluetooth inválida")
            return
        }
        _connection.value = ConnectionState.Connecting
        try {
            gatt = remote.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } catch (e: SecurityException) {
            _connection.value = ConnectionState.Disconnected
            _errors.tryEmit("Falta el permiso de Bluetooth")
        }
    }

    override fun disconnect() {
        userRequestedDisconnect = true
        reconnectJob?.cancel()
        teardown()
        _connection.value = ConnectionState.Disconnected
        _device.value = null
        _battery.value = null
        _cells.value = emptyList()
        _hardware.value = null
    }

    /** Stops the polling machinery and closes the GATT link without touching UI-visible data. */
    private fun teardown() {
        pollJob?.cancel()
        writerJob?.cancel()
        pollJob = null
        writerJob = null
        writeChar = null
        assembler.reset()
        // Drop anything queued for the previous link.
        while (writeQueue.tryReceive().isSuccess) { /* drain */ }
        gatt?.let {
            runCatching { it.disconnect() }
            runCatching { it.close() }
        }
        gatt = null
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            mainHandler.post {
                if (g !== gatt) return@post
                when (newState) {
                    BluetoothProfile.STATE_CONNECTED -> {
                        // A larger MTU lets a whole frame arrive in one notification.
                        if (!g.requestMtu(REQUESTED_MTU)) g.discoverServices()
                    }
                    BluetoothProfile.STATE_DISCONNECTED -> onLinkLost()
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            mainHandler.post { if (g === gatt) g.discoverServices() }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            mainHandler.post { if (g === gatt) onServices(g, status) }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            mainHandler.post {
                if (g !== gatt) return@post
                if (status == BluetoothGatt.GATT_SUCCESS) onReady() else fail("No se pudieron activar las notificaciones")
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            writeDone.trySend(Unit)
        }

        @Deprecated("Used on Android 12 and older")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            val value = c.value ?: return
            handleNotification(g, value)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            handleNotification(g, value)
        }
    }

    private fun onServices(g: BluetoothGatt, status: Int) {
        if (status != BluetoothGatt.GATT_SUCCESS) return fail("No se pudieron leer los servicios de la batería")
        val (notify, write) = findCharacteristics(g)
            ?: return fail("Este dispositivo no parece una batería JBD / Xiaoxiang compatible")
        writeChar = write
        if (!g.setCharacteristicNotification(notify, true)) return fail("No se pudieron activar las notificaciones")
        val cccd = notify.getDescriptor(CCCD_UUID) ?: return onReady() // some boards push without a CCCD
        val ok = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run {
                cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                g.writeDescriptor(cccd)
            }
        }
        if (!ok) fail("No se pudieron activar las notificaciones")
    }

    private fun findCharacteristics(g: BluetoothGatt): Pair<BluetoothGattCharacteristic, BluetoothGattCharacteristic>? {
        g.getService(SERVICE_FF00)?.let { service ->
            val notify = service.getCharacteristic(CHAR_FF01)
            val write = service.getCharacteristic(CHAR_FF02)
            if (notify != null && write != null) return notify to write
        }
        g.getService(SERVICE_FFE0)?.getCharacteristic(CHAR_FFE1)?.let { return it to it }
        return null
    }

    private fun onReady() {
        reconnectAttempts = 0
        _connection.value = ConnectionState.Connected
        startWriter()
        startPolling()
    }

    private fun onLinkLost() {
        teardown()
        _connection.value = ConnectionState.Disconnected
        if (userRequestedDisconnect) return
        val device = _device.value ?: return
        if (!keepReconnecting && reconnectAttempts >= MAX_RECONNECTS) {
            _errors.tryEmit("Se perdió la conexión con ${device.name}")
            _device.value = null
            return
        }
        reconnectAttempts++
        reconnectJob = scope.launch {
            delay(if (reconnectAttempts <= MAX_RECONNECTS) RECONNECT_DELAY_MS else RECONNECT_SLOW_DELAY_MS)
            if (!userRequestedDisconnect) openGatt(device)
        }
    }

    private fun fail(message: String) {
        _errors.tryEmit(message)
        disconnect()
    }

    // ---- Traffic --------------------------------------------------------------------------

    private fun handleNotification(g: BluetoothGatt, value: ByteArray) {
        mainHandler.post {
            if (g !== gatt) return@post
            assembler.feed(value).forEach(::onFrame)
        }
    }

    private fun onFrame(frame: JbdFrame) {
        waiters.remove(frame.command)?.complete(frame)
        when (frame.command) {
            JbdProtocol.CMD_BASIC_INFO -> if (frame.isOk) JbdParser.parseBasicInfo(frame.data)?.let { _battery.value = it }
            JbdProtocol.CMD_CELL_VOLTAGES -> if (frame.isOk) JbdParser.parseCellVoltages(frame.data)?.let { _cells.value = it }
            JbdProtocol.CMD_HARDWARE_VERSION -> if (frame.isOk) _hardware.value = JbdParser.parseHardwareVersion(frame.data)
            JbdProtocol.CMD_MOS_CONTROL -> {
                if (!frame.isOk) _errors.tryEmit("La batería rechazó el comando")
                enqueue(JbdProtocol.readRequest(JbdProtocol.CMD_BASIC_INFO)) // refresh FET state right away
            }
        }
    }

    private fun enqueue(frame: ByteArray) {
        writeQueue.trySend(frame)
    }

    /** Android allows one outstanding GATT write; wait for each completion before sending the next. */
    private fun startWriter() {
        writerJob?.cancel()
        writerJob = scope.launch {
            for (frame in writeQueue) {
                val g = gatt
                val c = writeChar
                if (g == null || c == null) continue
                writeDone.tryReceive() // clear a stale completion
                if (write(g, c, frame)) withTimeoutOrNull(WRITE_TIMEOUT_MS) { writeDone.receive() }
            }
        }
    }

    private fun write(g: BluetoothGatt, c: BluetoothGattCharacteristic, frame: ByteArray): Boolean {
        val type = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        }
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeCharacteristic(c, frame, type) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                run {
                    c.writeType = type
                    c.value = frame
                    g.writeCharacteristic(c)
                }
            }
        } catch (e: SecurityException) {
            false
        }
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            enqueue(JbdProtocol.readRequest(JbdProtocol.CMD_HARDWARE_VERSION))
            while (isActive) {
                if (!pollPaused) {
                    enqueue(JbdProtocol.readRequest(JbdProtocol.CMD_BASIC_INFO))
                    enqueue(JbdProtocol.readRequest(JbdProtocol.CMD_CELL_VOLTAGES))
                }
                delay(pollIntervalMs)
            }
        }
    }

    override fun setMos(chargeEnabled: Boolean, dischargeEnabled: Boolean) {
        if (_connection.value != ConnectionState.Connected) return
        enqueue(JbdProtocol.mosControl(chargeEnabled, dischargeEnabled))
    }

    /** Sends [frame] and waits for the reply to [command]; null if none arrives in [timeoutMs]. */
    private suspend fun transact(frame: ByteArray, command: Int, timeoutMs: Long = REPLY_TIMEOUT_MS): JbdFrame? {
        val reply = CompletableDeferred<JbdFrame>()
        waiters[command] = reply
        enqueue(frame)
        return try {
            withTimeoutOrNull(timeoutMs) { reply.await() }
        } finally {
            waiters.remove(command, reply)
        }
    }

    private suspend fun readNow(): Pair<BatteryInfo, List<Double>>? {
        val info = transact(JbdProtocol.readRequest(JbdProtocol.CMD_BASIC_INFO), JbdProtocol.CMD_BASIC_INFO)
            ?.takeIf { it.isOk }?.let { JbdParser.parseBasicInfo(it.data) } ?: return null
        val cells = transact(JbdProtocol.readRequest(JbdProtocol.CMD_CELL_VOLTAGES), JbdProtocol.CMD_CELL_VOLTAGES)
            ?.takeIf { it.isOk }?.let { JbdParser.parseCellVoltages(it.data) } ?: emptyList()
        _battery.value = info
        _cells.value = cells
        return info to cells
    }

    override suspend fun calibrate(op: CalibrationOp): CalibrationResult = calibrationLock.withLock {
        if (_connection.value != ConnectionState.Connected) return CalibrationResult.Failed(CalibrationFailure.NotConnected)
        pollPaused = true
        var inFactoryMode = false
        try {
            // Judge safety on a fresh reading, not on the last periodic one.
            val (info, cells) = readNow() ?: return CalibrationResult.Failed(CalibrationFailure.NoData)
            CalibrationRules.precheck(op, info, cells)?.let { return CalibrationResult.Failed(it) }

            val enter = transact(JbdProtocol.enterFactoryMode(), JbdProtocol.REG_ENTER_FACTORY_MODE)
                ?: return CalibrationResult.Failed(CalibrationFailure.Timeout)
            if (!enter.isOk) return CalibrationResult.Failed(CalibrationFailure.FactoryModeRejected)
            inFactoryMode = true

            val write = transact(op.frame(), op.register) ?: return CalibrationResult.Failed(CalibrationFailure.Timeout)
            if (!write.isOk) return CalibrationResult.Failed(CalibrationFailure.WriteRejected)

            val save = transact(JbdProtocol.exitFactoryMode(save = true), JbdProtocol.REG_EXIT_FACTORY_MODE)
            if (save?.isOk != true) return CalibrationResult.Failed(CalibrationFailure.SaveFailed)
            inFactoryMode = false

            delay(SETTLE_MS)
            val (after, cellsAfter) = readNow() ?: return CalibrationResult.Failed(CalibrationFailure.Timeout)
            CalibrationRules.verify(op, after, cellsAfter)
        } finally {
            if (inFactoryMode) {
                // Something went wrong half way: leave factory mode without saving whatever was pending.
                withContext(NonCancellable) {
                    transact(JbdProtocol.exitFactoryMode(save = false), JbdProtocol.REG_EXIT_FACTORY_MODE, 1_500L)
                }
            }
            pollPaused = false
        }
    }

    override fun setPollIntervalMs(intervalMs: Long) {
        pollIntervalMs = intervalMs.coerceAtLeast(500L)
    }

    private companion object {
        val SERVICE_FF00: UUID = uuid16(0xFF00)
        val CHAR_FF01: UUID = uuid16(0xFF01)
        val CHAR_FF02: UUID = uuid16(0xFF02)
        val SERVICE_FFE0: UUID = uuid16(0xFFE0)
        val CHAR_FFE1: UUID = uuid16(0xFFE1)
        val CCCD_UUID: UUID = uuid16(0x2902)

        fun uuid16(short: Int): UUID = UUID.fromString(String.format("%08x-0000-1000-8000-00805f9b34fb", short))

        const val SCAN_TIMEOUT_MS = 15_000L
        const val WRITE_TIMEOUT_MS = 1_000L
        const val REPLY_TIMEOUT_MS = 2_500L
        const val SETTLE_MS = 800L
        const val REQUESTED_MTU = 247
        const val MAX_RECONNECTS = 5
        const val RECONNECT_DELAY_MS = 3_000L
        const val RECONNECT_SLOW_DELAY_MS = 15_000L
    }
}
