package com.mibateria.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Small SharedPreferences-backed settings holder exposed as flows. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _temperatureUnit = MutableStateFlow(
        enumOrDefault(prefs.getString(KEY_UNIT, null), TemperatureUnit.Celsius),
    )
    private val _themeMode = MutableStateFlow(enumOrDefault(prefs.getString(KEY_THEME, null), ThemeMode.System))
    private val _refreshSeconds = MutableStateFlow(prefs.getInt(KEY_REFRESH, 1).coerceIn(1, 10))
    private val _backgroundMonitoring = MutableStateFlow(prefs.getBoolean(KEY_BACKGROUND, false))
    private val _showPowerInNotification = MutableStateFlow(prefs.getBoolean(KEY_NOTIF_POWER, true))

    val temperatureUnit: StateFlow<TemperatureUnit> = _temperatureUnit.asStateFlow()
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()
    val refreshSeconds: StateFlow<Int> = _refreshSeconds.asStateFlow()

    /** Keeps the BLE link alive with the app closed and shows the status bar in the notification area. */
    val backgroundMonitoring: StateFlow<Boolean> = _backgroundMonitoring.asStateFlow()
    val showPowerInNotification: StateFlow<Boolean> = _showPowerInNotification.asStateFlow()

    private val _repeaterEnabled = MutableStateFlow(prefs.getBoolean(KEY_REPEATER, false))

    /** Forwards the Bluetooth battery to remote viewers. Belongs to this phone, so it is not synced. */
    val repeaterEnabled: StateFlow<Boolean> = _repeaterEnabled.asStateFlow()

    private val _cloudHistoryEnabled = MutableStateFlow(prefs.getBoolean(KEY_CLOUD_HISTORY, true))

    /** Whether a signed-in user's battery history is stored in the account. */
    val cloudHistoryEnabled: StateFlow<Boolean> = _cloudHistoryEnabled.asStateFlow()

    /** True while preferences changed here have not reached the account yet. */
    var pendingUpload: Boolean
        get() = prefs.getBoolean(KEY_PENDING_UPLOAD, false)
        set(value) = prefs.edit().putBoolean(KEY_PENDING_UPLOAD, value).apply()

    var lastDeviceName: String?
        get() = prefs.getString(KEY_LAST_NAME, null)
        private set(value) = prefs.edit().putString(KEY_LAST_NAME, value).apply()

    var lastDeviceAddress: String?
        get() = prefs.getString(KEY_LAST_ADDRESS, null)
        private set(value) = prefs.edit().putString(KEY_LAST_ADDRESS, value).apply()

    fun setTemperatureUnit(unit: TemperatureUnit) {
        _temperatureUnit.value = unit
        prefs.edit().putString(KEY_UNIT, unit.name).apply()
    }

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        prefs.edit().putString(KEY_THEME, mode.name).apply()
    }

    fun setRefreshSeconds(seconds: Int) {
        _refreshSeconds.value = seconds.coerceIn(1, 10)
        prefs.edit().putInt(KEY_REFRESH, _refreshSeconds.value).apply()
    }

    fun setBackgroundMonitoring(enabled: Boolean) {
        _backgroundMonitoring.value = enabled
        prefs.edit().putBoolean(KEY_BACKGROUND, enabled).apply()
    }

    fun setShowPowerInNotification(show: Boolean) {
        _showPowerInNotification.value = show
        prefs.edit().putBoolean(KEY_NOTIF_POWER, show).apply()
    }

    fun setRepeaterEnabled(enabled: Boolean) {
        _repeaterEnabled.value = enabled
        prefs.edit().putBoolean(KEY_REPEATER, enabled).apply()
    }

    fun setCloudHistoryEnabled(enabled: Boolean) {
        _cloudHistoryEnabled.value = enabled
        prefs.edit().putBoolean(KEY_CLOUD_HISTORY, enabled).apply()
    }

    fun rememberDevice(name: String, address: String) {
        lastDeviceName = name
        lastDeviceAddress = address
    }

    private inline fun <reified E : Enum<E>> enumOrDefault(name: String?, default: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: default

    private companion object {
        const val KEY_UNIT = "temperature_unit"
        const val KEY_THEME = "theme_mode"
        const val KEY_REFRESH = "refresh_seconds"
        const val KEY_BACKGROUND = "background_monitoring"
        const val KEY_NOTIF_POWER = "notification_power"
        const val KEY_REPEATER = "repeater_enabled"
        const val KEY_CLOUD_HISTORY = "cloud_history_enabled"
        const val KEY_PENDING_UPLOAD = "settings_pending_upload"
        const val KEY_LAST_NAME = "last_device_name"
        const val KEY_LAST_ADDRESS = "last_device_address"
    }
}
