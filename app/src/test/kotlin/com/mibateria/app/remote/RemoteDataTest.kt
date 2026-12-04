package com.mibateria.app.remote

import com.mibateria.app.alerts.AlertConfig
import com.mibateria.app.alerts.AlertKind
import com.mibateria.app.alerts.AlertRule
import com.mibateria.protocol.BatteryInfo
import com.mibateria.protocol.ProductionDate
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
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
    fun inviteCodeAcceptsLinkOrBareToken() {
        val token = "0123456789abcdef".repeat(4)
        assertEquals(token, InviteCode.parse(InviteCode.encode(token)))
        assertEquals(token, InviteCode.parse("  ${token.uppercase()} "))
        assertNull(InviteCode.parse("https://example.com/$token"))
        assertNull(InviteCode.parse("abc"))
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
