package com.mibateria.app.alerts

import com.mibateria.protocol.BatteryInfo
import com.mibateria.protocol.ProductionDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertEngineTest {

    private fun info(
        volts: Double = 26.6,
        amps: Double = -3.0,
        soc: Int = 62,
        temps: List<Double> = listOf(30.0, 31.0),
    ) = BatteryInfo(
        totalVoltage = volts, currentAmps = amps, residualAh = 62.0, nominalAh = 100.0, cycles = 1,
        productionDate = ProductionDate(2024, 1, 1), balanceMask = 0, protectionBits = 0,
        softwareVersion = 0, soc = soc, chargeFetOn = true, dischargeFetOn = true, cellCount = 8,
        temperaturesC = temps,
    )

    private fun config(kind: AlertKind, value: Double, master: Boolean = true) =
        AlertConfig(masterEnabled = master).withRule(kind, AlertRule(true, value))

    private val engine = AlertEngine(debounceMs = 3_000, repeatMs = 600_000)

    @Test
    fun `nothing fires while every limit is disabled`() {
        assertTrue(engine.evaluate(info(volts = 99.0, temps = listOf(90.0)), AlertConfig(masterEnabled = true), 0).isEmpty())
    }

    @Test
    fun `master switch off silences enabled rules`() {
        val cfg = config(AlertKind.TEMP_HIGH, 40.0, master = false)
        assertTrue(engine.evaluate(info(temps = listOf(60.0)), cfg, 0).isEmpty())
        assertTrue(engine.evaluate(info(temps = listOf(60.0)), cfg, 10_000).isEmpty())
    }

    @Test
    fun `limit must stay exceeded for the debounce time before firing`() {
        val cfg = config(AlertKind.TEMP_HIGH, 40.0)
        val hot = info(temps = listOf(41.0))
        assertTrue(engine.evaluate(hot, cfg, 0).isEmpty())
        assertTrue(engine.evaluate(hot, cfg, 2_000).isEmpty())
        val events = engine.evaluate(hot, cfg, 3_000)
        assertEquals(1, events.size)
        val fired = events.single() as AlertEvent.Triggered
        assertEquals(AlertKind.TEMP_HIGH, fired.kind)
        assertEquals(41.0, fired.value, 1e-9)
        assertEquals(40.0, fired.threshold, 1e-9)
    }

    @Test
    fun `a short spike does not fire`() {
        val cfg = config(AlertKind.TEMP_HIGH, 40.0)
        engine.evaluate(info(temps = listOf(41.0)), cfg, 0)
        engine.evaluate(info(temps = listOf(35.0)), cfg, 2_000) // back to normal, timer resets
        assertTrue(engine.evaluate(info(temps = listOf(41.0)), cfg, 4_000).isEmpty())
        assertTrue(engine.evaluate(info(temps = listOf(41.0)), cfg, 6_000).isEmpty())
    }

    @Test
    fun `fires once then reminds after the repeat interval`() {
        val cfg = config(AlertKind.VOLTAGE_HIGH, 29.0)
        val high = info(volts = 29.5)
        engine.evaluate(high, cfg, 0)
        assertEquals(1, engine.evaluate(high, cfg, 3_000).size)
        assertTrue(engine.evaluate(high, cfg, 60_000).isEmpty())
        val reminder = engine.evaluate(high, cfg, 3_000 + 600_000).single() as AlertEvent.Triggered
        assertTrue(reminder.repeat)
    }

    @Test
    fun `clears only after recovering past the hysteresis margin`() {
        val cfg = config(AlertKind.VOLTAGE_HIGH, 29.0)
        engine.evaluate(info(volts = 29.5), cfg, 0)
        engine.evaluate(info(volts = 29.5), cfg, 3_000)
        // 28.9 V is under the limit but inside the 2 % band: still active, no event.
        assertTrue(engine.evaluate(info(volts = 28.9), cfg, 4_000).isEmpty())
        val cleared = engine.evaluate(info(volts = 28.0), cfg, 5_000).single()
        assertEquals(AlertEvent.Cleared(AlertKind.VOLTAGE_HIGH), cleared)
    }

    @Test
    fun `low limits fire when the value drops under the threshold`() {
        val cfg = config(AlertKind.VOLTAGE_LOW, 24.0)
        engine.evaluate(info(volts = 23.5), cfg, 0)
        assertEquals(AlertKind.VOLTAGE_LOW, engine.evaluate(info(volts = 23.5), cfg, 3_000).single().kind)
    }

    @Test
    fun `discharge limits use the magnitude of negative current and power`() {
        val current = config(AlertKind.DISCHARGE_CURRENT_HIGH, 10.0)
        engine.evaluate(info(amps = -12.0), current, 0)
        assertEquals(AlertKind.DISCHARGE_CURRENT_HIGH, engine.evaluate(info(amps = -12.0), current, 3_000).single().kind)

        val power = config(AlertKind.DISCHARGE_POWER_HIGH, 200.0)
        val e = AlertEngine(debounceMs = 0)
        val events = e.evaluate(info(volts = 26.0, amps = -10.0), power, 0) // -260 W
        assertEquals(AlertKind.DISCHARGE_POWER_HIGH, events.single().kind)
    }

    @Test
    fun `charge limits ignore discharging`() {
        val e = AlertEngine(debounceMs = 0)
        val cfg = config(AlertKind.CHARGE_CURRENT_HIGH, 5.0)
        assertTrue(e.evaluate(info(amps = -20.0), cfg, 0).isEmpty())
        assertEquals(1, e.evaluate(info(amps = 8.0), cfg, 1).size)
    }

    @Test
    fun `low charge level is ignored while charging`() {
        val e = AlertEngine(debounceMs = 0)
        val cfg = config(AlertKind.SOC_LOW, 20.0)
        assertTrue(e.evaluate(info(soc = 10, amps = 5.0), cfg, 0).isEmpty())
        assertEquals(1, e.evaluate(info(soc = 10, amps = -2.0), cfg, 1).size)
    }

    @Test
    fun `unplugged temperature sensors are ignored`() {
        val e = AlertEngine(debounceMs = 0)
        val cfg = config(AlertKind.TEMP_LOW, 5.0)
        assertTrue(e.evaluate(info(temps = listOf(-273.1, 25.0)), cfg, 0).isEmpty())
    }

    @Test
    fun `disabling a firing rule clears it`() {
        val e = AlertEngine(debounceMs = 0)
        e.evaluate(info(temps = listOf(50.0)), config(AlertKind.TEMP_HIGH, 40.0), 0)
        val events = e.evaluate(info(temps = listOf(50.0)), AlertConfig(masterEnabled = true), 1)
        assertEquals(AlertEvent.Cleared(AlertKind.TEMP_HIGH), events.single())
    }

    @Test
    fun `reset forgets active alerts`() {
        val e = AlertEngine(debounceMs = 0)
        val cfg = config(AlertKind.TEMP_HIGH, 40.0)
        e.evaluate(info(temps = listOf(50.0)), cfg, 0)
        e.reset()
        assertEquals(1, e.evaluate(info(temps = listOf(50.0)), cfg, 1).size) // fires again, not "already active"
    }
}
