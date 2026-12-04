package com.mibateria.app.remote

import com.mibateria.app.data.HistorySample
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.OffsetDateTime
import kotlin.math.roundToInt

/** One sample as it is uploaded. */
@Serializable
data class HistoryUpload(
    @SerialName("recorded_at") val recordedAt: String,
    val soc: Int,
    @SerialName("total_voltage") val totalVoltage: Double,
    @SerialName("current_amps") val currentAmps: Double,
    @SerialName("power_watts") val powerWatts: Double,
    @SerialName("cell_avg") val cellAvg: Double,
    @SerialName("cell_high") val cellHigh: Double,
    @SerialName("cell_low") val cellLow: Double,
    @SerialName("max_temp_c") val maxTempC: Double,
) {
    companion object {
        fun of(sample: HistorySample) = HistoryUpload(
            recordedAt = Instant.ofEpochMilli(sample.timeMillis).toString(),
            soc = sample.soc.coerceIn(0, 100),
            totalVoltage = sample.totalVoltage,
            currentAmps = sample.currentAmps,
            powerWatts = sample.powerWatts,
            cellAvg = sample.cellAvg,
            cellHigh = sample.cellHigh,
            cellLow = sample.cellLow,
            maxTempC = sample.maxTempC,
        )
    }
}

/** One point of the stored history as it is read back: the average of a time bucket. */
@Serializable
data class HistoryPoint(
    @SerialName("recorded_at") val recordedAt: String,
    val soc: Double,
    @SerialName("total_voltage") val totalVoltage: Double,
    @SerialName("current_amps") val currentAmps: Double,
    @SerialName("power_watts") val powerWatts: Double,
    @SerialName("cell_avg") val cellAvg: Double,
    @SerialName("cell_high") val cellHigh: Double,
    @SerialName("cell_low") val cellLow: Double,
    @SerialName("max_temp_c") val maxTempC: Double,
) {
    fun toSample() = HistorySample(
        timeMillis = OffsetDateTime.parse(recordedAt).toInstant().toEpochMilli(),
        soc = soc.roundToInt(),
        totalVoltage = totalVoltage,
        currentAmps = currentAmps,
        powerWatts = powerWatts,
        cellAvg = cellAvg,
        cellHigh = cellHigh,
        cellLow = cellLow,
        maxTempC = maxTempC,
    )
}

/** Samples waiting to be uploaded, per Bluetooth device. Bounded: after [limit] the oldest are dropped. */
class HistoryOutbox(private val limit: Int = 24 * 60) {
    data class Batch(val address: String, val name: String, val samples: List<HistorySample>)

    private class Queue(var name: String) {
        val samples = ArrayDeque<HistorySample>()
    }

    private val queues = LinkedHashMap<String, Queue>()

    fun add(address: String, name: String, sample: HistorySample) {
        val queue = queues.getOrPut(address) { Queue(name) }
        queue.name = name
        queue.samples.addLast(sample)
        while (queue.samples.size > limit) queue.samples.removeFirst()
    }

    fun batches(maxSize: Int = 500): List<Batch> =
        queues.map { (address, queue) -> Batch(address, queue.name, queue.samples.take(maxSize)) }

    /** Forgets the samples of a batch once the server has them. */
    fun sent(batch: Batch) {
        val queue = queues[batch.address] ?: return
        repeat(minOf(batch.samples.size, queue.samples.size)) { queue.samples.removeFirst() }
        if (queue.samples.isEmpty()) queues.remove(batch.address)
    }

    fun clear() = queues.clear()
}

/**
 * Puts the stored history in front of what this phone recorded itself. The local samples are far
 * denser, so they are thinned to the spacing of a chart with [points] points across [windowMillis].
 */
fun mergeHistory(cloud: List<HistorySample>, local: List<HistorySample>, windowMillis: Long, points: Int = 480): List<HistorySample> {
    if (cloud.isEmpty()) return local
    val spacing = windowMillis / points
    val thinned = ArrayList<HistorySample>()
    for (sample in local) {
        val last = thinned.lastOrNull()
        if (last == null || sample.timeMillis - last.timeMillis >= spacing) thinned.add(sample)
    }
    local.lastOrNull()?.let { if (thinned.last() !== it) thinned.add(it) }
    val firstLocal = thinned.firstOrNull()?.timeMillis ?: Long.MAX_VALUE
    return cloud.filter { it.timeMillis < firstLocal } + thinned
}
