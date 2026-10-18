package com.mibateria.protocol

data class ProductionDate(val year: Int, val month: Int, val day: Int) {
    override fun toString() = "%04d-%02d-%02d".format(year, month, day)
}

/** Protection flags reported by the BMS (bit positions of the protection status word). */
enum class Protection(val bit: Int) {
    CELL_OVER_VOLTAGE(0),
    CELL_UNDER_VOLTAGE(1),
    PACK_OVER_VOLTAGE(2),
    PACK_UNDER_VOLTAGE(3),
    CHARGE_OVER_TEMPERATURE(4),
    CHARGE_UNDER_TEMPERATURE(5),
    DISCHARGE_OVER_TEMPERATURE(6),
    DISCHARGE_UNDER_TEMPERATURE(7),
    CHARGE_OVER_CURRENT(8),
    DISCHARGE_OVER_CURRENT(9),
    SHORT_CIRCUIT(10),
    FRONT_END_IC_ERROR(11),
    MOS_SOFTWARE_LOCK(12),
}

/** Decoded "basic information" frame (command 0x03). Current is positive while charging. */
data class BatteryInfo(
    val totalVoltage: Double,
    val currentAmps: Double,
    val residualAh: Double,
    val nominalAh: Double,
    val cycles: Int,
    val productionDate: ProductionDate,
    val balanceMask: Long,
    val protectionBits: Int,
    val softwareVersion: Int,
    val soc: Int,
    val chargeFetOn: Boolean,
    val dischargeFetOn: Boolean,
    val cellCount: Int,
    val temperaturesC: List<Double>,
) {
    val powerWatts: Double get() = totalVoltage * currentAmps

    /** Energy still stored, estimated from the residual capacity at the present pack voltage. */
    val remainingWh: Double get() = residualAh * totalVoltage

    val isCharging: Boolean get() = currentAmps > IDLE_CURRENT_A
    val isDischarging: Boolean get() = currentAmps < -IDLE_CURRENT_A

    /** Hours until full at the present charge current, or null when not charging. */
    val hoursToFull: Double?
        get() = if (isCharging) ((nominalAh - residualAh).coerceAtLeast(0.0)) / currentAmps else null

    /** Hours until empty at the present discharge current, or null when not discharging. */
    val hoursToEmpty: Double?
        get() = if (isDischarging) residualAh / -currentAmps else null

    val protections: Set<Protection>
        get() = Protection.entries.filterTo(linkedSetOf()) { protectionBits and (1 shl it.bit) != 0 }

    val isBalancing: Boolean get() = balanceMask != 0L

    fun isCellBalancing(index: Int): Boolean = balanceMask and (1L shl index) != 0L

    private companion object {
        const val IDLE_CURRENT_A = 0.05
    }
}
