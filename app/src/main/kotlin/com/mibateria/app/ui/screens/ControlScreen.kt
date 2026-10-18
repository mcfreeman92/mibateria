package com.mibateria.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mibateria.app.R
import com.mibateria.app.ui.components.AppHeader
import com.mibateria.protocol.BatteryInfo

private enum class Fet { Charge, Discharge }

/** Charge / discharge MOSFET switches. Turning either off asks for confirmation first. */
@Composable
fun ControlScreen(
    battery: BatteryInfo?,
    onSetMos: (chargeEnabled: Boolean, dischargeEnabled: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pendingOff by remember { mutableStateOf<Fet?>(null) }

    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AppHeader(stringResource(R.string.control_title))
        if (battery == null) {
            Text(
                stringResource(R.string.control_not_connected),
                Modifier.padding(24.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FetCard(stringResource(R.string.control_charge), battery.chargeFetOn) { on ->
                if (on) onSetMos(true, battery.dischargeFetOn) else pendingOff = Fet.Charge
            }
            FetCard(stringResource(R.string.control_discharge), battery.dischargeFetOn) { on ->
                if (on) onSetMos(battery.chargeFetOn, true) else pendingOff = Fet.Discharge
            }
            Text(
                stringResource(R.string.control_warning),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    pendingOff?.let { fet ->
        val label = stringResource(if (fet == Fet.Charge) R.string.control_charge else R.string.control_discharge)
        AlertDialog(
            onDismissRequest = { pendingOff = null },
            title = { Text(label) },
            text = { Text(stringResource(R.string.control_warning)) },
            confirmButton = {
                TextButton(onClick = {
                    battery?.let {
                        if (fet == Fet.Charge) onSetMos(false, it.dischargeFetOn) else onSetMos(it.chargeFetOn, false)
                    }
                    pendingOff = null
                }) { Text(stringResource(R.string.rt_off)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingOff = null }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun FetCard(label: String, enabled: Boolean, onToggle: (Boolean) -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(if (enabled) R.string.rt_on else R.string.rt_off),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = enabled, onCheckedChange = onToggle)
        }
    }
}
