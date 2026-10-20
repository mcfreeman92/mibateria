package com.mibateria.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mibateria.app.R
import com.mibateria.app.ble.CalibrationState
import com.mibateria.app.ui.components.AppHeader
import com.mibateria.protocol.BatteryInfo
import com.mibateria.protocol.CalibrationOp
import com.mibateria.protocol.CalibrationResult

private enum class Fet { Charge, Discharge }
private enum class Page { Main, VoltageCalibration }

/** What the confirmation dialog on screen is about. */
private sealed interface ControlDialog {
    data class MosOff(val fet: Fet) : ControlDialog
    data object CurrentCalibration : ControlDialog
    data class Unavailable(@StringRes val label: Int) : ControlDialog
    data class CellCalibration(val cellIndex: Int, val millivolts: Int, val currentMv: Int) : ControlDialog
}

/**
 * Charge / discharge switches plus the maintenance functions of the original app. Turning a MOSFET off
 * asks for confirmation; calibrations go through a confirmation and a progress dialog, and the result
 * is checked against a fresh reading.
 */
@Composable
fun ControlScreen(
    battery: BatteryInfo?,
    cells: List<Double>,
    calibration: CalibrationState,
    onSetMos: (chargeEnabled: Boolean, dischargeEnabled: Boolean) -> Unit,
    onCalibrate: (CalibrationOp) -> Unit,
    onDismissCalibration: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var page by rememberSaveable { mutableStateOf(Page.Main) }
    var dialog by remember { mutableStateOf<ControlDialog?>(null) }
    BackHandler(enabled = page == Page.VoltageCalibration) { page = Page.Main }

    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        if (page == Page.VoltageCalibration && battery != null) {
            AppHeader(
                stringResource(R.string.fn_voltage_cal),
                titlePadding = 56.dp,
                start = {
                    IconButton(onClick = { page = Page.Main }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.devices_back), tint = MaterialTheme.colorScheme.onPrimary)
                    }
                },
            )
            VoltageCalibrationPage(cells) { index, mv -> dialog = ControlDialog.CellCalibration(index, mv, (cells[index] * 1000).toInt()) }
        } else {
            AppHeader(stringResource(R.string.control_title))
            if (battery == null) {
                Text(stringResource(R.string.control_not_connected), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                MainPage(
                    battery = battery,
                    onToggle = { fet, on ->
                        if (on) {
                            if (fet == Fet.Charge) onSetMos(true, battery.dischargeFetOn) else onSetMos(battery.chargeFetOn, true)
                        } else {
                            dialog = ControlDialog.MosOff(fet)
                        }
                    },
                    onCurrentCalibration = { dialog = ControlDialog.CurrentCalibration },
                    onVoltageCalibration = { page = Page.VoltageCalibration },
                    onUnavailable = { dialog = ControlDialog.Unavailable(it) },
                )
            }
        }
    }

    ControlDialogs(
        dialog = dialog,
        battery = battery,
        onDismiss = { dialog = null },
        onSetMos = onSetMos,
        onCalibrate = { dialog = null; onCalibrate(it) },
    )
    CalibrationDialogs(calibration, onDismissCalibration)
}

// ---- Main page ------------------------------------------------------------------------------------

