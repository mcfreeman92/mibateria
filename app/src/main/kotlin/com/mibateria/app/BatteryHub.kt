package com.mibateria.app

import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.mibateria.app.alerts.AlertEngine
import com.mibateria.app.alerts.AlertEvent
import com.mibateria.app.ble.BmsClient
import com.mibateria.app.ble.CalibrationState
import com.mibateria.app.ble.ConnectionState
import com.mibateria.app.ble.ScannedDevice
import com.mibateria.app.notify.MonitorService
import com.mibateria.app.notify.StatusSnapshot
import com.mibateria.app.remote.SharedBattery
import com.mibateria.protocol.BatteryInfo
import com.mibateria.protocol.CalibrationOp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Process-scoped brain of the app. It picks the active client (Bluetooth, remote or demo), exposes its
 * data, records history, evaluates alerts and starts/stops the background service. Screens talk to it
 * through [com.mibateria.app.ui.BatteryViewModel]; the service reads [status] directly.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BatteryHub(private val app: MiBateriaApp) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val active = MutableStateFlow<BmsClient>(app.bleClient)
    private val engine = AlertEngine()

    val isDemo: StateFlow<Boolean> = active.map { it === app.demoClient }.state(false)
    val isRemote: StateFlow<Boolean> = active.map { it === app.remoteClient }.state(false)
    val connection: StateFlow<ConnectionState> = active.flatMapLatest { it.connection }.state(ConnectionState.Disconnected)
    val scanning: StateFlow<Boolean> = active.flatMapLatest { it.scanning }.state(false)
    val scanResults: StateFlow<List<ScannedDevice>> = active.flatMapLatest { it.scanResults }.state(emptyList())
    val device: StateFlow<ScannedDevice?> = active.flatMapLatest { it.device }.state(null)
    val battery: StateFlow<BatteryInfo?> = active.flatMapLatest { it.battery }.state(null)
    val cells: StateFlow<List<Double>> = active.flatMapLatest { it.cells }.state(emptyList())
    val hardwareVersion: StateFlow<String?> = active.flatMapLatest { it.hardwareVersion }.state(null)
    val errors: Flow<String> = active.flatMapLatest { it.errors }

    /** What the status notification shows; kept as a state so the service can read it instantly. */
    val status: StateFlow<StatusSnapshot> = combine(battery, connection, device, app.settings.showPowerInNotification) { info, conn, dev, showPower ->
        StatusSnapshot.of(info, conn == ConnectionState.Connected, dev?.name, showPower)
    }.state(StatusSnapshot())

    private val _calibration = MutableStateFlow<CalibrationState>(CalibrationState.Idle)
    val calibration: StateFlow<CalibrationState> = _calibration.asStateFlow()

    private var started = false

    fun start() {
        if (started) return
        started = true

        scope.launch {
            combine(battery.filterNotNull(), cells, connection) { info, cells, conn -> Triple(info, cells, conn) }
                // A stored last reading shown while the link is down is not a new sample.
                .collect { (info, cells, conn) -> if (conn == ConnectionState.Connected) app.history.record(info, cells) }
        }
        scope.launch {
            app.settings.refreshSeconds.collect { seconds ->
                app.bleClient.setPollIntervalMs(seconds * 1_000L)
                app.demoClient.setPollIntervalMs(seconds * 1_000L)
            }
        }
        scope.launch {
            combine(app.settings.backgroundMonitoring, app.settings.repeaterEnabled) { background, repeater -> background || repeater }
                .collect { app.bleClient.keepReconnecting = it }
        }
        scope.launch {
            combine(device, active, app.settings.backgroundMonitoring, app.settings.repeaterEnabled) { dev, client, background, repeater ->
                val keepAlive = background || (repeater && client === app.bleClient)
                dev != null && client !== app.demoClient && keepAlive
            }
                .distinctUntilChanged()
                .collect(::setServiceRunning)
        }
        // The remote client drops its device when access is revoked: go back to Bluetooth.
        scope.launch {
            app.remoteClient.device.collect {
                if (it == null && active.value === app.remoteClient) {
                    delay(ERROR_VISIBLE_MS) // let the screen pick up the explanation first
                    if (app.remoteClient.device.value == null && active.value === app.remoteClient) backToBluetooth()
                }
            }
        }
        scope.launch {
            device.collect { if (it == null) clearAlerts() }
        }
        scope.launch { alertLoop() }
    }

    // ---- Alerts --------------------------------------------------------------------------------

    /** Ticks every second so debounce/repeat timers advance even when the reading does not change. */
    private suspend fun alertLoop() {
        while (scope.isActive) {
            delay(ALERT_TICK_MS)
            val info = battery.value ?: continue
            if (connection.value != ConnectionState.Connected) continue
            val unit = app.settings.temperatureUnit.value
            for (event in engine.evaluate(info, app.alertStore.config.value, System.currentTimeMillis())) {
                when (event) {
                    is AlertEvent.Triggered -> app.notifier.postAlert(event, unit)
                    is AlertEvent.Cleared -> app.notifier.cancelAlert(event.kind)
                }
            }
        }
    }

    private fun clearAlerts() {
        engine.reset()
        app.notifier.cancelAllAlerts()
    }

    // ---- Background service ----------------------------------------------------------------------

    private fun setServiceRunning(run: Boolean) {
        val intent = Intent(app, MonitorService::class.java)
        try {
            if (run) ContextCompat.startForegroundService(app, intent) else app.stopService(intent)
        } catch (e: Exception) {
            // e.g. Android refusing to start a foreground service from the background.
            Log.w(TAG, "Could not ${if (run) "start" else "stop"} the monitor service", e)
        }
    }

    // ---- Commands used by the UI -------------------------------------------------------------------

    val lastDeviceName: String? get() = app.settings.lastDeviceName

    fun startScan() = active.value.startScan()
    fun stopScan() = active.value.stopScan()

    fun connect(device: ScannedDevice) {
        stopScan()
        if (active.value === app.bleClient) app.settings.rememberDevice(device.name, device.address)
        active.value.connect(device)
    }

    fun connectLast() {
        val name = app.settings.lastDeviceName ?: return
        val address = app.settings.lastDeviceAddress ?: return
        connect(ScannedDevice(name, address, 0))
    }

    fun connectRemote(battery: SharedBattery) {
        stopScan()
        app.demoClient.disconnect()
        app.bleClient.disconnect()
        app.history.clear()
        app.remoteClient.connect(ScannedDevice(battery.name, battery.id, 0))
        active.value = app.remoteClient
    }

    fun startDemo() {
        app.bleClient.disconnect()
        app.remoteClient.disconnect()
        active.value = app.demoClient
        app.history.clear()
        app.demoClient.connect(app.demoClient.scanResults.value.first())
    }

    fun disconnect() {
        val client = active.value
        client.disconnect()
        if (client !== app.bleClient) backToBluetooth()
    }

    private fun backToBluetooth() {
        active.value = app.bleClient
        app.history.clear()
    }

    fun setMos(chargeEnabled: Boolean, dischargeEnabled: Boolean) = active.value.setMos(chargeEnabled, dischargeEnabled)

    /** Runs in the hub's scope so rotating the screen or leaving the tab cannot interrupt a calibration. */
    fun calibrate(op: CalibrationOp) {
        if (_calibration.value is CalibrationState.Running) return
        _calibration.value = CalibrationState.Running(op)
        scope.launch { _calibration.value = CalibrationState.Finished(active.value.calibrate(op)) }
    }

    fun dismissCalibration() {
        if (_calibration.value is CalibrationState.Finished) _calibration.value = CalibrationState.Idle
    }

    private fun <T> Flow<T>.state(initial: T): StateFlow<T> = stateIn(scope, SharingStarted.Eagerly, initial)

    private companion object {
        const val TAG = "BatteryHub"
        const val ALERT_TICK_MS = 1_000L
        const val ERROR_VISIBLE_MS = 200L
    }
}
