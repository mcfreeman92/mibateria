package com.mibateria.protocol

/** Decoders for the payloads of [JbdFrame]s. Each returns null when the payload is malformed. */
object JbdParser {
    private const val BASIC_INFO_MIN_SIZE = 23

    fun parseBasicInfo(data: ByteArray): BatteryInfo? {
        if (data.size < BASIC_INFO_MIN_SIZE) return null
        val ntcCount = data.u8(22)
        if (data.size < BASIC_INFO_MIN_SIZE + ntcCount * 2) return null

        val date = data.u16(10)
        return BatteryInfo(
            totalVoltage = data.u16(0) / 100.0,
            currentAmps = data.s16(2) / 100.0,
            residualAh = data.u16(4) / 100.0,
            nominalAh = data.u16(6) / 100.0,
            cycles = data.u16(8),
            productionDate = ProductionDate(
                year = 2000 + (date shr 9),
                month = (date shr 5) and 0x0F,
                day = date and 0x1F,
            ),
            balanceMask = data.u16(12).toLong() or (data.u16(14).toLong() shl 16),
            protectionBits = data.u16(16),
            softwareVersion = data.u8(18),
            soc = data.u8(19),
            chargeFetOn = data.u8(20) and 0x01 != 0,
            dischargeFetOn = data.u8(20) and 0x02 != 0,
            cellCount = data.u8(21),
            temperaturesC = List(ntcCount) { (data.u16(23 + it * 2) - 2731) / 10.0 },
        )
    }

    /** Cell voltages in volts, one entry per cell. */
    fun parseCellVoltages(data: ByteArray): List<Double>? {
        if (data.size % 2 != 0) return null
        return List(data.size / 2) { data.u16(it * 2) / 1000.0 }
    }

    fun parseHardwareVersion(data: ByteArray): String =
        data.toString(Charsets.US_ASCII).trim { it <= ' ' }

    private fun ByteArray.u8(i: Int) = this[i].toInt() and 0xFF
    private fun ByteArray.u16(i: Int) = (u8(i) shl 8) or u8(i + 1)
    private fun ByteArray.s16(i: Int) = u16(i).toShort().toInt()
}
