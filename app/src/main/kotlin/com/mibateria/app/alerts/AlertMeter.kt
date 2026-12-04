package com.mibateria.app.alerts

import com.mibateria.protocol.BatteryInfo
import kotlin.math.max
import kotlin.math.min

/**
 * Maths behind the little segmented level meter shown inside each alert limit field. Pure so it can be
 * unit tested; the drawing lives in the UI layer.
 *
 * A meter shows the live reading on a fixed scale (see [scale]) and colours its segments from green
 * (safe) to red (at or past the limit). For "maximum" limits red is at the high end; for "minimum"
 * limits the colours are mirrored so red is at the low end, like a fuel gauge.
 */
object AlertMeter {
    const val SEGMENTS = 10

    private const val LFP_CELL_EMPTY_V = 2.5
    private const val LFP_CELL_FULL_V = 3.65
    private const val TEMP_SCALE_MIN_C = -10.0
    private const val TEMP_SCALE_MAX_C = 60.0
    private const val CURRENT_POWER_HEADROOM = 1.25
    private const val LIMIT_PADDING = 0.05

    /** Cells assumed before the battery has reported how many it has. */
    const val DEFAULT_CELL_COUNT = 8

    class Scale(val min: Double, val max: Double) {
        /** Position of [value] on the scale, 0 = bottom, 1 = top. */
        fun fraction(value: Double): Float = ((value - min) / (max - min)).toFloat().coerceIn(0f, 1f)
    }

    /**
     * Full-scale range for a limit:
     *  - voltage: 2.5-3.65 V per cell (LiFePO4, the chemistry the app targets) times the cell count;
     *  - temperature: -10 to 60 °C;
     *  - current and power: 0 up to the limit plus 25 %, so the red zone is visible;
     *  - charge level: 0-100 %.
     * Voltage and temperature ranges are widened if the user's limit falls outside them, so the limit
     * always sits inside the bar.
     */
    fun scale(kind: AlertKind, limit: Double, cellCount: Int): Scale = when (kind.group) {
        AlertGroup.Voltage -> {
            val cells = cellCount.coerceAtLeast(1)
            containing(cells * LFP_CELL_EMPTY_V, cells * LFP_CELL_FULL_V, limit)
        }
        AlertGroup.Temperature -> containing(TEMP_SCALE_MIN_C, TEMP_SCALE_MAX_C, limit)
        AlertGroup.Current, AlertGroup.Power -> Scale(0.0, max(limit, 1.0) * CURRENT_POWER_HEADROOM)
        AlertGroup.Charge -> Scale(0.0, 100.0)
    }

    private fun containing(low: Double, high: Double, limit: Double): Scale {
        val pad = (high - low) * LIMIT_PADDING
        return Scale(min(low, limit - pad), max(high, limit + pad))
    }

    /** The value shown on the meter. Unlike the alert itself, charge level is shown even while charging. */
    fun reading(kind: AlertKind, info: BatteryInfo): Double? =
        if (kind == AlertKind.SOC_LOW) info.soc.toDouble() else kind.measure(info)

    /** True while the limit is exceeded right now (the alert engine adds a short debounce on top). */
    fun isAlarming(kind: AlertKind, info: BatteryInfo, rule: AlertRule): Boolean {
        if (!rule.enabled) return false
        val value = kind.measure(info) ?: return false
        return if (kind.above) value > rule.value else value < rule.value
    }

    /**
     * How dangerous a point of the bar is, 0 = green .. 1 = red, given where the limit sits on the bar
     * ([limitFraction]). Everything past the limit is fully red.
     */
    fun danger(kind: AlertKind, position: Float, limitFraction: Float): Float =
        if (kind.above) {
            if (limitFraction <= 0f) 1f else (position / limitFraction).coerceIn(0f, 1f)
        } else {
            if (limitFraction >= 1f) 1f else ((1f - position) / (1f - limitFraction)).coerceIn(0f, 1f)
        }
}
