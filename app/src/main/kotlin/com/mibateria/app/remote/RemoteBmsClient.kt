package com.mibateria.app.remote

import android.util.Log
import com.mibateria.app.ble.BmsClient
import com.mibateria.app.ble.ConnectionState
import com.mibateria.app.ble.ScannedDevice
import com.mibateria.protocol.BatteryInfo
import com.mibateria.protocol.CalibrationFailure
import com.mibateria.protocol.CalibrationOp
import com.mibateria.protocol.CalibrationResult
import io.github.jan.supabase.exceptions.RestException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * A battery watched through somebody else's repeater. It is read only: the database refuses to let a
 * viewer write, and there is no command channel. The device "address" is the battery id.
 *
 * It asks the database for the values that changed, at the pace the repeater writes them.
 */
class RemoteBmsClient(private val api: CloudApi?) : BmsClient {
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

    override fun startScan() = Unit
    override fun stopScan() = Unit

    override fun connect(device: ScannedDevice) {
        val api = api ?: return
        disconnect()
        _device.value = device
        _results.value = listOf(device)
        _connection.value = ConnectionState.Connecting
        job = scope.launch { watch(api, device.address) }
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
    }

    private suspend fun watch(api: CloudApi, batteryId: String) {
        var slots = TelemetrySlots.empty()
        var version = 0L
        while (true) {
            var pause = RETRY_MS
            try {
                val update = api.pullDelta(batteryId, version)
                if (update.version > 0) {
                    val base = if (update.full) TelemetrySlots.empty() else slots
                    slots = TelemetrySlots.apply(base, SlotDelta(update.mask, update.values))
                    version = update.version
                }
                val live = update.version > 0 && update.ageMs < RemotePace.STALE_AFTER_MS
                _connection.value = if (live) ConnectionState.Connected else ConnectionState.Connecting
                // Also shown when stale: it is the last thing the repeater saw.
                TelemetrySlots.decode(slots)?.let(::show)
                pause = RemotePace.pollDelayMs(update.intervalSeconds, if (live) update.ageMs else 0)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is RestException && NO_ACCESS in "${e.error} ${e.message}") break
                Log.w(TAG, "Remote link interrupted: ${e.javaClass.simpleName}")
                _connection.value = ConnectionState.Connecting
            }
            delay(pause)
        }
        _errors.tryEmit("Ya no tienes acceso a esta batería")
        job = null
        reset()
    }

    private fun show(reading: Telemetry) {
        _cells.value = reading.cells
        _hardware.value = reading.hardware
        _battery.value = reading.toBatteryInfo()
    }

    private companion object {
        const val TAG = "RemoteBmsClient"
        const val NO_ACCESS = "no_access"
        const val RETRY_MS = 10_000L
    }
}
