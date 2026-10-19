package com.mibateria.app.ui.screens

import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mibateria.app.R
import com.mibateria.app.ble.ScannedDevice
import com.mibateria.app.data.TemperatureUnit
import com.mibateria.app.ui.components.AppHeader
import com.mibateria.app.ui.components.GaugeFlow
import com.mibateria.app.ui.components.SocGauge
import com.mibateria.app.ui.formatDuration
import com.mibateria.app.ui.formatEnergy
import com.mibateria.app.ui.theme.BatteryColors
import com.mibateria.protocol.BatteryInfo

/**
 * Real-time dashboard. In portrait the charge gauge sits on top and the details scroll underneath;
 * in landscape the gauge takes the left half and all the details (MOS status down to the cell
 * voltages) scroll in the right half.
 */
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
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    if (landscape) {
        LandscapeLayout(battery, cells, device, connected, unit, onOpenDevices, modifier)
    } else {
        PortraitLayout(battery, cells, device, connected, unit, onOpenDevices, modifier)
    }
}

@Composable
private fun PortraitLayout(
    battery: BatteryInfo?,
    cells: List<Double>,
    device: ScannedDevice?,
    connected: Boolean,
    unit: TemperatureUnit,
    onOpenDevices: () -> Unit,
    modifier: Modifier,
) {
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary)) {
        AppHeader(
            title = device?.name ?: stringResource(R.string.app_name),
            titleStyle = MaterialTheme.typography.titleMedium,
            start = { DevicesButton(onOpenDevices) },
        )
        device?.let {
            Text(
                it.address,
                Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Gauge(battery, connected, Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        Surface(
            Modifier.fillMaxSize(),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Details(battery, cells, unit, Modifier.padding(horizontal = 20.dp))
        }
    }
}

@Composable
private fun LandscapeLayout(
    battery: BatteryInfo?,
    cells: List<Double>,
    device: ScannedDevice?,
    connected: Boolean,
    unit: TemperatureUnit,
    onOpenDevices: () -> Unit,
    modifier: Modifier,
) {
    Row(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.primary)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End)),
    ) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                DevicesButton(onOpenDevices)
                Column(Modifier.weight(1f).padding(end = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        device?.name ?: stringResource(R.string.app_name),
                        color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    device?.let {
                        Text(it.address, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Gauge(battery, connected, Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 8.dp))
        }
        Surface(
            Modifier.weight(1.1f).fillMaxHeight(),
            shape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Details(battery, cells, unit, Modifier.padding(horizontal = 20.dp))
        }
    }
}

@Composable
private fun DevicesButton(onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(stringResource(R.string.rt_device_list), color = MaterialTheme.colorScheme.onPrimary)
    }
}

/** Charge gauge with the state and the time estimate centred under the percentage. */
@Composable
private fun Gauge(battery: BatteryInfo?, connected: Boolean, modifier: Modifier) {
    val flow = when {
        !connected || battery == null -> GaugeFlow.None
        battery.isCharging -> GaugeFlow.Charging
        battery.isDischarging -> GaugeFlow.Discharging
        else -> GaugeFlow.None
    }
    val stateText = when {
        !connected -> stringResource(R.string.devices_reconnecting)
        flow == GaugeFlow.Charging -> stringResource(R.string.rt_charging)
        flow == GaugeFlow.Discharging -> stringResource(R.string.rt_discharging)
        else -> stringResource(R.string.rt_time_idle)
    }
    val hoursToFull = battery?.hoursToFull
    val hoursToEmpty = battery?.hoursToEmpty
    val (timeLabel, timeValue) = when {
        hoursToFull != null -> stringResource(R.string.rt_time_charge) to formatDuration(hoursToFull)
        hoursToEmpty != null -> stringResource(R.string.rt_time_discharge) to formatDuration(hoursToEmpty)
        else -> stringResource(R.string.rt_time_estimated) to "--"
    }
    SocGauge(
        soc = battery?.soc,
        stateText = stateText,
        timeLabel = timeLabel,
        timeValue = timeValue,
        flow = flow,
        modifier = modifier,
    )
}

/** Everything under the gauge: MOS / balance / protection, metrics, temperatures and cells. */
@Composable
private fun Details(battery: BatteryInfo?, cells: List<Double>, unit: TemperatureUnit, modifier: Modifier = Modifier) {
    if (battery == null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.rt_waiting), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    Column(modifier.verticalScroll(rememberScrollState()).padding(vertical = 18.dp)) {
        StatusRows(battery)
        SectionDivider()
        MetricGrid(battery, cells)
        SectionDivider()
        Temperatures(battery, unit)
        if (cells.isNotEmpty()) {
            SectionDivider()
            CellVoltages(battery, cells)
        }
        Spacer(Modifier.navigationBarsPadding())
    }
}

