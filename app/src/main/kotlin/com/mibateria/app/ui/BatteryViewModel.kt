package com.mibateria.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mibateria.app.MiBateriaApp
import com.mibateria.app.ble.BmsClient
import com.mibateria.app.ble.ConnectionState
import com.mibateria.app.ble.ScannedDevice
import com.mibateria.app.data.TemperatureUnit
import com.mibateria.protocol.BatteryInfo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Bridges the UI to whichever [BmsClient] is active (real Bluetooth or demo). Switching clients
 * only swaps what the exposed flows point at, so screens never need to know which one it is.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BatteryViewModel(private val app: MiBateriaApp) : ViewModel() {

    private val active = MutableStateFlow<BmsClient>(app.bleClient)

    val isDemo: StateFlow<Boolean> = active.mapState { it === app.demoClient }

    val connection: StateFlow<ConnectionState> = active.switchState(ConnectionState.Disconnected) { it.connection }
    val scanning: StateFlow<Boolean> = active.switchState(false) { it.scanning }
    val scanResults: StateFlow<List<ScannedDevice>> = active.switchState(emptyList()) { it.scanResults }
    val device: StateFlow<ScannedDevice?> = active.switchState(null) { it.device }
    val battery: StateFlow<BatteryInfo?> = active.switchState(null) { it.battery }
    val cells: StateFlow<List<Double>> = active.switchState(emptyList()) { it.cells }
    val hardwareVersion: StateFlow<String?> = active.switchState(null) { it.hardwareVersion }
    val errors = active.flatMapLatest { it.errors }

    val history = app.history.samples
    val temperatureUnit: StateFlow<TemperatureUnit> = app.settings.temperatureUnit
    val refreshSeconds: StateFlow<Int> = app.settings.refreshSeconds

    init {
        viewModelScope.launch {
            combine(battery.filterNotNull(), cells) { info, cells -> info to cells }
                .collect { (info, cells) -> app.history.record(info, cells) }
        }
        viewModelScope.launch {
            refreshSeconds.collect { s ->
                app.bleClient.setPollIntervalMs(s * 1_000L)
                app.demoClient.setPollIntervalMs(s * 1_000L)
            }
        }
    }

    fun startScan() = active.value.startScan()
    fun stopScan() = active.value.stopScan()

    fun connect(device: ScannedDevice) {
        stopScan()
        if (!isDemo.value) app.settings.rememberDevice(device.name, device.address)
        active.value.connect(device)
    }

    fun connectLast() {
        val name = app.settings.lastDeviceName ?: return
        val address = app.settings.lastDeviceAddress ?: return
        connect(ScannedDevice(name, address, 0))
    }

    val lastDeviceName: String? get() = app.settings.lastDeviceName

    fun startDemo() {
        app.bleClient.disconnect()
        active.value = app.demoClient
        app.history.clear()
        app.demoClient.connect(app.demoClient.scanResults.value.first())
    }

    fun disconnect() {
        val wasDemo = isDemo.value
        active.value.disconnect()
        if (wasDemo) {
            active.value = app.bleClient
            app.history.clear()
        }
    }

    fun setMos(chargeEnabled: Boolean, dischargeEnabled: Boolean) = active.value.setMos(chargeEnabled, dischargeEnabled)
    fun clearHistory() = app.history.clear()
    fun setTemperatureUnit(unit: TemperatureUnit) = app.settings.setTemperatureUnit(unit)
    fun setRefreshSeconds(seconds: Int) = app.settings.setRefreshSeconds(seconds)

    private fun <T> StateFlow<BmsClient>.switchState(initial: T, selector: (BmsClient) -> kotlinx.coroutines.flow.Flow<T>): StateFlow<T> =
        flatMapLatest(selector).stateIn(viewModelScope, SharingStarted.Eagerly, initial)

    private fun <T> StateFlow<BmsClient>.mapState(transform: (BmsClient) -> T): StateFlow<T> =
        kotlinx.coroutines.flow.flow { collect { emit(transform(it)) } }
            .stateIn(viewModelScope, SharingStarted.Eagerly, transform(value))
}
