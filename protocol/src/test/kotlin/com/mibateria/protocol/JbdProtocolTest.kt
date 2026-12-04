package com.mibateria.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JbdProtocolTest {

    private fun hex(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    /** Builds a response frame the way the BMS does. */
    private fun response(cmd: Int, data: ByteArray, status: Int = 0): ByteArray {
        val summed = IntArray(data.size + 2)
        summed[0] = status
        summed[1] = data.size
        data.forEachIndexed { i, b -> summed[i + 2] = b.toInt() and 0xFF }
        val chk = JbdProtocol.checksum(summed)
        return hex(0xDD, cmd, status, data.size) + data + hex(chk shr 8, chk and 0xFF, 0x77)
    }

    private fun u16(v: Int) = hex(v shr 8, v and 0xFF)

    /** The values visible in the original app's dashboard screenshot. */
    private fun sampleBasicInfo(currentRaw: Int = 805): ByteArray =
        u16(2665) + // 26.65 V
            u16(currentRaw) +
            u16(6200) + // 62.00 Ah
            u16(10000) + // 100.00 Ah
            u16(52) + // cycles
            u16(((24) shl 9) or (11 shl 5) or 23) + // 2024-11-23
            u16(0) + u16(0) + // balance
            u16(0) + // protection
            hex(0x14, 62, 0x03, 8, 3) + // sw version, soc, fet, cells, ntc count
            u16(2731 + 302) + u16(2731 + 296) + u16(2731 + 297)

    @Test
    fun `read requests match known JBD frames`() {
        assertArrayEquals(hex(0xDD, 0xA5, 0x03, 0x00, 0xFF, 0xFD, 0x77), JbdProtocol.readRequest(0x03))
        assertArrayEquals(hex(0xDD, 0xA5, 0x04, 0x00, 0xFF, 0xFC, 0x77), JbdProtocol.readRequest(0x04))
        assertArrayEquals(hex(0xDD, 0xA5, 0x05, 0x00, 0xFF, 0xFB, 0x77), JbdProtocol.readRequest(0x05))
    }

    @Test
    fun `mos control frames match known JBD frames`() {
        assertArrayEquals(
            hex(0xDD, 0x5A, 0xE1, 0x02, 0x00, 0x00, 0xFF, 0x1D, 0x77),
            JbdProtocol.mosControl(chargeEnabled = true, dischargeEnabled = true),
        )
        assertArrayEquals(
            hex(0xDD, 0x5A, 0xE1, 0x02, 0x00, 0x01, 0xFF, 0x1C, 0x77),
            JbdProtocol.mosControl(chargeEnabled = false, dischargeEnabled = true),
        )
        assertArrayEquals(
            hex(0xDD, 0x5A, 0xE1, 0x02, 0x00, 0x03, 0xFF, 0x1A, 0x77),
            JbdProtocol.mosControl(chargeEnabled = false, dischargeEnabled = false),
        )
    }

    @Test
    fun `basic info decodes the screenshot values`() {
        val frames = JbdFrameAssembler().feed(response(0x03, sampleBasicInfo()))
        assertEquals(1, frames.size)
        val info = JbdParser.parseBasicInfo(frames.single().data)
        assertNotNull(info)
        info!!
        assertEquals(26.65, info.totalVoltage, 1e-9)
        assertEquals(8.05, info.currentAmps, 1e-9)
        assertEquals(214.53, info.powerWatts, 0.01)
        assertEquals(62, info.soc)
        assertEquals(52, info.cycles)
        assertEquals(8, info.cellCount)
        assertEquals("2024-11-23", info.productionDate.toString())
        assertTrue(info.chargeFetOn && info.dischargeFetOn)
        assertEquals(listOf(30.2, 29.6, 29.7), info.temperaturesC)
        assertTrue(info.protections.isEmpty())
        assertFalse(info.isBalancing)
    }

    @Test
    fun `estimated charge time is remaining capacity over charge current`() {
        // (100 Ah - 62 Ah) / 8.05 A = 4.72 h, the original app shows 4H 42m for the same reading.
        val info = JbdParser.parseBasicInfo(sampleBasicInfo())!!
        assertEquals(38.0 / 8.05, info.hoursToFull!!, 1e-9)
        assertNull(info.hoursToEmpty)
    }

    @Test
    fun `negative current means discharging`() {
        val raw = (-270) and 0xFFFF // -2.70 A as in the second screenshot
        val info = JbdParser.parseBasicInfo(sampleBasicInfo(currentRaw = raw))!!
        assertEquals(-2.70, info.currentAmps, 1e-9)
        assertEquals(-71.96, info.powerWatts, 0.01)
        assertTrue(info.isDischarging)
        assertNull(info.hoursToFull)
        assertEquals(62.0 / 2.70, info.hoursToEmpty!!, 1e-9)
    }

    @Test
    fun `frames split across 20 byte notifications are reassembled`() {
        val frame = response(0x03, sampleBasicInfo())
        val assembler = JbdFrameAssembler()
        val out = frame.toList().chunked(20).flatMap { assembler.feed(it.toByteArray()) }
        assertEquals(1, out.size)
        assertEquals(0x03, out.single().command)
    }

    @Test
    fun `corrupt checksum is skipped and the next frame still parses`() {
        val good = response(0x04, u16(3320) + u16(3321))
        val bad = good.copyOf().also { it[it.size - 3] = (it[it.size - 3] + 1).toByte() }
        val frames = JbdFrameAssembler().feed(bad + good)
        assertEquals(1, frames.size)
        assertEquals(listOf(3.32, 3.321), JbdParser.parseCellVoltages(frames.single().data))
    }

    @Test
    fun `leading garbage is ignored`() {
        val frames = JbdFrameAssembler().feed(hex(0x00, 0x12) + response(0x05, "SP08S025".toByteArray()))
        assertEquals("SP08S025", JbdParser.parseHardwareVersion(frames.single().data))
    }

    @Test
    fun `protection and balance bits are decoded`() {
        val data = sampleBasicInfo()
        data[13] = 0x05 // balance low word: cells 1 and 3
        data[17] = 0x03 // cell over + under voltage
        val info = JbdParser.parseBasicInfo(data)!!
        assertEquals(setOf(Protection.CELL_OVER_VOLTAGE, Protection.CELL_UNDER_VOLTAGE), info.protections)
        assertTrue(info.isCellBalancing(0) && !info.isCellBalancing(1) && info.isCellBalancing(2))
    }

    @Test
    fun `truncated payloads are rejected`() {
        assertNull(JbdParser.parseBasicInfo(ByteArray(10)))
        assertNull(JbdParser.parseCellVoltages(ByteArray(3)))
    }

    @Test
    fun `error status is surfaced`() {
        val frame = JbdFrameAssembler().feed(response(0xE1, ByteArray(0), status = 0x80)).single()
        assertFalse(frame.isOk)
    }
}
