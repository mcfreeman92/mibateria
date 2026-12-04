package com.mibateria.app.ui.screens

import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.mibateria.app.R
import com.mibateria.app.remote.Invite
import com.mibateria.app.remote.InviteCode
import com.mibateria.app.remote.RepeaterStatus
import com.mibateria.app.remote.SharedBattery
import com.mibateria.app.ui.CloudViewModel
import com.mibateria.app.ui.SharedByMe
import com.mibateria.app.ui.components.AppHeader
import com.mibateria.app.ui.components.QrImage
import java.time.OffsetDateTime

private const val MIN_PASSWORD = 8

/** Account, repeater mode, QR sharing and the batteries shared with this user. */
@Composable
fun CloudScreen(
    vm: CloudViewModel,
    onBack: () -> Unit,
    onWatching: () -> Unit,
    onRepeaterEnabled: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val account by vm.account.collectAsStateWithLifecycle()
    val recovering by vm.recovering.collectAsStateWithLifecycle()
    val linkFailed by vm.linkFailed.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val enabled by vm.repeaterEnabled.collectAsStateWithLifecycle()
    val keepHistory by vm.historyEnabled.collectAsStateWithLifecycle()
    val status by vm.repeaterStatus.collectAsStateWithLifecycle()
    val mine by vm.mine.collectAsStateWithLifecycle()
    val remote by vm.remote.collectAsStateWithLifecycle()
    val invite by vm.invite.collectAsStateWithLifecycle()

    BackHandler(onBack = onBack)
    val liveBattery = (status as? RepeaterStatus.Live)?.batteryId
    LaunchedEffect(account?.userId, liveBattery) { vm.refresh() }

    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        AppHeader(
            title = stringResource(R.string.cloud_title),
            start = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.devices_back), tint = MaterialTheme.colorScheme.onPrimary)
                }
            },
        )
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Column(
            Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (linkFailed) Notice(R.string.cloud_link_failed)
            message?.let { Notice(it) }

            val current = account
            when {
                !vm.configured -> Hint(stringResource(R.string.cloud_not_configured))
                current == null -> SignInForm(vm, busy)
                recovering -> NewPasswordForm(vm, busy)
                else -> {
                    Section(R.string.cloud_account)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.cloud_signed_in_as, current.email), Modifier.weight(1f))
                        TextButton(onClick = vm::signOut, enabled = !busy) { Text(stringResource(R.string.cloud_sign_out)) }
                    }
                    HorizontalDivider()
                    SwitchSetting(R.string.cloud_history, R.string.cloud_history_desc, keepHistory, vm::setCloudHistory)
                    HorizontalDivider()
                    RepeaterSection(
                        enabled = enabled,
                        status = status,
                        busy = busy,
                        onChange = { if (it) onRepeaterEnabled(); vm.setRepeater(it) },
                        onShare = vm::createInvite,
                    )
                    if (mine.isNotEmpty()) {
                        Section(R.string.cloud_my_batteries)
                        mine.forEach { OwnBatteryRow(it, busy, vm::removeViewer, vm::deleteHistory) }
                    }
                    HorizontalDivider()
                    RemoteSection(
                        batteries = remote,
                        busy = busy,
                        onRedeem = vm::redeem,
                        onScanFailed = vm::scannerFailed,
                        onWatch = { vm.watch(it); onWatching() },
                        onLeave = vm::leave,
                        onRefresh = vm::refresh,
                    )
                }
            }
        }
    }

    invite?.let { InviteDialog(it, vm::dismissInvite) }
}

/** Replaces the control tab while watching a remote battery. */
@Composable
fun ReadOnlyScreen(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        AppHeader(stringResource(R.string.control_title))
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.remote_read_only_title), style = MaterialTheme.typography.titleMedium)
            Hint(stringResource(R.string.remote_read_only_text))
        }
    }
}

