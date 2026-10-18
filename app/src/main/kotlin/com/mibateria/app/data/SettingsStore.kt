package com.mibateria.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class TemperatureUnit { Celsius, Fahrenheit;

    fun format(celsius: Double): String = when (this) {
        Celsius -> "%.1f°C".format(celsius)
        Fahrenheit -> "%.1f°F".format(celsius * 9 / 5 + 32)
    }

    val symbol: String get() = if (this == Celsius) "°C" else "°F"

    fun convert(celsius: Double): Double = if (this == Celsius) celsius else celsius * 9 / 5 + 32
}

/** Small SharedPreferences-backed settings holder exposed as flows. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _temperatureUnit = MutableStateFlow(
        if (prefs.getString(KEY_UNIT, null) == TemperatureUnit.Fahrenheit.name) TemperatureUnit.Fahrenheit else TemperatureUnit.Celsius,
    )
    private val _refreshSeconds = MutableStateFlow(prefs.getInt(KEY_REFRESH, 1).coerceIn(1, 10))

    val temperatureUnit: StateFlow<TemperatureUnit> = _temperatureUnit.asStateFlow()
    val refreshSeconds: StateFlow<Int> = _refreshSeconds.asStateFlow()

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

    fun setRefreshSeconds(seconds: Int) {
        _refreshSeconds.value = seconds.coerceIn(1, 10)
        prefs.edit().putInt(KEY_REFRESH, _refreshSeconds.value).apply()
    }

    fun rememberDevice(name: String, address: String) {
        lastDeviceName = name
        lastDeviceAddress = address
    }

    private companion object {
        const val KEY_UNIT = "temperature_unit"
        const val KEY_REFRESH = "refresh_seconds"
        const val KEY_LAST_NAME = "last_device_name"
        const val KEY_LAST_ADDRESS = "last_device_address"
    }
}