// ---- Status indicators --------------------------------------------------------------------------

@Composable
private fun StatusRows(battery: BatteryInfo) {
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StatusIndicator(stringResource(R.string.rt_chg_mos), battery.chargeFetOn)
            StatusIndicator(stringResource(R.string.rt_dis_mos), battery.dischargeFetOn)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StatusIndicator(stringResource(R.string.rt_balance), battery.isBalancing)
            StatusIndicator(stringResource(R.string.rt_protection), battery.protections.isNotEmpty(), activeColor = BatteryColors.Warning)
        }
    }
    if (battery.protections.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        Text(
            battery.protections.map { stringResource(protectionLabel(it)) }.joinToString(", "),
            Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            color = BatteryColors.Warning,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** "Label ● ON": the dot and the ON/OFF text follow the label directly. */
@Composable
private fun StatusIndicator(label: String, on: Boolean, activeColor: Color = MaterialTheme.colorScheme.primary) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(12.dp).background(if (on) activeColor else MaterialTheme.colorScheme.outline, CircleShape))
        Spacer(Modifier.width(5.dp))
        Text(
            stringResource(if (on) R.string.rt_on else R.string.rt_off),
            color = if (on) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
        )
    }
}

// ---- Metric tiles ---------------------------------------------------------------------------------

private data class Tile(val value: String, val label: String, val color: Color? = null)

@Composable
private fun MetricGrid(battery: BatteryInfo, cells: List<Double>) {
    val currentColor = when {
        battery.isCharging -> BatteryColors.Charging
        battery.isDischarging -> BatteryColors.Discharging
        else -> MaterialTheme.colorScheme.primary
    }
    val high = cells.maxOrNull()
    val low = cells.minOrNull()
    val tiles = buildList {
        add(Tile("%.2f V".format(battery.totalVoltage), stringResource(R.string.rt_voltage)))
        add(Tile("%.2f A".format(battery.currentAmps), stringResource(R.string.rt_current), currentColor))
        add(Tile("%.1f W".format(battery.powerWatts), stringResource(R.string.rt_power), currentColor))
        add(Tile(formatEnergy(battery.remainingWh), stringResource(R.string.rt_energy)))
        add(Tile("%.1f Ah".format(battery.residualAh), stringResource(R.string.rt_capacity)))
        add(Tile("${battery.cycles}", stringResource(R.string.rt_cycles)))
        if (high != null && low != null) {
            add(Tile("%.3f V".format(high), stringResource(R.string.rt_vol_high)))
            add(Tile("%.3f V".format(low), stringResource(R.string.rt_vol_low)))
            add(Tile("%.3f V".format(high - low), stringResource(R.string.rt_vol_diff)))
            add(Tile("%.3f V".format(cells.average()), stringResource(R.string.rt_vol_avg)))
        }
    }
    TileGrid(tiles, columns = 3)
}

@Composable
private fun Temperatures(battery: BatteryInfo, unit: TemperatureUnit) {
    Text(
        stringResource(R.string.rt_temperatures),
        Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(10.dp))
    val tiles = battery.temperaturesC.mapIndexed { i, t -> Tile(unit.format(t), "T${i + 1}") }
    TileGrid(tiles, columns = if (tiles.size == 4) 4 else 3)
}

/** Equal-width tiles; an incomplete last row is centred rather than left-aligned. */
@Composable
private fun TileGrid(tiles: List<Tile>, columns: Int) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val padding = (columns - row.size) / 2f
                if (padding > 0f) Spacer(Modifier.weight(padding))
                row.forEach { MetricTile(it, Modifier.weight(1f)) }
                if (padding > 0f) Spacer(Modifier.weight(padding))
            }
        }
    }
}

@Composable
private fun MetricTile(tile: Tile, modifier: Modifier = Modifier) {
    Column(
        modifier
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)), RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(horizontal = 6.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            tile.value,
            color = tile.color ?: MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            tile.label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}

// ---- Cell voltages ----------------------------------------------------------------------------------

/** Per-cell bars. Highest cell is green, lowest grey, cells being balanced get an orange outline. */
@Composable
private fun CellVoltages(battery: BatteryInfo, cells: List<Double>) {
    Text(
        stringResource(R.string.rt_cells),
        Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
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
    val target = ((volts - CELL_EMPTY_V) / (CELL_FULL_V - CELL_EMPTY_V)).toFloat().coerceIn(0.05f, 1f)
    val fraction by animateFloatAsState(target, tween(600), label = "cell")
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
