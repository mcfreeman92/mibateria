package com.mibateria.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mibateria.app.R
import com.mibateria.app.alerts.AlertConfig
import com.mibateria.app.alerts.AlertGroup
import com.mibateria.app.alerts.AlertKind
import com.mibateria.app.alerts.AlertMeter
import com.mibateria.app.alerts.AlertRule
import com.mibateria.app.alerts.AlertUnit
import com.mibateria.app.data.TemperatureUnit
import com.mibateria.app.ui.components.AlertValueField
import com.mibateria.app.ui.components.AppHeader
import com.mibateria.app.ui.components.MeterState
import com.mibateria.app.ui.components.SectionHeader
import com.mibateria.protocol.BatteryInfo

/** Alert limits: voltage, current, power, temperature and charge level. */
@Composable
fun ParametersScreen(
    config: AlertConfig,
    battery: BatteryInfo?,
    connected: Boolean,
    unit: TemperatureUnit,
    backgroundMonitoring: Boolean,
    onMasterChange: (Boolean) -> Unit,
    onRuleChange: (AlertKind, AlertRule) -> Unit,
    onEnableBackground: () -> Unit,
    onTest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        AppHeader(stringResource(R.string.params_title), titlePadding = 16.dp)
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.alerts_master), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.alerts_master_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = config.masterEnabled, onCheckedChange = onMasterChange)
            }
            if (config.masterEnabled && !backgroundMonitoring) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.alerts_bg_hint),
                        Modifier.weight(1f).padding(end = 12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = onEnableBackground) { Text(stringResource(R.string.alerts_bg_enable)) }
                }
            }

            AlertGroup.entries.forEach { group ->
                SectionHeader(stringResource(alertGroupRes(group)))
                AlertKind.entries.filter { it.group == group }.forEach { kind ->
                    AlertRow(
                        kind = kind,
                        rule = config.rule(kind),
                        unit = unit,
                        battery = battery,
                        live = connected,
                        masterEnabled = config.masterEnabled,
                        conflict = hasConflict(kind, config),
                        enabledAll = config.masterEnabled,
                        onChange = { onRuleChange(kind, it) },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                }
            }

            Button(onClick = onTest, Modifier.fillMaxWidth().padding(20.dp)) { Text(stringResource(R.string.alerts_test)) }
        }
    }
}

/** A "minimum" limit set at or above its "maximum" counterpart can never be satisfied. */
private fun hasConflict(kind: AlertKind, config: AlertConfig): Boolean {
    val pair = when (kind) {
        AlertKind.VOLTAGE_LOW, AlertKind.VOLTAGE_HIGH -> AlertKind.VOLTAGE_LOW to AlertKind.VOLTAGE_HIGH
        AlertKind.TEMP_LOW, AlertKind.TEMP_HIGH -> AlertKind.TEMP_LOW to AlertKind.TEMP_HIGH
        else -> return false
    }
    val low = config.rule(pair.first)
    val high = config.rule(pair.second)
    return low.enabled && high.enabled && low.value >= high.value
}

@Composable
private fun AlertRow(
    kind: AlertKind,
    rule: AlertRule,
    unit: TemperatureUnit,
    battery: BatteryInfo?,
    live: Boolean,
    masterEnabled: Boolean,
    conflict: Boolean,
    enabledAll: Boolean,
    onChange: (AlertRule) -> Unit,
) {
    // The field edits the value in the display unit (°F or °C); the store always keeps °C.
    val toDisplay = { v: Double -> if (kind.unit == AlertUnit.Celsius) unit.convert(v) else v }
    val fromDisplay = { v: Double -> if (kind.unit == AlertUnit.Celsius) unit.fromDisplay(v) else v }
    var text by remember(kind, unit) { mutableStateOf(formatField(toDisplay(rule.value))) }
    val parsed = text.replace(',', '.').toDoubleOrNull()
    val outOfRange = parsed == null || fromDisplay(parsed) !in kind.validRange

    val reading = battery?.let { AlertMeter.reading(kind, it) }
    val scale = AlertMeter.scale(kind, rule.value, battery?.cellCount ?: AlertMeter.DEFAULT_CELL_COUNT)
    val meter = MeterState(
        kind = kind,
        fill = if (live && reading != null) scale.fraction(reading) else null,
        limitFraction = scale.fraction(rule.value),
        alarming = live && masterEnabled && battery != null && AlertMeter.isAlarming(kind, battery, rule),
        active = rule.enabled && enabledAll,
    )

    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
        Switch(checked = rule.enabled, onCheckedChange = { onChange(rule.copy(enabled = it)) }, Modifier.padding(top = 8.dp, end = 8.dp), enabled = enabledAll)
        Column(Modifier.weight(1f).padding(top = 6.dp, end = 8.dp)) {
            Text(stringResource(alertLabelRes(kind)), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            reading?.let {
                Text(
                    stringResource(R.string.alert_current_value, kind.unit.format(it, unit)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (kind == AlertKind.SOC_LOW) {
                Text(stringResource(R.string.alert_charge_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        AlertValueField(
            text = text,
            onTextChange = {
                text = it
                val v = it.replace(',', '.').toDoubleOrNull()
                if (v != null && fromDisplay(v) in kind.validRange) onChange(rule.copy(value = fromDisplay(v)))
            },
            suffix = kind.unit.symbol(unit),
            enabled = enabledAll && rule.enabled,
            isError = rule.enabled && (outOfRange || conflict),
            meter = meter,
            modifier = Modifier.width(FIELD_WIDTH),
            supportingText = when {
                !rule.enabled -> null
                outOfRange -> stringResource(R.string.alert_invalid_value)
                conflict -> stringResource(R.string.alert_min_above_max)
                else -> null
            },
        )
    }
}

private val FIELD_WIDTH = 144.dp

private fun formatField(v: Double): String = if (v % 1.0 == 0.0) "%.0f".format(v) else "%.1f".format(v)
