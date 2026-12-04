package com.mibateria.app.ui

import androidx.lifecycle.ViewModel
import com.mibateria.app.MiBateriaApp
import com.mibateria.app.alerts.AlertKind
import com.mibateria.app.alerts.AlertRule
import com.mibateria.app.ble.ScannedDevice
import com.mibateria.app.data.TemperatureUnit
import com.mibateria.app.data.ThemeMode
import com.mibateria.protocol.CalibrationOp

/** Thin adapter between the screens and the process-wide [com.mibateria.app.BatteryHub] and stores. */
class BatteryViewModel(private val app: MiBateriaApp) : ViewModel() {
    private val hub = app.hub

    val isDemo = hub.isDemo
    val isRemote = hub.isRemote
    val connection = hub.connection
    val scanning = hub.scanning
    val scanResults = hub.scanResults
    val device = hub.device
    val battery = hub.battery
    val cells = hub.cells
    val hardwareVersion = hub.hardwareVersion
    val errors = hub.errors
    val history = app.history.samples
    val calibration = hub.calibration

    val temperatureUnit = app.settings.temperatureUnit
    val themeMode = app.settings.themeMode
    val refreshSeconds = app.settings.refreshSeconds
    val backgroundMonitoring = app.settings.backgroundMonitoring
    val showPowerInNotification = app.settings.showPowerInNotification
    val alertConfig = app.alertStore.config

    val lastDeviceName: String? get() = hub.lastDeviceName

    fun startScan() = hub.startScan()
    fun stopScan() = hub.stopScan()
    fun connect(device: ScannedDevice) = hub.connect(device)
    fun connectLast() = hub.connectLast()
    fun startDemo() = hub.startDemo()
    fun disconnect() = hub.disconnect()
    fun setMos(chargeEnabled: Boolean, dischargeEnabled: Boolean) = hub.setMos(chargeEnabled, dischargeEnabled)
    fun clearHistory() = app.history.clear()
    fun calibrate(op: CalibrationOp) = hub.calibrate(op)
    fun dismissCalibration() = hub.dismissCalibration()

    fun setTemperatureUnit(unit: TemperatureUnit) = app.settings.setTemperatureUnit(unit)
    fun setThemeMode(mode: ThemeMode) = app.settings.setThemeMode(mode)
    fun setRefreshSeconds(seconds: Int) = app.settings.setRefreshSeconds(seconds)
    fun setBackgroundMonitoring(enabled: Boolean) = app.settings.setBackgroundMonitoring(enabled)
    fun setShowPowerInNotification(show: Boolean) = app.settings.setShowPowerInNotification(show)

    fun setAlertsEnabled(enabled: Boolean) = app.alertStore.setMasterEnabled(enabled)
    fun setAlertRule(kind: AlertKind, rule: AlertRule) = app.alertStore.setRule(kind, rule)
    fun sendTestNotification() = app.notifier.postTest()
}