@Composable
private fun SignInForm(vm: CloudViewModel, busy: Boolean) {
    var creating by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    // Deliberately not saveable: the password never goes into the saved instance state.
    var password by remember { mutableStateOf("") }
    val validEmail = "@" in email
    val ready = !busy && validEmail && if (creating) password.length >= MIN_PASSWORD && name.isNotBlank() else password.isNotEmpty()

    Section(if (creating) R.string.cloud_sign_up else R.string.cloud_sign_in)
    if (creating) Field(name, { name = it }, R.string.cloud_name)
    Field(email, { email = it }, R.string.cloud_email, KeyboardType.Email)
    Field(password, { password = it }, R.string.cloud_password, KeyboardType.Password)
    Button(
        onClick = { if (creating) vm.signUp(email, password, name) else vm.signIn(email, password) },
        enabled = ready,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(if (creating) R.string.cloud_sign_up else R.string.cloud_sign_in)) }
    TextButton(onClick = { creating = !creating; vm.clearMessage() }, Modifier.fillMaxWidth()) {
        Text(stringResource(if (creating) R.string.cloud_have_account else R.string.cloud_sign_up))
    }
    if (!creating) {
        TextButton(onClick = { vm.resetPassword(email) }, enabled = !busy && validEmail, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.cloud_forgot))
        }
    }
}

@Composable
private fun NewPasswordForm(vm: CloudViewModel, busy: Boolean) {
    var password by remember { mutableStateOf("") }
    Section(R.string.cloud_new_password)
    Field(password, { password = it }, R.string.cloud_new_password, KeyboardType.Password)
    Button(
        onClick = { vm.setNewPassword(password) },
        enabled = !busy && password.length >= MIN_PASSWORD,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(R.string.cloud_save_password)) }
}

@Composable
private fun RepeaterSection(
    enabled: Boolean,
    status: RepeaterStatus,
    busy: Boolean,
    onChange: (Boolean) -> Unit,
    onShare: (batteryId: String) -> Unit,
) {
    SwitchSetting(R.string.cloud_repeater, R.string.cloud_repeater_desc, enabled, onChange)
    val text = when (status) {
        RepeaterStatus.Off, RepeaterStatus.NeedsAccount -> stringResource(R.string.cloud_repeater_off)
        RepeaterStatus.NeedsBattery -> stringResource(R.string.cloud_repeater_needs_battery)
        RepeaterStatus.Starting -> stringResource(R.string.cloud_repeater_starting)
        RepeaterStatus.Failed -> stringResource(R.string.cloud_repeater_failed)
        is RepeaterStatus.Live ->
            if (status.viewers == 0) stringResource(R.string.cloud_repeater_idle)
            else stringResource(R.string.cloud_repeater_watched, status.viewers)
    }
    Text(text, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
    if (status is RepeaterStatus.Live) {
        Button(onClick = { onShare(status.batteryId) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.cloud_share_qr))
        }
    }
}

@Composable
private fun SwitchSetting(title: Int, description: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Hint(stringResource(description))
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun OwnBatteryRow(
    item: SharedByMe,
    busy: Boolean,
    onRemove: (batteryId: String, viewerId: String) -> Unit,
    onDeleteHistory: (batteryId: String) -> Unit,
) {
    var confirming by remember { mutableStateOf(false) }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.cloud_history_delete)) },
            text = { Text(stringResource(R.string.cloud_history_delete_confirm, item.battery.name)) },
            confirmButton = {
                TextButton(onClick = { confirming = false; onDeleteHistory(item.battery.id) }) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(item.battery.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            TextButton(onClick = { confirming = true }, enabled = !busy) { Text(stringResource(R.string.cloud_history_delete)) }
        }
        if (item.viewers.isEmpty()) Hint(stringResource(R.string.cloud_no_viewers))
        item.viewers.forEach { viewer ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(viewer.name.ifBlank { stringResource(R.string.cloud_unnamed) }, Modifier.weight(1f))
                TextButton(onClick = { onRemove(item.battery.id, viewer.id) }, enabled = !busy) {
                    Text(stringResource(R.string.cloud_remove))
                }
            }
        }
    }
}

