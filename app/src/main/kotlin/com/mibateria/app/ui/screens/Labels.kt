package com.mibateria.app.ui.screens

import androidx.annotation.StringRes
import com.mibateria.app.R
import com.mibateria.app.alerts.AlertGroup
import com.mibateria.app.alerts.AlertKind
import com.mibateria.protocol.CalibrationFailure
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

@StringRes
fun alertLabelRes(kind: AlertKind): Int = when (kind) {
    AlertKind.VOLTAGE_HIGH -> R.string.alert_voltage_high
    AlertKind.VOLTAGE_LOW -> R.string.alert_voltage_low
    AlertKind.CHARGE_CURRENT_HIGH -> R.string.alert_charge_current_high
    AlertKind.DISCHARGE_CURRENT_HIGH -> R.string.alert_discharge_current_high
    AlertKind.CHARGE_POWER_HIGH -> R.string.alert_charge_power_high
    AlertKind.DISCHARGE_POWER_HIGH -> R.string.alert_discharge_power_high
    AlertKind.TEMP_HIGH -> R.string.alert_temp_high
    AlertKind.TEMP_LOW -> R.string.alert_temp_low
    AlertKind.SOC_LOW -> R.string.alert_soc_low
}

@StringRes
fun alertTitleRes(kind: AlertKind): Int = when (kind) {
    AlertKind.VOLTAGE_HIGH -> R.string.alert_title_voltage_high
    AlertKind.VOLTAGE_LOW -> R.string.alert_title_voltage_low
    AlertKind.CHARGE_CURRENT_HIGH -> R.string.alert_title_charge_current_high
    AlertKind.DISCHARGE_CURRENT_HIGH -> R.string.alert_title_discharge_current_high
    AlertKind.CHARGE_POWER_HIGH -> R.string.alert_title_charge_power_high
    AlertKind.DISCHARGE_POWER_HIGH -> R.string.alert_title_discharge_power_high
    AlertKind.TEMP_HIGH -> R.string.alert_title_temp_high
    AlertKind.TEMP_LOW -> R.string.alert_title_temp_low
    AlertKind.SOC_LOW -> R.string.alert_title_soc_low
}

@StringRes
fun alertGroupRes(group: AlertGroup): Int = when (group) {
    AlertGroup.Voltage -> R.string.alerts_group_voltage
    AlertGroup.Current -> R.string.alerts_group_current
    AlertGroup.Power -> R.string.alerts_group_power
    AlertGroup.Temperature -> R.string.alerts_group_temperature
    AlertGroup.Charge -> R.string.alerts_group_charge
}

@StringRes
fun calibrationFailureRes(failure: CalibrationFailure): Int = when (failure) {
    CalibrationFailure.NotConnected -> R.string.cal_fail_not_connected
    CalibrationFailure.NoData -> R.string.cal_fail_no_data
    CalibrationFailure.InvalidValue -> R.string.cal_fail_invalid
    CalibrationFailure.NeedsIdle -> R.string.cal_fail_needs_idle
    CalibrationFailure.NeedsCharging -> R.string.cal_fail_needs_charging
    CalibrationFailure.NeedsDischarging -> R.string.cal_fail_needs_discharging
    CalibrationFailure.ValueTooFarFromReading -> R.string.cal_fail_too_far
    CalibrationFailure.FactoryModeRejected -> R.string.cal_fail_factory
    CalibrationFailure.WriteRejected -> R.string.cal_fail_write
    CalibrationFailure.SaveFailed -> R.string.cal_fail_save
    CalibrationFailure.Timeout -> R.string.cal_fail_timeout
}
