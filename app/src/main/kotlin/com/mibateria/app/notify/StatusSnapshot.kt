package com.mibateria.app.notify

import com.mibateria.protocol.BatteryInfo

enum class PowerState { Charging, Discharging, Idle }

/** Everything the status-bar notification shows, decoupled from the BLE client. */
data class StatusSnapshot(
    val deviceName: String? = null,
    val connected: Boolean = false,
    val soc: Int? = null,
    val state: PowerState = PowerState.Idle,
    val powerWatts: Double = 0.0,
    val hoursToEmpty: Double? = null,
    val hoursToFull: Double? = null,
    val showPower: Boolean = true,
) {
    companion object {
        fun of(info: BatteryInfo?, connected: Boolean, deviceName: String?, showPower: Boolean) = StatusSnapshot(
            deviceName = deviceName,
            connected = connected,
            soc = info?.soc,
            state = when {
                info == null -> PowerState.Idle
                info.isCharging -> PowerState.Charging
                info.isDischarging -> PowerState.Discharging
                else -> PowerState.Idle
            },
            powerWatts = info?.powerWatts ?: 0.0,
            hoursToEmpty = info?.hoursToEmpty,
            hoursToFull = info?.hoursToFull,
            showPower = showPower,
        )
    }
}
