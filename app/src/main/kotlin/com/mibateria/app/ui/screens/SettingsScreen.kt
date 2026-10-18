package com.mibateria.app.ui.screens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mibateria.app.R
import com.mibateria.app.data.TemperatureUnit
import com.mibateria.app.ui.components.AppHeader

@Composable
fun SettingsScreen(
    unit: TemperatureUnit,
    refreshSeconds: Int,
    deviceName: String?,
    isDemo: Boolean,
    onUnit: (TemperatureUnit) -> Unit,
    onRefresh: (Int) -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        AppHeader(stringResource(R.string.settings_title))
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            if (isDemo) {
                Text(stringResource(R.string.settings_demo_active), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
            } else if (deviceName != null) {
                Text(stringResource(R.string.settings_connected_to, deviceName), style = MaterialTheme.typography.bodyLarge)
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.settings_temp_unit), style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TemperatureUnit.entries.forEach {
                        FilterChip(selected = unit == it, onClick = { onUnit(it) }, label = { Text(it.symbol) })
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.settings_refresh), style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 5, 10).forEach {
                        FilterChip(selected = refreshSeconds == it, onClick = { onRefresh(it) }, label = { Text(stringResource(R.string.settings_seconds, it)) })
                    }
                }
            }

            Button(onClick = onDisconnect, Modifier.fillMaxWidth()) { Text(stringResource(R.string.settings_disconnect)) }

            Text(
                stringResource(R.string.settings_version, versionName(LocalContext.current)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun versionName(context: Context): String =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: ""
