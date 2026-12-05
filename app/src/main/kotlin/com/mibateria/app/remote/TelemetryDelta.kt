package com.mibateria.app.remote

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/** The slots that travel: bit i of [mask] stands for slot i, and [values] follow in ascending bit order. */
data class SlotDelta(val mask: Long, val values: List<JsonElement>)

/**
 * A reading as a fixed list of slots, so a repeater can send only what changed. The database keeps the
 * slots without knowing what they mean (see the remote_delta migration).
 *
 * Never reorder or reuse a slot: phones with different app versions share them.
 */
object TelemetrySlots {
    const val MAX_CELLS = 32
    private const val CELL_READINGS = 17
    private const val FIRST_CELL = 18
    private const val MASK_BITS = 63
    const val SIZE = FIRST_CELL + MAX_CELLS

    fun empty(): List<JsonElement> = List(SIZE) { JsonNull }

    fun encode(reading: Telemetry): List<JsonElement> {
        val fixed: List<JsonElement> = listOf(
            JsonPrimitive(reading.totalVoltage), // 0
            JsonPrimitive(reading.currentAmps),
            JsonPrimitive(reading.residualAh),
            JsonPrimitive(reading.nominalAh),
            JsonPrimitive(reading.cycles),
            JsonPrimitive(reading.productionYear), // 5
            JsonPrimitive(reading.productionMonth),
            JsonPrimitive(reading.productionDay),
            JsonPrimitive(reading.balanceMask),
            JsonPrimitive(reading.protectionBits),
            JsonPrimitive(reading.softwareVersion), // 10
            JsonPrimitive(reading.soc),
            JsonPrimitive(reading.chargeFetOn),
            JsonPrimitive(reading.dischargeFetOn),
            JsonPrimitive(reading.cellCount),
            JsonArray(reading.temperaturesC.map { JsonPrimitive(it) }), // 15
            JsonPrimitive(reading.hardware),
            JsonPrimitive(reading.cells.size.coerceAtMost(MAX_CELLS)), // CELL_READINGS
        )
        val cells: List<JsonElement> = List(MAX_CELLS) { index ->
            reading.cells.getOrNull(index)?.let { JsonPrimitive(it) } ?: JsonNull
        }
        return fixed + cells
    }

    /** Null while the slots do not hold a whole reading. */
    fun decode(slots: List<JsonElement>): Telemetry? = runCatching {
        fun at(index: Int) = slots[index].jsonPrimitive
        Telemetry(
            totalVoltage = at(0).double,
            currentAmps = at(1).double,
            residualAh = at(2).double,
            nominalAh = at(3).double,
            cycles = at(4).int,
            productionYear = at(5).int,
            productionMonth = at(6).int,
            productionDay = at(7).int,
            balanceMask = at(8).long,
            protectionBits = at(9).int,
            softwareVersion = at(10).int,
            soc = at(11).int,
            chargeFetOn = at(12).boolean,
            dischargeFetOn = at(13).boolean,
            cellCount = at(14).int,
            temperaturesC = slots[15].jsonArray.map { it.jsonPrimitive.double },
            hardware = at(16).contentOrNull,
            cells = List(at(CELL_READINGS).int) { at(FIRST_CELL + it).double },
        )
    }.getOrNull()

    /** What must travel to turn [old] into [new]. With no [old], every slot that holds something. */
    fun diff(old: List<JsonElement>?, new: List<JsonElement>): SlotDelta {
        var mask = 0L
        val values = mutableListOf<JsonElement>()
        new.forEachIndexed { index, value ->
            val changed = if (old == null) value != JsonNull else value != old[index]
            if (changed) {
                mask = mask or (1L shl index)
                values.add(value)
            }
        }
        return SlotDelta(mask, values)
    }

    fun apply(base: List<JsonElement>, delta: SlotDelta): List<JsonElement> {
        val result = base.toMutableList()
        var next = 0
        for (index in 0 until MASK_BITS) {
            if (delta.mask and (1L shl index) == 0L) continue
            val value = delta.values[next++]
            if (index < result.size) result[index] = value // a newer app may use more slots
        }
        return result
    }
}

/** How often the two ends of a remote link talk to the database. */
object RemotePace {
    /** Remote never goes faster than this, whatever the Bluetooth refresh rate is. */
    const val MIN_INTERVAL_SECONDS = 10

    /** With nothing new, or nobody watching, the repeater writes this often to show it is alive. */
    const val HEARTBEAT_MS = 28_000L

    /** A viewer reports "no signal" when the last write is older than this. */
    const val STALE_AFTER_MS = 45_000L

    private const val AFTER_WRITE_MS = 1_000L

    fun intervalSeconds(refreshSeconds: Int): Int = maxOf(refreshSeconds, MIN_INTERVAL_SECONDS)

    /**
     * How long a viewer waits before asking again, aiming just after the repeater's next write. Using the
     * same period without this could leave the viewer almost a whole interval behind.
     */
    fun pollDelayMs(repeaterSeconds: Int, ageMs: Long): Long {
        val interval = intervalSeconds(repeaterSeconds) * 1_000L
        return interval - ageMs.coerceAtLeast(0) % interval + AFTER_WRITE_MS
    }
}
