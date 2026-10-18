package com.mibateria.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.mibateria.app.ui.components.AppHeader
import com.mibateria.app.ui.components.ChartSeries
import com.mibateria.app.ui.components.LineChart
import com.mibateria.app.ui.theme.BatteryColors

private const val MINUTE = 60_000L

/** Curves recorded since the app started: cell voltage, charge level, temperature and power. */
@Composable
fun HistoryScreen(
    samples: List<HistorySample>,
    unit: TemperatureUnit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var windowMillis by remember { mutableLongStateOf(60 * MINUTE) }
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
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    R.string.history_15m to 15 * MINUTE,
                    R.string.history_1h to 60 * MINUTE,
                    R.string.history_6h to 6 * 60 * MINUTE,
                    R.string.history_24h to 24 * 60 * MINUTE,
                ).forEach { (label, ms) ->
                    FilterChip(selected = windowMillis == ms, onClick = { windowMillis = ms }, label = { Text(stringResource(label)) })
                }
            }

            LineChart(
                title = stringResource(R.string.history_voltage),
                leftSeries = listOf(
                    ChartSeries(stringResource(R.string.history_avg), BatteryColors.Charging, samples.map { it.timeMillis to it.cellAvg }),
                    ChartSeries(stringResource(R.string.history_high), BatteryColors.Warning, samples.map { it.timeMillis to it.cellHigh }),
                    ChartSeries(stringResource(R.string.history_low), blue, samples.map { it.timeMillis to it.cellLow }),
                ),
                rightTitle = currentTitle, rightSeries = listOf(current),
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
                rightTitle = currentTitle, rightSeries = listOf(current),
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
