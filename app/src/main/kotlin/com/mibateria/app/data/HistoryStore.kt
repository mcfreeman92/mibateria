package com.mibateria.app.data

import com.mibateria.protocol.BatteryInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One point of the history curves. Temperatures are stored in °C and converted at display time. */
data class HistorySample(
    val timeMillis: Long,
    val soc: Int,
    val totalVoltage: Double,
    val currentAmps: Double,
    val powerWatts: Double,
    val cellAvg: Double,
    val cellHigh: Double,
    val cellLow: Double,
    val maxTempC: Double,
) {
    companion object {
        fun of(info: BatteryInfo, cells: List<Double>, timeMillis: Long) = HistorySample(
            timeMillis = timeMillis,
            soc = info.soc,
            totalVoltage = info.totalVoltage,
            currentAmps = info.currentAmps,
            powerWatts = info.powerWatts,
            cellAvg = if (cells.isEmpty()) info.totalVoltage / info.cellCount.coerceAtLeast(1) else cells.average(),
            cellHigh = cells.maxOrNull() ?: 0.0,
            cellLow = cells.minOrNull() ?: 0.0,
            maxTempC = info.temperaturesC.maxOrNull() ?: 0.0,
        )
    }
}

/**
 * In-memory ring buffer of samples. Recording is throttled so that 24 h of history stays small
 * (one sample every [minSpacingMs]); it lives as long as the app process.
 */
class HistoryStore(
    private val minSpacingMs: Long = 5_000L,
    private val maxSamples: Int = 24 * 3_600_000 / 5_000 + 100,
) {
    private val _samples = MutableStateFlow<List<HistorySample>>(emptyList())
    val samples: StateFlow<List<HistorySample>> = _samples.asStateFlow()

    fun record(info: BatteryInfo, cells: List<Double>, nowMillis: Long = System.currentTimeMillis()) {
        val last = _samples.value.lastOrNull()
        if (last != null && nowMillis - last.timeMillis < minSpacingMs) return
        _samples.value = (_samples.value + HistorySample.of(info, cells, nowMillis)).takeLast(maxSamples)
    }

    fun clear() {
        _samples.value = emptyList()
    }
}
