package com.mibateria.app.alerts

import com.mibateria.app.data.TemperatureUnit
import com.mibateria.protocol.BatteryInfo

enum class AlertUnit(private val symbol: String) {
    Volt("V"), Amp("A"), Watt("W"), Celsius("°C"), Percent("%");

    fun symbol(temperature: TemperatureUnit): String = if (this == Celsius) temperature.symbol else symbol

    /** Formats a value stored in base units (°C for temperature). */
    fun format(value: Double, temperature: TemperatureUnit): String = when (this) {
        Volt -> "%.2f V".format(value)
        Amp -> "%.1f A".format(value)
        Watt -> "%.0f W".format(value)
        Celsius -> temperature.format(value)
        Percent -> "%.0f%%".format(value)
    }
}

enum class AlertGroup { Voltage, Current, Power, Temperature, Charge }

/**
 * Every limit the user can set. [above] limits fire when the measured value goes over the
 * threshold, the others when it falls under it. Charge and discharge limits for current and power
 * are expressed as positive magnitudes, so the user never has to think about the sign.
 */
enum class AlertKind(
    val group: AlertGroup,
    val above: Boolean,
    val unit: AlertUnit,
    val defaultValue: Double,
    val validRange: ClosedFloatingPointRange<Double>,
) {
    VOLTAGE_HIGH(AlertGroup.Voltage, true, AlertUnit.Volt, 29.0, 0.0..150.0),
    VOLTAGE_LOW(AlertGroup.Voltage, false, AlertUnit.Volt, 24.0, 0.0..150.0),
    CHARGE_CURRENT_HIGH(AlertGroup.Current, true, AlertUnit.Amp, 50.0, 0.0..500.0),
    DISCHARGE_CURRENT_HIGH(AlertGroup.Current, true, AlertUnit.Amp, 80.0, 0.0..500.0),
    CHARGE_POWER_HIGH(AlertGroup.Power, true, AlertUnit.Watt, 1500.0, 0.0..50_000.0),
    DISCHARGE_POWER_HIGH(AlertGroup.Power, true, AlertUnit.Watt, 2000.0, 0.0..50_000.0),
    TEMP_HIGH(AlertGroup.Temperature, true, AlertUnit.Celsius, 45.0, -40.0..120.0),
    TEMP_LOW(AlertGroup.Temperature, false, AlertUnit.Celsius, 5.0, -40.0..120.0),
    SOC_LOW(AlertGroup.Charge, false, AlertUnit.Percent, 20.0, 0.0..100.0);

    /** The reading this limit is compared against, or null when it does not apply right now. */
    fun measure(info: BatteryInfo): Double? = when (this) {
        VOLTAGE_HIGH, VOLTAGE_LOW -> info.totalVoltage
        CHARGE_CURRENT_HIGH -> info.currentAmps
        DISCHARGE_CURRENT_HIGH -> -info.currentAmps
        CHARGE_POWER_HIGH -> info.powerWatts
        DISCHARGE_POWER_HIGH -> -info.powerWatts
        TEMP_HIGH -> info.temperaturesC.filter { it > DISCONNECTED_SENSOR_C }.maxOrNull()
        TEMP_LOW -> info.temperaturesC.filter { it > DISCONNECTED_SENSOR_C }.minOrNull()
        // A low charge level is only worth a warning while the pack is not being charged.
        SOC_LOW -> if (info.isCharging) null else info.soc.toDouble()
    }

    private companion object {
        /** An unplugged NTC reads about -273 °C. */
        const val DISCONNECTED_SENSOR_C = -40.0
    }
}