@Composable
private fun MainPage(
    battery: BatteryInfo,
    onToggle: (Fet, Boolean) -> Unit,
    onCurrentCalibration: () -> Unit,
    onVoltageCalibration: () -> Unit,
    onUnavailable: (Int) -> Unit,
) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 20.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FetColumn(stringResource(R.string.control_charge), battery.chargeFetOn, bolt = true, Modifier.weight(1f)) { onToggle(Fet.Charge, it) }
            Box(Modifier.width(1.dp).height(96.dp).background(MaterialTheme.colorScheme.surfaceVariant))
            FetColumn(stringResource(R.string.control_discharge), battery.dischargeFetOn, bolt = false, Modifier.weight(1f)) { onToggle(Fet.Discharge, it) }
        }
        Text(
            stringResource(R.string.control_warning),
            Modifier.padding(top = 12.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        HorizontalDivider(Modifier.padding(vertical = 20.dp), color = MaterialTheme.colorScheme.surfaceVariant)

        Text(stringResource(R.string.control_functions), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            FunctionTile(stringResource(R.string.fn_current_cal), Modifier.weight(1f), onClick = onCurrentCalibration) { GlyphLetter("A") }
            FunctionTile(stringResource(R.string.fn_voltage_cal), Modifier.weight(1f), onClick = onVoltageCalibration) { GlyphLetter("V") }
            FunctionTile(stringResource(R.string.fn_autobalance), Modifier.weight(1f), available = false, onClick = { onUnavailable(R.string.fn_autobalance) }) { GlyphIcon(Icons.Filled.Share) }
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            FunctionTile(stringResource(R.string.fn_clear_warning), Modifier.weight(1f), available = false, onClick = { onUnavailable(R.string.fn_clear_warning) }) { GlyphIcon(Icons.Filled.Warning) }
            FunctionTile(stringResource(R.string.fn_reset_capacity), Modifier.weight(1f), available = false, onClick = { onUnavailable(R.string.fn_reset_capacity) }) { GlyphIcon(Icons.Filled.Refresh) }
            Spacer(Modifier.weight(1f))
        }
        Text(
            stringResource(R.string.cal_footnote),
            Modifier.padding(top = 24.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Battery glyph, its state and a switch, like the original app's charge / discharge switches. */
@Composable
private fun FetColumn(label: String, enabled: Boolean, bolt: Boolean, modifier: Modifier, onChange: (Boolean) -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium)
        BatteryGlyph(bolt, Modifier.size(width = 44.dp, height = 64.dp).alpha(if (enabled) 1f else 0.4f))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Switch(checked = enabled, onCheckedChange = onChange)
            Text(
                stringResource(if (enabled) R.string.rt_on else R.string.rt_off),
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun BatteryGlyph(bolt: Boolean, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val stroke = 3.dp.toPx()
        val cap = size.width * 0.34f
        drawRoundRect(color, Offset((size.width - cap) / 2, 0f), Size(cap, stroke * 2), CornerRadius(stroke))
        drawRoundRect(color, Offset(stroke / 2, stroke * 2), Size(size.width - stroke, size.height - stroke * 2.5f), CornerRadius(stroke * 2.2f), style = Stroke(stroke))
        val cx = size.width / 2
        val top = size.height * 0.28f
        val bottom = size.height * 0.88f
        val path = Path().apply {
            if (bolt) {
                moveTo(cx + 3.dp.toPx(), top)
                lineTo(cx - 8.dp.toPx(), (top + bottom) / 2 + 2.dp.toPx())
                lineTo(cx - 1.dp.toPx(), (top + bottom) / 2 + 2.dp.toPx())
                lineTo(cx - 3.dp.toPx(), bottom)
                lineTo(cx + 8.dp.toPx(), (top + bottom) / 2 - 2.dp.toPx())
                lineTo(cx + 1.dp.toPx(), (top + bottom) / 2 - 2.dp.toPx())
                close()
            } else {
                // a plug-less "outflow" mark: a downward arrow
                moveTo(cx - 3.dp.toPx(), top)
                lineTo(cx + 3.dp.toPx(), top)
                lineTo(cx + 3.dp.toPx(), (top + bottom) / 2)
                lineTo(cx + 8.dp.toPx(), (top + bottom) / 2)
                lineTo(cx, bottom)
                lineTo(cx - 8.dp.toPx(), (top + bottom) / 2)
                lineTo(cx - 3.dp.toPx(), (top + bottom) / 2)
                close()
            }
        }
        drawPath(path, color)
    }
}

@Composable
private fun FunctionTile(label: String, modifier: Modifier, available: Boolean = true, onClick: () -> Unit, glyph: @Composable () -> Unit) {
    Column(
        modifier.clickable(onClick = onClick).alpha(if (available) 1f else 0.45f).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.size(52.dp).border(2.dp, MaterialTheme.colorScheme.primary, CircleShape),
            contentAlignment = Alignment.Center,
        ) { glyph() }
        Text(label, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, minLines = 2, maxLines = 2)
    }
}

@Composable
private fun GlyphLetter(letter: String) =
    Text(letter, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)

@Composable
private fun GlyphIcon(icon: ImageVector) =
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))

// ---- Voltage calibration page -----------------------------------------------------------------------

@Composable
private fun VoltageCalibrationPage(cells: List<Double>, onSet: (cellIndex: Int, millivolts: Int) -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Text(
            stringResource(R.string.cal_voltage_hint),
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        cells.forEachIndexed { index, volts ->
            var text by remember(index) { mutableStateOf("") }
            val mv = text.trim().toIntOrNull()
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.cal_cell_label, index + 1), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Text("%d mV".format((volts * 1000).toInt()), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyLarge)
                OutlinedTextField(
                    value = text,
                    onValueChange = { v -> text = v.filter { it.isDigit() }.take(4) },
                    modifier = Modifier.width(96.dp).padding(horizontal = 8.dp),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Button(onClick = { onSet(index, mv!!) }, enabled = mv != null && mv in 1_000..5_000) { Text(stringResource(R.string.cal_set)) }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        }
    }
}

// ---- Dialogs ----------------------------------------------------------------------------------------------

@Composable
private fun ControlDialogs(
    dialog: ControlDialog?,
    battery: BatteryInfo?,
    onDismiss: () -> Unit,
    onSetMos: (Boolean, Boolean) -> Unit,
    onCalibrate: (CalibrationOp) -> Unit,
) {
    when (dialog) {
        null -> Unit
        is ControlDialog.MosOff -> {
            val label = stringResource(if (dialog.fet == Fet.Charge) R.string.control_charge else R.string.control_discharge)
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(label) },
                text = { Text(stringResource(R.string.control_warning)) },
                confirmButton = {
                    TextButton(onClick = {
                        battery?.let {
                            if (dialog.fet == Fet.Charge) onSetMos(false, it.dischargeFetOn) else onSetMos(it.chargeFetOn, false)
                        }
                        onDismiss()
                    }) { Text(stringResource(R.string.rt_off)) }
                },
                dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
            )
        }

        is ControlDialog.Unavailable -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.fn_unavailable_title)) },
            text = { Text(stringResource(R.string.fn_unavailable_text, stringResource(dialog.label))) },
            confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cal_ok)) } },
        )

        ControlDialog.CurrentCalibration -> if (battery != null) CurrentCalibrationDialog(battery, onDismiss, onCalibrate)

        is ControlDialog.CellCalibration -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.cal_cell_confirm_title, dialog.cellIndex + 1)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.cal_cell_confirm_text, dialog.cellIndex + 1, dialog.millivolts, dialog.currentMv))
                    Text(stringResource(R.string.cal_warning), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = { onCalibrate(CalibrationOp.CellVoltage(dialog.cellIndex, dialog.millivolts)) }) { Text(stringResource(R.string.cal_apply)) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}

