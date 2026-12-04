package com.mibateria.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mibateria.app.R
import com.mibateria.app.ble.ConnectionState
import com.mibateria.app.ble.ScannedDevice
import com.mibateria.app.ui.components.AboutFooter
import com.mibateria.app.ui.components.AppHeader

/** Lists nearby BLE devices and lets the user connect, reconnect to the last one, or try the demo. */
@Composable
fun DeviceListScreen(
    devices: List<ScannedDevice>,
    scanning: Boolean,
    connection: ConnectionState,
    connectedAddress: String?,
    lastDeviceName: String?,
    permissionsGranted: Boolean,
    bluetoothEnabled: Boolean,
    onBack: (() -> Unit)?,
    onScan: () -> Unit,
    onStopScan: () -> Unit,
    onConnect: (ScannedDevice) -> Unit,
    onConnectLast: () -> Unit,
    onDisconnect: () -> Unit,
    onGrantPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onDemo: () -> Unit,
    onOpenCloud: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        AppHeader(
            title = stringResource(R.string.devices_title),
            start = {
                if (onBack != null) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.devices_back), tint = MaterialTheme.colorScheme.onPrimary)
                    }
                }
            },
            end = {
                if (permissionsGranted && bluetoothEnabled) {
                    TextButton(onClick = if (scanning) onStopScan else onScan) {
                        Text(stringResource(if (scanning) R.string.devices_stop else R.string.devices_scan), color = MaterialTheme.colorScheme.onPrimary)
                    }
                }
            },
        )

        when {
            !permissionsGranted -> Notice(stringResource(R.string.devices_permission), stringResource(R.string.devices_grant), onGrantPermissions)
            !bluetoothEnabled -> Notice(stringResource(R.string.devices_bt_off), stringResource(R.string.devices_enable_bt), onEnableBluetooth)
            else -> {
                if (scanning) {
                    Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
                }
                if (lastDeviceName != null && connectedAddress == null) {
                    OutlinedButton(onClick = onConnectLast, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(stringResource(R.string.devices_last, lastDeviceName))
                    }
                }
                LazyColumn(Modifier.weight(1f)) {
                    items(devices, key = { it.address }) { device ->
                        DeviceRow(device, connectedAddress == device.address, connection, onConnect, onDisconnect)
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    }
                    if (devices.isEmpty() && !scanning) {
                        item {
                            Text(stringResource(R.string.devices_empty), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
        if (!permissionsGranted || !bluetoothEnabled) Box(Modifier.weight(1f))
        OutlinedButton(onClick = onOpenCloud, Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text(stringResource(R.string.cloud_open))
        }
        TextButton(onClick = onDemo, Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            Text(stringResource(R.string.devices_demo))
        }
        AboutFooter(Modifier.navigationBarsPadding().padding(top = 4.dp, bottom = 12.dp), compact = true)
    }
}

@Composable
private fun DeviceRow(
    device: ScannedDevice,
    isCurrent: Boolean,
    connection: ConnectionState,
    onConnect: (ScannedDevice) -> Unit,
    onDisconnect: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable { if (!isCurrent) onConnect(device) }.padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(device.name, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
            Text("${device.address}   RSSI:${device.rssi}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        when {
            isCurrent && connection == ConnectionState.Connected -> OutlinedButton(onClick = onDisconnect) { Text(stringResource(R.string.devices_disconnect)) }
            isCurrent -> Text(stringResource(R.string.devices_connecting), color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> OutlinedButton(onClick = { onConnect(device) }) { Text(stringResource(R.string.devices_connect)) }
        }
    }
}

@Composable
private fun Notice(message: String, action: String, onAction: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(message, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = onAction) { Text(action) }
    }
}
