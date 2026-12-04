package com.mibateria.app.remote

import com.mibateria.protocol.BatteryInfo
import com.mibateria.protocol.ProductionDate
import kotlinx.serialization.Serializable

/**
 * One reading as it travels from the repeater to a remote viewer, both in the live broadcast and in
 * the stored last state. Temperatures are in °C; each viewer converts to their own unit.
 */
@Serializable
data class Telemetry(
    val totalVoltage: Double,
    val currentAmps: Double,
    val residualAh: Double,
    val nominalAh: Double,
    val cycles: Int,
    val productionYear: Int,
    val productionMonth: Int,
    val productionDay: Int,
    val balanceMask: Long,
    val protectionBits: Int,
    val softwareVersion: Int,
    val soc: Int,
    val chargeFetOn: Boolean,
    val dischargeFetOn: Boolean,
    val cellCount: Int,
    val temperaturesC: List<Double>,
    val cells: List<Double>,
    val hardware: String? = null,
) {
    fun toBatteryInfo() = BatteryInfo(
        totalVoltage = totalVoltage,
        currentAmps = currentAmps,
        residualAh = residualAh,
        nominalAh = nominalAh,
        cycles = cycles,
        productionDate = ProductionDate(productionYear, productionMonth, productionDay),
        balanceMask = balanceMask,
        protectionBits = protectionBits,
        softwareVersion = softwareVersion,
        soc = soc,
        chargeFetOn = chargeFetOn,
        dischargeFetOn = dischargeFetOn,
        cellCount = cellCount,
        temperaturesC = temperaturesC,
    )

    companion object {
        fun of(info: BatteryInfo, cells: List<Double>, hardware: String?) = Telemetry(
            totalVoltage = info.totalVoltage,
            currentAmps = info.currentAmps,
            residualAh = info.residualAh,
            nominalAh = info.nominalAh,
            cycles = info.cycles,
            productionYear = info.productionDate.year,
            productionMonth = info.productionDate.month,
            productionDay = info.productionDate.day,
            balanceMask = info.balanceMask,
            protectionBits = info.protectionBits,
            softwareVersion = info.softwareVersion,
            soc = info.soc,
            chargeFetOn = info.chargeFetOn,
            dischargeFetOn = info.dischargeFetOn,
            cellCount = info.cellCount,
            temperaturesC = info.temperaturesC,
            cells = cells,
            hardware = hardware,
        )
    }
}

/** What each member of a battery channel announces through Presence. */
@Serializable
data class PresenceInfo(val role: String) {
    companion object {
        const val VIEWER = "viewer"
    }
}

/** Names shared by the publishing and the watching side. */
object BatteryChannel {
    const val EVENT = "telemetry"

    fun topic(channelKey: String) = "battery:$channelKey"
}