/** With no current flowing this calibrates the zero; otherwise it asks for the measured current. */
@Composable
private fun CurrentCalibrationDialog(battery: BatteryInfo, onDismiss: () -> Unit, onCalibrate: (CalibrationOp) -> Unit) {
    var text by remember { mutableStateOf("") }
    val amps = text.replace(',', '.').toDoubleOrNull()
    val idle = !battery.isCharging && !battery.isDischarging
    val intro = when {
        idle -> stringResource(R.string.cal_current_idle_text)
        battery.isCharging -> stringResource(R.string.cal_current_charge_text, "%.2f A".format(battery.currentAmps))
        else -> stringResource(R.string.cal_current_discharge_text, "%.2f A".format(-battery.currentAmps))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.fn_current_cal)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(intro)
                if (!idle) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text(stringResource(R.string.cal_measured_current)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
                Text(stringResource(R.string.cal_warning), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(
                enabled = idle || (amps != null && amps > 0),
                onClick = {
                    onCalibrate(
                        when {
                            idle -> CalibrationOp.IdleCurrent
                            battery.isCharging -> CalibrationOp.ChargeCurrent(amps!!)
                            else -> CalibrationOp.DischargeCurrent(amps!!)
                        },
                    )
                },
            ) { Text(stringResource(R.string.cal_apply)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@Composable
private fun CalibrationDialogs(state: CalibrationState, onDismiss: () -> Unit) {
    when (state) {
        CalibrationState.Idle -> Unit
        is CalibrationState.Running -> AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.cal_running_title)) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                    Text(stringResource(R.string.cal_running_text))
                }
            },
            confirmButton = {},
        )

        is CalibrationState.Finished -> {
            val (title, text) = when (val result = state.result) {
                is CalibrationResult.Failed -> R.string.cal_failed_title to stringResource(calibrationFailureRes(result.reason))
                is CalibrationResult.Applied -> when {
                    result.actual == null -> R.string.cal_mismatch_title to stringResource(R.string.cal_nodata_text)
                    result.matches -> R.string.cal_done_title to stringResource(R.string.cal_done_text, formatValue(result.op, result.actual!!), formatValue(result.op, result.expected))
                    else -> R.string.cal_mismatch_title to stringResource(R.string.cal_mismatch_text, formatValue(result.op, result.actual!!), formatValue(result.op, result.expected))
                }
            }
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(title)) },
                text = { Text(text) },
                confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cal_ok)) } },
            )
        }
    }
}

private fun formatValue(op: CalibrationOp, value: Double): String =
    if (op is CalibrationOp.CellVoltage) "%.0f mV".format(value) else "%.2f A".format(value)