@Composable
private fun RemoteSection(
    batteries: List<SharedBattery>,
    busy: Boolean,
    onRedeem: (String) -> Unit,
    onScanFailed: () -> Unit,
    onWatch: (SharedBattery) -> Unit,
    onLeave: (SharedBattery) -> Unit,
    onRefresh: () -> Unit,
) {
    val context = LocalContext.current
    var typing by rememberSaveable { mutableStateOf(false) }
    var code by rememberSaveable { mutableStateOf("") }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.cloud_remote_batteries), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = onRefresh, enabled = !busy) { Text(stringResource(R.string.cloud_refresh)) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { scanQr(context, onRedeem, onScanFailed) }, enabled = !busy, modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.cloud_scan))
        }
        OutlinedButton(onClick = { typing = !typing }, Modifier.weight(1f)) { Text(stringResource(R.string.cloud_enter_code)) }
    }
    if (typing) {
        Field(code, { code = it }, R.string.cloud_code)
        Button(
            onClick = { onRedeem(code); code = ""; typing = false },
            enabled = !busy && code.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.cloud_add)) }
    }
    if (batteries.isEmpty()) Hint(stringResource(R.string.cloud_no_remote))
    batteries.forEach { battery ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(battery.name, style = MaterialTheme.typography.titleSmall)
            if (battery.ownerName.isNotBlank()) Hint(stringResource(R.string.cloud_owner, battery.ownerName))
            val reading = battery.lastReading()
            val seen = battery.lastSeen?.let(::relativeTime)
            Hint(
                if (seen == null) stringResource(R.string.cloud_never_seen)
                else stringResource(R.string.cloud_last_seen, listOfNotNull(reading?.let { "${it.soc}%" }, seen).joinToString(" · ")),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onWatch(battery) }) { Text(stringResource(R.string.cloud_watch)) }
                TextButton(onClick = { onLeave(battery) }, enabled = !busy) { Text(stringResource(R.string.cloud_leave)) }
            }
        }
    }
}

@Composable
private fun InviteDialog(invite: Invite, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val link = InviteCode.encode(invite.token)
    val title = stringResource(R.string.cloud_qr_title)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                QrImage(link, title, Modifier.fillMaxWidth().aspectRatio(1f))
                Text(stringResource(R.string.cloud_qr_hint), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cloud_close)) } },
        dismissButton = { TextButton(onClick = { share(context, link) }) { Text(stringResource(R.string.cloud_qr_send)) } },
    )
}

@Composable
private fun ColumnScope.Notice(message: Int) {
    Text(stringResource(message), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun Section(title: Int) {
    Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: Int, keyboard: KeyboardType = KeyboardType.Text) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        visualTransformation = if (keyboard == KeyboardType.Password) PasswordVisualTransformation() else VisualTransformation.None,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Google's scanner runs in its own screen, so the app needs no camera permission. */
private fun scanQr(context: Context, onText: (String) -> Unit, onFailure: () -> Unit) {
    val options = GmsBarcodeScannerOptions.Builder()
        .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
        .enableAutoZoom()
        .build()
    GmsBarcodeScanning.getClient(context, options).startScan()
        .addOnSuccessListener { barcode -> barcode.rawValue?.let(onText) }
        .addOnFailureListener { onFailure() }
}

private fun share(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, null))
}

private fun relativeTime(timestamp: String): String? = runCatching {
    DateUtils.getRelativeTimeSpanString(
        OffsetDateTime.parse(timestamp).toInstant().toEpochMilli(),
        System.currentTimeMillis(),
        DateUtils.MINUTE_IN_MILLIS,
    ).toString()
}.getOrNull()
