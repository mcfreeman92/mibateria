package com.mibateria.app.remote

import com.mibateria.app.alerts.AlertConfig
import com.mibateria.app.alerts.AlertKind
import com.mibateria.app.alerts.AlertRule
import com.mibateria.app.data.HistorySample
import com.mibateria.protocol.BatteryInfo
import com.mibateria.protocol.ProductionDate
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemoteDataTest {
    private val info = BatteryInfo(
        totalVoltage = 26.4,
        currentAmps = -3.5,
        residualAh = 62.0,
        nominalAh = 100.0,
        cycles = 52,
        productionDate = ProductionDate(2024, 11, 23),
        balanceMask = 5L,
        protectionBits = 2,
        softwareVersion = 0x14,
        soc = 62,
        chargeFetOn = true,
        dischargeFetOn = false,
        cellCount = 8,
        temperaturesC = listOf(30.2, 29.6),
    )

    @Test
    fun readingSurvivesTheTrip() {
        val sent = Telemetry.of(info, List(8) { 3.3 }, "SP08S025")
        val received = Json.decodeFromString<Telemetry>(Json.encodeToString(sent))
        assertEquals(info, received.toBatteryInfo())
        assertEquals(sent, received)
    }

    @Test
    fun storedPayloadOfAnotherShapeIsIgnored() {
        val battery = SharedBattery("id", "pack", "key", lastPayload = Json.parseToJsonElement("""{"soc":1}""").jsonObject)
        assertNull(battery.lastReading())
    }

    @Test
    fun slotsHoldAWholeReading() {
        val reading = Telemetry.of(info, List(8) { 3.3 }, "SP08S025")
        assertEquals(reading, TelemetrySlots.decode(TelemetrySlots.encode(reading)))
        assertNull(TelemetrySlots.decode(TelemetrySlots.empty()))

        val stored = JsonObject(mapOf("slots" to JsonArray(TelemetrySlots.encode(reading))))
        assertEquals(reading, SharedBattery("id", "pack", "key", lastPayload = stored).lastReading())
    }

    @Test
    fun onlyWhatChangedTravels() {
        val cells = List(8) { 3.3 }
        val before = TelemetrySlots.encode(Telemetry.of(info, cells, null))
        val changed = Telemetry.of(info.copy(currentAmps = -4.0), cells.toMutableList().also { it[2] = 3.29 }, null)
        val after = TelemetrySlots.encode(changed)

        val delta = TelemetrySlots.diff(before, after)
        assertEquals((1L shl 1) or (1L shl 20), delta.mask) // current, third cell
        assertEquals(2, delta.values.size)
        assertEquals(changed, TelemetrySlots.decode(TelemetrySlots.apply(before, delta)))
        assertEquals(0L, TelemetrySlots.diff(after, after).mask)

        val whole = TelemetrySlots.diff(null, after)
        assertEquals(changed, TelemetrySlots.decode(TelemetrySlots.apply(TelemetrySlots.empty(), whole)))
    }

    @Test
    fun viewerAsksJustAfterTheNextWrite() {
        assertEquals(10, RemotePace.intervalSeconds(1))
        assertEquals(11_000L, RemotePace.pollDelayMs(10, 0))
        assertEquals(7_000L, RemotePace.pollDelayMs(10, 4_000))
        assertEquals(6_000L, RemotePace.pollDelayMs(10, 25_000))
    }

    @Test
    fun inviteCodeAcceptsLinkOrBareToken() {
        val token = "0123456789abcdef".repeat(4)
        assertEquals(token, InviteCode.parse(InviteCode.encode(token)))
        assertEquals(token, InviteCode.parse("  ${token.uppercase()} "))
        assertNull(InviteCode.parse("https://example.com/$token"))
        assertNull(InviteCode.parse("abc"))
    }

    @Test
    fun uploadedChargeLevelIsAWholeNumber() {
        val json = Json.encodeToString(HistoryUpload.of(HistorySample.of(info, List(8) { 3.3 }, 0L)))
        assertEquals(true, "\"soc\":62," in json)
    }

    @Test
    fun outboxKeepsTheNewestAndForgetsWhatWasSent() {
        val outbox = HistoryOutbox(limit = 3)
        (1L..5L).forEach { outbox.add("aa", "pack", HistorySample.of(info, emptyList(), it)) }
        val batch = outbox.batches(maxSize = 2).single()
        assertEquals(listOf(3L, 4L), batch.samples.map { it.timeMillis })
        outbox.sent(batch)
        assertEquals(listOf(5L), outbox.batches().single().samples.map { it.timeMillis })
    }

    @Test
    fun storedHistoryGoesBeforeTheThinnedLocalOne() {
        fun at(time: Long) = HistorySample.of(info, emptyList(), time)
        val merged = mergeHistory(listOf(at(0), at(100), at(1_000)), (500L..1_000L step 10).map(::at), windowMillis = 1_000, points = 10)
        assertEquals(listOf(0L, 100L, 500L, 600L, 700L, 800L, 900L, 1_000L), merged.map { it.timeMillis })
    }

    @Test
    fun syncedAlertsMergeOverLocalOnes() {
        val source = AlertConfig().withRule(AlertKind.SOC_LOW, AlertRule(true, 15.0)).copy(masterEnabled = true)
        val merged = Alerts.of(source).mergeInto(AlertConfig())
        assertEquals(true, merged.masterEnabled)
        assertEquals(AlertRule(true, 15.0), merged.rule(AlertKind.SOC_LOW))

        val outOfRange = Alerts(rules = mapOf("SOC_LOW" to RuleValue(true, 900.0), "UNKNOWN" to RuleValue(true, 1.0)))
        assertEquals(100.0, outOfRange.mergeInto(AlertConfig()).rule(AlertKind.SOC_LOW).value, 0.0)
    }
}
