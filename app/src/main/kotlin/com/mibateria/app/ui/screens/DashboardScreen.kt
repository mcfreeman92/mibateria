package com.mibateria.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mibateria.app.R
import com.mibateria.app.ble.ScannedDevice
import com.mibateria.app.data.TemperatureUnit
import com.mibateria.app.ui.components.AppHeader
import com.mibateria.app.ui.components.SocGauge
import com.mibateria.app.ui.formatDuration
import com.mibateria.app.ui.formatEnergy
import com.mibateria.app.ui.theme.BatteryColors
import com.mibateria.protocol.BatteryInfo

/** Real-time dashboard: charge level, time estimate, power figures, temperatures and cells. */
@Composable
fun DashboardScreen(
    battery: BatteryInfo?,
    cells: List<Double>,
    device: ScannedDevice?,
    connected: Boolean,
    unit: TemperatureUnit,
    onOpenDevices: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary)) {
        AppHeader(
            title = device?.name ?: stringResource(R.string.app_name),
            start = {
                TextButton(onClick = onOpenDevices) {
                    Text(stringResource(R.string.rt_device_list), color = MaterialTheme.colorScheme.onPrimary)
                }
            },
        )
        Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            device?.let {
                Text(it.address, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
            }
            SocGauge(soc = battery?.soc, label = stringResource(R.string.rt_soc), modifier = Modifier.padding(horizontal = 24.dp))
            EstimateRow(battery, connected)
        }

        Surface(
            Modifier.fillMaxSize(),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            if (battery == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.rt_waiting), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
                    StatusRows(battery)
                    SectionDivider()
                    MetricGrid(battery, cells)
                    SectionDivider()
                    Temperatures(battery, unit)
                    if (cells.isNotEmpty()) {
                        SectionDivider()
                        CellVoltages(battery, cells)
                    }
                }
            }
        }
    }
}

@Composable
private fun EstimateRow(battery: BatteryInfo?, connected: Boolean) {
    val (label, value) = when {
        battery == null -> stringResource(R.string.rt_time_idle) to "--"
        battery.hoursToFull != null -> stringResource(R.string.rt_time_charge) to formatDuration(battery.hoursToFull!!)
        battery.hoursToEmpty != null -> stringResource(R.string.rt_time_discharge) to formatDuration(battery.hoursToEmpty!!)
        else -> stringResource(R.string.rt_time_idle) to "--"
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            val state = when {
                !connected -> stringResource(R.string.devices_reconnecting)
                battery?.isCharging == true -> stringResource(R.string.rt_charging)
                battery?.isDischarging == true -> stringResource(R.string.rt_discharging)
                else -> ""
            }
            Text(state, color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.titleMedium)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(label, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium)
            Text(value, color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun StatusRows(battery: BatteryInfo) {
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StatusDot(stringResource(R.string.rt_chg_mos), battery.chargeFetOn)
            StatusDot(stringResource(R.string.rt_dis_mos), battery.dischargeFetOn)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StatusDot(stringResource(R.string.rt_balance), battery.isBalancing)
            StatusDot(stringResource(R.string.rt_protection), battery.protections.isNotEmpty(), activeColor = BatteryColors.Warning)
        }
    }
    if (battery.protections.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        Text(
            battery.protections.map { stringResource(protectionLabel(it)) }.joinToString(", "),
            color = BatteryColors.Warning,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun StatusDot(label: String, on: Boolean, activeColor: Color = MaterialTheme.colorScheme.primary) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Box(Modifier.size(14.dp).background(if (on) activeColor else MaterialTheme.colorScheme.outline, CircleShape))
        Text(
            stringResource(if (on) R.string.rt_on else R.string.rt_off),
            Modifier.padding(start = 6.dp).padding(end = 12.dp),
            color = if (on) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun MetricGrid(battery: BatteryInfo, cells: List<Double>) {
    val currentColor = when {
        battery.isCharging -> BatteryColors.Charging
        battery.isDischarging -> BatteryColors.Discharging
        else -> MaterialTheme.colorScheme.primary
    }
    val high = cells.maxOrNull()
    val low = cells.minOrNull()
    val items = buildList {
        add(Metric("%.2f V".format(battery.totalVoltage), stringResource(R.string.rt_voltage)))
        add(Metric("%.2f A".format(battery.currentAmps), stringResource(R.string.rt_current), currentColor))
        add(Metric("%.1f W".format(battery.powerWatts), stringResource(R.string.rt_power), currentColor))
        add(Metric(formatEnergy(battery.remainingWh), stringResource(R.string.rt_energy)))
        add(Metric("%.1f Ah".format(battery.residualAh), stringResource(R.string.rt_capacity)))
        add(Metric("${battery.cycles}", stringResource(R.string.rt_cycles)))
        if (high != null && low != null) {
            add(Metric("%.3f V".format(high), stringResource(R.string.rt_vol_high)))
            add(Metric("%.3f V".format(low), stringResource(R.string.rt_vol_low)))
            add(Metric("%.3f V".format(high - low), stringResource(R.string.rt_vol_diff)))
            add(Metric("%.3f V".format(cells.average()), stringResource(R.string.rt_vol_avg)))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        items.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { MetricCell(it, Modifier.weight(1f)) }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private data class Metric(val value: String, val label: String, val color: Color? = null)

@Composable
private fun MetricCell(metric: Metric, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(metric.value, color = metric.color ?: MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium)
        Text(metric.label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Temperatures(battery: BatteryInfo, unit: TemperatureUnit) {
    Text(stringResource(R.string.rt_temperatures), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(8.dp))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        battery.temperaturesC.chunked(2).forEachIndexed { rowIndex, row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEachIndexed { i, t ->
                    Row(Modifier.weight(1f)) {
                        Text("T${rowIndex * 2 + i + 1}", Modifier.padding(end = 10.dp), style = MaterialTheme.typography.bodyLarge)
                        Text(unit.format(t), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}

/** Per-cell bars. Highest cell is green, lowest grey, cells being balanced get an orange outline. */
@Composable
private fun CellVoltages(battery: BatteryInfo, cells: List<Double>) {
    Text(stringResource(R.string.rt_cells), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    Spacer(Modifier.height(10.dp))
    val high = cells.max()
    val low = cells.min()
    val spread = high - low > 0.001
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        cells.withIndex().toList().chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (index, v) ->
                    val fill = when {
                        spread && v == high -> BatteryColors.CellHigh
                        spread && v == low -> BatteryColors.CellLow
                        else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                    }
                    CellBar(index + 1, v, fill, battery.isCellBalancing(index), Modifier.weight(1f))
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun CellBar(number: Int, volts: Double, fill: Color, balancing: Boolean, modifier: Modifier = Modifier) {
    val fraction = ((volts - CELL_EMPTY_V) / (CELL_FULL_V - CELL_EMPTY_V)).toFloat().coerceIn(0.05f, 1f)
    val outline = if (balancing) BatteryColors.Discharging else MaterialTheme.colorScheme.outline
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text("$number", Modifier.padding(end = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(
            Modifier
                .weight(1f)
                .height(34.dp)
                .border(BorderStroke(if (balancing) 2.dp else 1.dp, outline), RoundedCornerShape(8.dp)),
        ) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(fill, RoundedCornerShape(7.dp)))
            Text("%.3f".format(volts), Modifier.align(Alignment.CenterStart).padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium, color = Color(0xFF14202A))
        }
    }
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.surfaceVariant)
}

// Bar scale for a LiFePO4 cell (this is the chemistry of the 8S 100 Ah pack the app was designed for).
private const val CELL_EMPTY_V = 2.5
private const val CELL_FULL_V = 3.65
