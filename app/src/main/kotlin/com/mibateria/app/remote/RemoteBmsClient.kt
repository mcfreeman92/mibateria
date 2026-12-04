package com.mibateria.app.remote

import android.util.Log
import com.mibateria.app.ble.BmsClient
import com.mibateria.app.ble.ConnectionState
import com.mibateria.app.ble.ScannedDevice
import com.mibateria.protocol.BatteryInfo
import com.mibateria.protocol.CalibrationFailure
import com.mibateria.protocol.CalibrationOp
import com.mibateria.protocol.CalibrationResult
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.broadcastFlow
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.realtime
import io.github.jan.supabase.realtime.track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A battery watched through somebody else's repeater. It is read only: the database refuses to let a
 * viewer publish, and there is no command channel. The device "address" is the battery id.
 */
class RemoteBmsClient(private val client: SupabaseClient?, private val api: CloudApi?) : BmsClient {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _connection = MutableStateFlow(ConnectionState.Disconnected)
    private val _device = MutableStateFlow<ScannedDevice?>(null)
    private val _battery = MutableStateFlow<BatteryInfo?>(null)
    private val _cells = MutableStateFlow<List<Double>>(emptyList())
    private val _hardware = MutableStateFlow<String?>(null)
    private val _results = MutableStateFlow<List<ScannedDevice>>(emptyList())
    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 8)

    override val connection: StateFlow<ConnectionState> = _connection.asStateFlow()
    override val scanning: StateFlow<Boolean> = MutableStateFlow(false)
    override val scanResults: StateFlow<List<ScannedDevice>> = _results.asStateFlow()
    override val device: StateFlow<ScannedDevice?> = _device.asStateFlow()
    override val battery: StateFlow<BatteryInfo?> = _battery.asStateFlow()
    override val cells: StateFlow<List<Double>> = _cells.asStateFlow()
    override val hardwareVersion: StateFlow<String?> = _hardware.asStateFlow()
    override val errors: SharedFlow<String> = _errors.asSharedFlow()

    private var job: Job? = null
    private var lastLiveAt = 0L

    override fun startScan() = Unit
    override fun stopScan() = Unit

    override fun connect(device: ScannedDevice) {
        val client = client ?: return
        val api = api ?: return
        disconnect()
        _device.value = device
        _results.value = listOf(device)
        _connection.value = ConnectionState.Connecting
        job = scope.launch { watch(client, api, device.address) }
    }

    override fun disconnect() {
        job?.cancel()
        job = null
        reset()
    }

    override fun setMos(chargeEnabled: Boolean, dischargeEnabled: Boolean) {
        _errors.tryEmit("El monitoreo remoto es de solo lectura")
    }

    override suspend fun calibrate(op: CalibrationOp): CalibrationResult =
        CalibrationResult.Failed(CalibrationFailure.NotConnected)

    /** The repeater sets the pace. */
    override fun setPollIntervalMs(intervalMs: Long) = Unit

    private fun reset() {
        _connection.value = ConnectionState.Disconnected
        _device.value = null
        _results.value = emptyList()
        _battery.value = null
        _cells.value = emptyList()
        _hardware.value = null
        lastLiveAt = 0L
    }

    private suspend fun watch(client: SupabaseClient, api: CloudApi, batteryId: String) {
        while (true) {
            try {
                val shared = find(api, batteryId) ?: break
                if (_battery.value == null) shared.lastReading()?.let(::show)
                if (!listen(client, api, shared)) break
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Remote link interrupted: ${e.javaClass.simpleName}")
                _connection.value = ConnectionState.Connecting
                delay(RETRY_MS)
            }
        }
        _errors.tryEmit("Ya no tienes acceso a esta batería")
        job = null
        reset()
    }

    private suspend fun find(api: CloudApi, batteryId: String) = api.sharedBatteries().firstOrNull { it.id == batteryId }

    /** Listens on the battery's channel. Returns true to rejoin (channel rotated), false if access is gone. */
    private suspend fun listen(client: SupabaseClient, api: CloudApi, shared: SharedBattery): Boolean {
        val channel = client.channel(BatteryChannel.topic(shared.channelKey)) { isPrivate = true }
        try {
            return coroutineScope {
                val readings = launch {
                    channel.broadcastFlow<Telemetry>(BatteryChannel.EVENT).collect {
                        lastLiveAt = System.currentTimeMillis()
                        show(it)
                        _connection.value = ConnectionState.Connected
                    }
                }
                withTimeoutOrNull(JOIN_TIMEOUT_MS) { channel.subscribe(blockUntilSubscribed = true) }
                    ?: error("Could not join the battery channel")
                // Announce ourselves after every (re)join so the repeater knows somebody is watching.
                val announce = launch {
                    channel.status.collect {
                        if (it == RealtimeChannel.Status.SUBSCRIBED) {
                            runCatching { channel.track(PresenceInfo(PresenceInfo.VIEWER)) }
                        }
                    }
                }

                var checkedAt = System.currentTimeMillis()
                var rejoin = true
                while (true) {
                    delay(TICK_MS)
                    val now = System.currentTimeMillis()
                    if (now - lastLiveAt > STALE_AFTER_MS) _connection.value = ConnectionState.Connecting
                    if (now - checkedAt >= ACCESS_CHECK_MS) {
                        checkedAt = now
                        val current = find(api, shared.id)
                        if (current == null || current.channelKey != shared.channelKey) {
                            rejoin = current != null
                            break
                        }
                    }
                }
                readings.cancel()
                announce.cancel()
                rejoin
            }
        } finally {
            withContext(NonCancellable) { runCatching { client.realtime.removeChannel(channel) } }
        }
    }

    private fun show(reading: Telemetry) {
        _cells.value = reading.cells
        _hardware.value = reading.hardware
        _battery.value = reading.toBatteryInfo()
    }

    private companion object {
        const val TAG = "RemoteBmsClient"
        const val TICK_MS = 2_000L
        const val STALE_AFTER_MS = 15_000L
        const val ACCESS_CHECK_MS = 30_000L
        const val JOIN_TIMEOUT_MS = 15_000L
        const val RETRY_MS = 5_000L
    }
}
