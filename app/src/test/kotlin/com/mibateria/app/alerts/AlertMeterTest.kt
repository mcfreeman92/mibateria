package com.mibateria.app.alerts

import com.mibateria.protocol.BatteryInfo
import com.mibateria.protocol.ProductionDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertMeterTest {
    private fun info(volts: Double = 26.65, amps: Double = -2.7, soc: Int = 62, temps: List<Double> = listOf(30.0, 31.0)) = BatteryInfo(
        totalVoltage = volts, currentAmps = amps, residualAh = 62.0, nominalAh = 100.0, cycles = 1,
        productionDate = ProductionDate(2024, 1, 1), balanceMask = 0, protectionBits = 0,
        softwareVersion = 0, soc = soc, chargeFetOn = true, dischargeFetOn = true, cellCount = 8, temperaturesC = temps,
    )

    @Test
    fun `voltage scale follows the cell count`() {
        val s = AlertMeter.scale(AlertKind.VOLTAGE_HIGH, 28.0, cellCount = 8)
        assertEquals(20.0, s.min, 1e-9)
        assertEquals(29.2, s.max, 1e-9)
        assertEquals(0.5f, s.fraction(24.6), 1e-6f)
    }

    @Test
    fun `scale is widened so the limit always fits`() {
        val s = AlertMeter.scale(AlertKind.VOLTAGE_HIGH, 33.0, cellCount = 8)
        assertTrue(s.max > 33.0)
        val f = s.fraction(33.0)
        assertTrue(f > 0f && f < 1f)
        val t = AlertMeter.scale(AlertKind.TEMP_LOW, -20.0, cellCount = 8)
        assertTrue(t.min < -20.0)
    }

    @Test
    fun `current and power scales leave 25 percent headroom over the limit`() {
        val s = AlertMeter.scale(AlertKind.DISCHARGE_CURRENT_HIGH, 80.0, 8)
        assertEquals(0.8f, s.fraction(80.0), 1e-6f)
        assertEquals(0.0, AlertMeter.scale(AlertKind.CHARGE_POWER_HIGH, 0.0, 8).min, 0.0) // a zero limit does not divide by zero
        assertTrue(AlertMeter.scale(AlertKind.CHARGE_POWER_HIGH, 0.0, 8).max > 0.0)
    }

    @Test
    fun `charge level uses 0 to 100 and is shown even while charging`() {
        val charging = info(soc = 40, amps = 8.0)
        assertNull(AlertKind.SOC_LOW.measure(charging)) // the alert itself ignores charging
        assertEquals(40.0, AlertMeter.reading(AlertKind.SOC_LOW, charging)!!, 0.0) // the meter does not
        assertEquals(0.4f, AlertMeter.scale(AlertKind.SOC_LOW, 20.0, 8).fraction(40.0), 1e-6f)
    }

    @Test
    fun `charge and discharge meters only react in their own direction`() {
        val discharging = info(amps = -10.0)
        val s = AlertMeter.scale(AlertKind.CHARGE_CURRENT_HIGH, 50.0, 8)
        assertEquals(0f, s.fraction(AlertMeter.reading(AlertKind.CHARGE_CURRENT_HIGH, discharging)!!), 0f)
        assertTrue(s.fraction(AlertMeter.reading(AlertKind.DISCHARGE_CURRENT_HIGH, discharging)!!) > 0f)
    }

    @Test
    fun `danger runs green to red up to the limit for maximum limits`() {
        val lf = 0.8f
        assertEquals(0f, AlertMeter.danger(AlertKind.TEMP_HIGH, 0f, lf), 1e-6f)
        assertEquals(0.5f, AlertMeter.danger(AlertKind.TEMP_HIGH, 0.4f, lf), 1e-6f)
        assertEquals(1f, AlertMeter.danger(AlertKind.TEMP_HIGH, 0.8f, lf), 1e-6f)
        assertEquals(1f, AlertMeter.danger(AlertKind.TEMP_HIGH, 0.95f, lf), 1e-6f) // past the limit
    }

    @Test
    fun `danger is mirrored for minimum limits`() {
        val lf = 0.2f
        assertEquals(1f, AlertMeter.danger(AlertKind.SOC_LOW, 0f, lf), 1e-6f)
        assertEquals(1f, AlertMeter.danger(AlertKind.SOC_LOW, 0.2f, lf), 1e-6f)
        assertEquals(0f, AlertMeter.danger(AlertKind.SOC_LOW, 1f, lf), 1e-6f)
    }

    @Test
    fun `danger never divides by zero at the ends of the bar`() {
        assertEquals(1f, AlertMeter.danger(AlertKind.TEMP_HIGH, 0.5f, 0f), 0f)
        assertEquals(1f, AlertMeter.danger(AlertKind.SOC_LOW, 0.5f, 1f), 0f)
    }

    @Test
    fun `alarming only when enabled and past the limit`() {
        val hot = info(temps = listOf(50.0))
        assertTrue(AlertMeter.isAlarming(AlertKind.TEMP_HIGH, hot, AlertRule(true, 45.0)))
        assertFalse(AlertMeter.isAlarming(AlertKind.TEMP_HIGH, hot, AlertRule(false, 45.0)))
        assertFalse(AlertMeter.isAlarming(AlertKind.TEMP_HIGH, info(temps = listOf(40.0)), AlertRule(true, 45.0)))
        assertTrue(AlertMeter.isAlarming(AlertKind.VOLTAGE_LOW, info(volts = 23.0), AlertRule(true, 24.0)))
        assertFalse(AlertMeter.isAlarming(AlertKind.SOC_LOW, info(soc = 10, amps = 5.0), AlertRule(true, 20.0))) // charging: no alert
    }
}
