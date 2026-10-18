package com.mibateria.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mibateria.app.R
import com.mibateria.app.ble.ScannedDevice
import com.mibateria.app.ui.components.AppHeader
import com.mibateria.protocol.BatteryInfo

/** Read-only device and pack information (basic information + original capacity settings). */
@Composable
fun ParametersScreen(
    battery: BatteryInfo?,
    hardwareVersion: String?,
    device: ScannedDevice?,
    modifier: Modifier = Modifier,
) {
    val none = stringResource(R.string.unknown)
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        AppHeader(stringResource(R.string.params_title))
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Section(stringResource(R.string.params_basic))
            Row2(stringResource(R.string.params_bluetooth_name), device?.name ?: none)
            Row2(stringResource(R.string.params_address), device?.address ?: none)
            Row2(stringResource(R.string.params_model), hardwareVersion ?: none)
            Row2(stringResource(R.string.params_software), battery?.let { "%d.%d".format(it.softwareVersion shr 4, it.softwareVersion and 0x0F) } ?: none)
            Row2(stringResource(R.string.params_production_date), battery?.productionDate?.toString() ?: none)

            Section(stringResource(R.string.params_capacity))
            Row2(stringResource(R.string.params_nominal), battery?.let { "%.1f Ah".format(it.nominalAh) } ?: none)
            Row2(stringResource(R.string.params_residual), battery?.let { "%.1f Ah".format(it.residualAh) } ?: none)
            Row2(stringResource(R.string.rt_cycles), battery?.cycles?.toString() ?: none)
            Row2(stringResource(R.string.params_cells), battery?.cellCount?.toString() ?: none)
            Row2(stringResource(R.string.params_sensors), battery?.temperaturesC?.size?.toString() ?: none)

            Text(
                stringResource(R.string.params_read_only),
                Modifier.padding(20.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title,
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(horizontal = 20.dp, vertical = 10.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Row2(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(value, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.End)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
}
