package com.mibateria.app.ui.screens

import androidx.annotation.StringRes
import com.mibateria.app.R
import com.mibateria.protocol.Protection

@StringRes
fun protectionLabel(p: Protection): Int = when (p) {
    Protection.CELL_OVER_VOLTAGE -> R.string.prot_cell_over_voltage
    Protection.CELL_UNDER_VOLTAGE -> R.string.prot_cell_under_voltage
    Protection.PACK_OVER_VOLTAGE -> R.string.prot_pack_over_voltage
    Protection.PACK_UNDER_VOLTAGE -> R.string.prot_pack_under_voltage
    Protection.CHARGE_OVER_TEMPERATURE -> R.string.prot_charge_over_temperature
    Protection.CHARGE_UNDER_TEMPERATURE -> R.string.prot_charge_under_temperature
    Protection.DISCHARGE_OVER_TEMPERATURE -> R.string.prot_discharge_over_temperature
    Protection.DISCHARGE_UNDER_TEMPERATURE -> R.string.prot_discharge_under_temperature
    Protection.CHARGE_OVER_CURRENT -> R.string.prot_charge_over_current
    Protection.DISCHARGE_OVER_CURRENT -> R.string.prot_discharge_over_current
    Protection.SHORT_CIRCUIT -> R.string.prot_short_circuit
    Protection.FRONT_END_IC_ERROR -> R.string.prot_front_end_ic_error
    Protection.MOS_SOFTWARE_LOCK -> R.string.prot_mos_software_lock
}
