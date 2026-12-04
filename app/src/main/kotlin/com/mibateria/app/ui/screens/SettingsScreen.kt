package com.mibateria.app.ui.screens

import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.mibateria.app.R
import com.mibateria.app.ble.ScannedDevice
import com.mibateria.app.data.TemperatureUnit
import com.mibateria.app.data.ThemeMode
import com.mibateria.app.ui.components.AboutFooter
import com.mibateria.app.ui.components.AppHeader
import com.mibateria.app.ui.components.InfoRow
import com.mibateria.app.ui.components.SectionHeader
import com.mibateria.protocol.BatteryInfo

/** Everything the Settings screen reads and changes, so the composable signature stays readable. */
data class SettingsState(
    val themeMode: ThemeMode,
    val unit: TemperatureUnit,
    val refreshSeconds: Int,
    val backgroundMonitoring: Boolean,
    val showPower: Boolean,
    val isDemo: Boolean,
    val device: ScannedDevice?,
    val battery: BatteryInfo?,
    val hardwareVersion: String?,
)

data class SettingsActions(
    val onThemeMode: (ThemeMode) -> Unit,
    val onUnit: (TemperatureUnit) -> Unit,
    val onRefresh: (Int) -> Unit,
    val onBackgroundMonitoring: (Boolean) -> Unit,
    val onShowPower: (Boolean) -> Unit,
    val onDisconnect: () -> Unit,
    val onOpenCloud: () -> Unit,
)

private val tabLabels = listOf(R.string.settings_tab_device, R.string.settings_tab_notifications, R.string.settings_tab_general)

/** Settings split into three tabs: device info (shown first), notifications, and general look & behavior. */
@Composable
fun SettingsScreen(state: SettingsState, actions: SettingsActions, modifier: Modifier = Modifier) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        AppHeader(stringResource(R.string.settings_title))
        TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.surface) {
            tabLabels.forEachIndexed { i, label ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(label), maxLines = 1) })
            }
        }
        when (tab) {
            0 -> DeviceTab(state, actions)
            1 -> NotificationsTab(state, actions)
            else -> GeneralTab(state, actions)
        }
    }
}

@Composable
private fun GeneralTab(state: SettingsState, actions: SettingsActions) {
    // The credits sit at the very bottom of the view. On a short screen the column is taller than the
    // viewport, so they simply follow the settings at the end of the scroll instead of overlapping them.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(Modifier.heightIn(min = maxHeight).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                OutlinedButton(onClick = actions.onOpenCloud, Modifier.fillMaxWidth()) { Text(stringResource(R.string.cloud_open)) }
                ChipGroup(stringResource(R.string.settings_theme)) {
                    ThemeMode.entries.forEach {
                        val label = when (it) {
                            ThemeMode.System -> R.string.theme_system
                            ThemeMode.Light -> R.string.theme_light
                            ThemeMode.Dark -> R.string.theme_dark
                        }
                        FilterChip(selected = state.themeMode == it, onClick = { actions.onThemeMode(it) }, label = { Text(stringResource(label)) })
                    }
                }
                ChipGroup(stringResource(R.string.settings_temp_unit)) {
                    TemperatureUnit.entries.forEach {
                        FilterChip(selected = state.unit == it, onClick = { actions.onUnit(it) }, label = { Text(it.symbol) })
                    }
                }
                ChipGroup(stringResource(R.string.settings_refresh)) {
                    listOf(1, 2, 5, 10).forEach {
                        FilterChip(
                            selected = state.refreshSeconds == it,
                            onClick = { actions.onRefresh(it) },
                            label = { Text(stringResource(R.string.settings_seconds, it)) },
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f).heightIn(min = 24.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            AboutFooter(Modifier.padding(top = 20.dp, bottom = 20.dp))
        }
    }
}

@Composable
private fun ChipGroup(title: String, chips: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
    }
}

@Composable
private fun NotificationsTab(state: SettingsState, actions: SettingsActions) {
    val context = LocalContext.current
    // Re-check when coming back from the system settings screen.
    var ignoringOptimizations by remember { mutableStateOf(isIgnoringBatteryOptimizations(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { ignoringOptimizations = isIgnoringBatteryOptimizations(context) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        SwitchRow(
            title = stringResource(R.string.settings_bg_title),
            description = stringResource(R.string.settings_bg_desc),
            checked = state.backgroundMonitoring,
            onChange = actions.onBackgroundMonitoring,
        )
        if (state.isDemo) {
            Text(stringResource(R.string.settings_bg_demo_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (state.backgroundMonitoring) {
            SwitchRow(
                title = stringResource(R.string.settings_show_power),
                description = null,
                checked = state.showPower,
                onChange = actions.onShowPower,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.settings_battery_opt_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.settings_battery_opt_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (ignoringOptimizations) {
                Text(stringResource(R.string.settings_battery_opt_ignored), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            } else {
                OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }) {
                    Text(stringResource(R.string.settings_open_settings))
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, description: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun DeviceTab(state: SettingsState, actions: SettingsActions) {
    val none = stringResource(R.string.unknown)
    val battery = state.battery
    Column(Modifier.verticalScroll(rememberScrollState())) {
        if (state.isDemo) {
            Text(stringResource(R.string.settings_demo_active), Modifier.padding(20.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
        }
        SectionHeader(stringResource(R.string.params_basic))
        InfoRow(stringResource(R.string.params_bluetooth_name), state.device?.name ?: none)
        InfoRow(stringResource(R.string.params_address), state.device?.address ?: none)
        InfoRow(stringResource(R.string.params_model), state.hardwareVersion ?: none)
        InfoRow(stringResource(R.string.params_software), battery?.let { "%d.%d".format(it.softwareVersion shr 4, it.softwareVersion and 0x0F) } ?: none)
        InfoRow(stringResource(R.string.params_production_date), battery?.productionDate?.toString() ?: none)

        SectionHeader(stringResource(R.string.params_capacity))
        InfoRow(stringResource(R.string.params_nominal), battery?.let { "%.1f Ah".format(it.nominalAh) } ?: none)
        InfoRow(stringResource(R.string.params_residual), battery?.let { "%.1f Ah".format(it.residualAh) } ?: none)
        InfoRow(stringResource(R.string.rt_cycles), battery?.cycles?.toString() ?: none)
        InfoRow(stringResource(R.string.params_cells), battery?.cellCount?.toString() ?: none)
        InfoRow(stringResource(R.string.params_sensors), battery?.temperaturesC?.size?.toString() ?: none)

        Text(stringResource(R.string.params_read_only), Modifier.padding(horizontal = 20.dp, vertical = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = actions.onDisconnect, Modifier.fillMaxWidth().padding(horizontal = 20.dp)) { Text(stringResource(R.string.settings_disconnect)) }
    }
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean =
    (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isIgnoringBatteryOptimizations(context.packageName) == true
