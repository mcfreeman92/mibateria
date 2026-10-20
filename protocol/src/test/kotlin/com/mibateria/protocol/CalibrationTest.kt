package com.mibateria.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CalibrationTest {
    private fun hex(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    private fun info(amps: Double) = BatteryInfo(
        totalVoltage = 26.6, currentAmps = amps, residualAh = 62.0, nominalAh = 100.0, cycles = 1,
        productionDate = ProductionDate(2024, 1, 1), balanceMask = 0, protectionBits = 0,
        softwareVersion = 0, soc = 62, chargeFetOn = true, dischargeFetOn = true, cellCount = 8, temperaturesC = listOf(30.0),
    )

    private val cells = listOf(3.414, 3.405, 3.408, 3.397, 3.400, 3.397, 3.403, 3.416)

    // ---- frames (expected bytes computed independently; enter / exit match the published ones) ----

    @Test
    fun `factory mode frames match the published packets`() {
        assertArrayEquals(hex(0xDD, 0x5A, 0x00, 0x02, 0x56, 0x78, 0xFF, 0x30, 0x77), JbdProtocol.enterFactoryMode())
        assertArrayEquals(hex(0xDD, 0x5A, 0x01, 0x02, 0x28, 0x28, 0xFF, 0xAD, 0x77), JbdProtocol.exitFactoryMode(save = true))
        assertArrayEquals(hex(0xDD, 0x5A, 0x01, 0x02, 0x00, 0x00, 0xFF, 0xFD, 0x77), JbdProtocol.exitFactoryMode(save = false))
    }

    @Test
    fun `calibration frames use the documented registers and units`() {
        assertArrayEquals(hex(0xDD, 0x5A, 0xAD, 0x02, 0x00, 0x00, 0xFF, 0x51, 0x77), CalibrationOp.IdleCurrent.frame())
        assertArrayEquals(hex(0xDD, 0x5A, 0xAE, 0x02, 0x03, 0x25, 0xFF, 0x28, 0x77), CalibrationOp.ChargeCurrent(8.05).frame()) // 805 x 10 mA
        assertArrayEquals(hex(0xDD, 0x5A, 0xAF, 0x02, 0x04, 0xD2, 0xFE, 0x79, 0x77), CalibrationOp.DischargeCurrent(12.34).frame())
        assertArrayEquals(hex(0xDD, 0x5A, 0xB0, 0x02, 0x0D, 0x56, 0xFE, 0xEB, 0x77), CalibrationOp.CellVoltage(0, 3414).frame()) // cell 1
        assertArrayEquals(hex(0xDD, 0x5A, 0xB7, 0x02, 0x0D, 0x58, 0xFE, 0xE2, 0x77), CalibrationOp.CellVoltage(7, 3416).frame()) // cell 8
    }

    @Test
    fun `a calibration response is an ok frame for the same register`() {
        // The BMS answers a write with DD <register> 00 00 <chk> 77 (checksum of status 0 / length 0 is 0x0000).
        val parsed = JbdFrameAssembler().feed(hex(0xDD, 0xAE, 0x00, 0x00, 0x00, 0x00, 0x77)).single()
        assertEquals(0xAE, parsed.command)
        assertTrue(parsed.isOk)
        val rejected = JbdFrameAssembler().feed(hex(0xDD, 0xAE, 0x80, 0x00, 0xFF, 0x80, 0x77)).single()
        assertFalse(rejected.isOk)
    }

    @Test
    fun `register values are range checked`() {
        assertThrows(IllegalArgumentException::class.java) { JbdProtocol.writeRegister(0xAE, 70_000) }
        assertThrows(IllegalArgumentException::class.java) { JbdProtocol.writeRegister(0xAE, -1) }
    }

    // ---- safety checks ------------------------------------------------------------------------

    @Test
    fun `idle calibration needs no current`() {
        assertNull(CalibrationRules.precheck(CalibrationOp.IdleCurrent, info(0.1), cells))
        assertEquals(CalibrationFailure.NeedsIdle, CalibrationRules.precheck(CalibrationOp.IdleCurrent, info(3.0), cells))
        assertEquals(CalibrationFailure.NeedsIdle, CalibrationRules.precheck(CalibrationOp.IdleCurrent, info(-3.0), cells))
    }

    @Test
    fun `charge calibration needs charging and a plausible value`() {
        assertNull(CalibrationRules.precheck(CalibrationOp.ChargeCurrent(8.0), info(8.05), cells))
        assertEquals(CalibrationFailure.NeedsCharging, CalibrationRules.precheck(CalibrationOp.ChargeCurrent(8.0), info(-2.0), cells))
        assertEquals(CalibrationFailure.NeedsCharging, CalibrationRules.precheck(CalibrationOp.ChargeCurrent(8.0), info(0.0), cells))
        assertEquals(CalibrationFailure.ValueTooFarFromReading, CalibrationRules.precheck(CalibrationOp.ChargeCurrent(80.0), info(8.05), cells)) // typo for 8.0
        assertEquals(CalibrationFailure.ValueTooFarFromReading, CalibrationRules.precheck(CalibrationOp.ChargeCurrent(0.8), info(8.05), cells))
        assertEquals(CalibrationFailure.InvalidValue, CalibrationRules.precheck(CalibrationOp.ChargeCurrent(0.0), info(8.05), cells))
        assertEquals(CalibrationFailure.InvalidValue, CalibrationRules.precheck(CalibrationOp.ChargeCurrent(-8.0), info(8.05), cells))
    }

    @Test
    fun `discharge calibration needs discharging`() {
        assertNull(CalibrationRules.precheck(CalibrationOp.DischargeCurrent(2.7), info(-2.7), cells))
        assertEquals(CalibrationFailure.NeedsDischarging, CalibrationRules.precheck(CalibrationOp.DischargeCurrent(2.7), info(5.0), cells))
        assertEquals(CalibrationFailure.ValueTooFarFromReading, CalibrationRules.precheck(CalibrationOp.DischargeCurrent(27.0), info(-2.7), cells))
    }

    @Test
    fun `cell calibration checks the cell and the value`() {
        assertNull(CalibrationRules.precheck(CalibrationOp.CellVoltage(0, 3408), info(0.0), cells))
        assertEquals(CalibrationFailure.InvalidValue, CalibrationRules.precheck(CalibrationOp.CellVoltage(0, 341), info(0.0), cells)) // 341 instead of 3410 is below any real cell voltage
        assertEquals(CalibrationFailure.ValueTooFarFromReading, CalibrationRules.precheck(CalibrationOp.CellVoltage(0, 3900), info(0.0), cells))
        assertEquals(CalibrationFailure.NoData, CalibrationRules.precheck(CalibrationOp.CellVoltage(9, 3400), info(0.0), cells))
        assertEquals(CalibrationFailure.InvalidValue, CalibrationRules.precheck(CalibrationOp.CellVoltage(40, 3400), info(0.0), cells))
    }

    // ---- read-back verification ---------------------------------------------------------------

    @Test
    fun `verification compares the new reading with the requested value`() {
        val good = CalibrationRules.verify(CalibrationOp.ChargeCurrent(8.0), info(8.05), cells)
        assertTrue(good.matches)
        assertEquals(8.05, good.actual!!, 1e-9)
        assertFalse(CalibrationRules.verify(CalibrationOp.ChargeCurrent(8.0), info(4.0), cells).matches)
        assertTrue(CalibrationRules.verify(CalibrationOp.DischargeCurrent(2.7), info(-2.75), cells).matches)
        assertFalse(CalibrationRules.verify(CalibrationOp.DischargeCurrent(2.7), info(+2.7), cells).matches)
        assertTrue(CalibrationRules.verify(CalibrationOp.IdleCurrent, info(0.02), cells).matches)
        assertFalse(CalibrationRules.verify(CalibrationOp.IdleCurrent, info(0.6), cells).matches)
        assertTrue(CalibrationRules.verify(CalibrationOp.CellVoltage(0, 3416), info(0.0), cells).matches) // 3414 vs 3416: within 5 mV
        assertFalse(CalibrationRules.verify(CalibrationOp.CellVoltage(0, 3450), info(0.0), cells).matches)
    }
}
