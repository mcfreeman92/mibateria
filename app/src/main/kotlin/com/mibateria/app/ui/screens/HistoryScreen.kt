package com.mibateria.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mibateria.app.R
import com.mibateria.app.data.HistorySample
import com.mibateria.app.data.TemperatureUnit
import com.mibateria.app.remote.mergeHistory
import com.mibateria.app.ui.components.AppHeader
import com.mibateria.app.ui.components.ChartSeries
import com.mibateria.app.ui.components.LineChart
import com.mibateria.app.ui.theme.BatteryColors
import kotlinx.coroutines.delay

private const val MINUTE = 60_000L
private const val DAY = 24 * 60 * MINUTE
private const val CLOUD_REFRESH = 5 * MINUTE

/**
 * Curves of cell voltage, charge level, temperature and power: what this phone recorded since the
 * app started plus, for signed-in users, up to 30 days stored in the account ([cloudBatteryId]).
 */
@Composable
fun HistoryScreen(
    recorded: List<HistorySample>,
    unit: TemperatureUnit,
    onClear: () -> Unit,
    cloudBatteryId: String?,
    loadCloud: suspend (batteryId: String, windowMillis: Long) -> List<HistorySample>?,
    modifier: Modifier = Modifier,
) {
    var windowMillis by remember { mutableLongStateOf(60 * MINUTE) }
    var stored by remember { mutableStateOf(emptyList<HistorySample>()) }
    var loadFailed by remember { mutableStateOf(false) }
    LaunchedEffect(cloudBatteryId, windowMillis) {
        stored = emptyList()
        loadFailed = false
        val id = cloudBatteryId ?: return@LaunchedEffect
        while (true) {
            val result = loadCloud(id, windowMillis)
            loadFailed = result == null
            if (result != null) stored = result
            delay(if (result == null) MINUTE else CLOUD_REFRESH)
        }
    }
    val samples = remember(recorded, stored, windowMillis) { mergeHistory(stored, recorded, windowMillis) }
    val end = samples.lastOrNull()?.timeMillis ?: System.currentTimeMillis()
    val empty = stringResource(R.string.history_no_data)

    val current = ChartSeries(stringResource(R.string.history_current), Color(0xFFF2B01E), samples.map { it.timeMillis to it.currentAmps })
    val blue = MaterialTheme.colorScheme.primary
    val currentTitle = stringResource(R.string.history_current)

    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        AppHeader(
            stringResource(R.string.history_title),
            end = {
                TextButton(onClick = onClear) { Text(stringResource(R.string.history_clear), color = MaterialTheme.colorScheme.onPrimary) }
            },
        )
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val local = listOf(
                    R.string.history_15m to 15 * MINUTE,
                    R.string.history_1h to 60 * MINUTE,
                    R.string.history_6h to 6 * 60 * MINUTE,
                    R.string.history_24h to DAY,
                )
                // Longer ranges only exist in the account.
                val long = if (cloudBatteryId == null) emptyList() else listOf(R.string.history_7d to 7 * DAY, R.string.history_30d to 30 * DAY)
                (local + long).forEach { (label, ms) ->
                    FilterChip(selected = windowMillis == ms, onClick = { windowMillis = ms }, label = { Text(stringResource(label)) })
                }
            }
            Text(
                stringResource(
                    when {
                        cloudBatteryId == null -> R.string.history_local_only
                        loadFailed -> R.string.history_cloud_failed
                        else -> R.string.history_cloud
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            LineChart(
                title = stringResource(R.string.history_voltage),
                leftSeries = listOf(
                    ChartSeries(stringResource(R.string.history_avg), BatteryColors.Charging, samples.map { it.timeMillis to it.cellAvg }),
                    ChartSeries(stringResource(R.string.history_high), BatteryColors.Warning, samples.map { it.timeMillis to it.cellHigh }),
                    ChartSeries(stringResource(R.string.history_low), blue, samples.map { it.timeMillis to it.cellLow }),
                ),
                rightTitle = null, rightSeries = emptyList(),
                endMillis = end, windowMillis = windowMillis, emptyText = empty,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            LineChart(
                title = stringResource(R.string.history_soc),
                leftSeries = listOf(ChartSeries("SOC", BatteryColors.Charging, samples.map { it.timeMillis to it.soc.toDouble() })),
                rightTitle = currentTitle, rightSeries = listOf(current),
                endMillis = end, windowMillis = windowMillis, emptyText = empty,
                fixedLeftRange = 0.0..100.0,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            LineChart(
                title = stringResource(R.string.history_temp, unit.symbol),
                leftSeries = listOf(ChartSeries(stringResource(R.string.history_temp_max), blue, samples.map { it.timeMillis to unit.convert(it.maxTempC) })),
                rightTitle = null, rightSeries = emptyList(),
                endMillis = end, windowMillis = windowMillis, emptyText = empty,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            LineChart(
                title = stringResource(R.string.history_power),
                leftSeries = listOf(ChartSeries("W", BatteryColors.Discharging, samples.map { it.timeMillis to it.powerWatts })),
                rightTitle = null, rightSeries = emptyList(),
                endMillis = end, windowMillis = windowMillis, emptyText = empty,
            )
        }
    }
}
