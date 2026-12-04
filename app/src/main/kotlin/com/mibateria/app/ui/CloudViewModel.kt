package com.mibateria.app.ui

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mibateria.app.MiBateriaApp
import com.mibateria.app.R
import com.mibateria.app.remote.CloudApi
import com.mibateria.app.remote.Invite
import com.mibateria.app.remote.InviteCode
import com.mibateria.app.remote.OwnBattery
import com.mibateria.app.remote.SharedBattery
import com.mibateria.app.remote.Viewer
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.RestException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException

/** One of my batteries together with the people allowed to watch it. */
data class SharedByMe(val battery: OwnBattery, val viewers: List<Viewer>)

/** Account, sharing and remote batteries: everything the cloud screen shows and does. */
class CloudViewModel(private val app: MiBateriaApp) : ViewModel() {
    private val accounts = app.account

    val configured = accounts.configured
    val account = accounts.account
    val recovering = accounts.recovering
    val linkFailed = accounts.linkFailed
    val repeaterEnabled = app.settings.repeaterEnabled
    val historyEnabled = app.settings.cloudHistoryEnabled
    val repeaterStatus = app.repeater.status

    private val _mine = MutableStateFlow<List<SharedByMe>>(emptyList())
    val mine: StateFlow<List<SharedByMe>> = _mine.asStateFlow()

    private val _remote = MutableStateFlow<List<SharedBattery>>(emptyList())
    val remote: StateFlow<List<SharedBattery>> = _remote.asStateFlow()

    private val _invite = MutableStateFlow<Invite?>(null)
    val invite: StateFlow<Invite?> = _invite.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()

    fun signIn(email: String, password: String) = task { accounts.signIn(email.trim(), password) }

    fun signUp(email: String, password: String, name: String) = task {
        if (accounts.signUp(email.trim(), password, name.trim())) _message.value = R.string.cloud_check_email
    }

    fun resetPassword(email: String) = task {
        accounts.sendPasswordReset(email.trim())
        _message.value = R.string.cloud_reset_sent
    }

    fun setNewPassword(password: String) = task {
        accounts.setNewPassword(password)
        _message.value = R.string.cloud_password_saved
    }

    fun signOut() = task {
        app.settings.setRepeaterEnabled(false)
        if (app.hub.isRemote.value) app.hub.disconnect()
        accounts.signOut()
        app.settings.pendingUpload = false
        _mine.value = emptyList()
        _remote.value = emptyList()
        _invite.value = null
    }

    fun setRepeater(enabled: Boolean) = app.settings.setRepeaterEnabled(enabled)

    fun setCloudHistory(enabled: Boolean) = app.settings.setCloudHistoryEnabled(enabled)

    fun deleteHistory(batteryId: String) = withCloud { api, _ ->
        api.deleteHistory(batteryId)
        _message.value = R.string.cloud_history_deleted
    }

    fun refresh() = withCloud { api, userId -> load(api, userId) }

    fun createInvite(batteryId: String) = withCloud { api, _ -> _invite.value = api.createInvite(batteryId) }

    /** Closing the QR also reloads, so whoever just scanned it shows up. */
    fun dismissInvite() {
        _invite.value = null
        refresh()
    }

    /** Accepts the text of a scanned QR or a pasted code. */
    fun redeem(text: String) = withCloud { api, userId ->
        val token = InviteCode.parse(text)
        if (token == null) {
            _message.value = R.string.cloud_error_invite
        } else {
            api.redeemInvite(token)
            _message.value = R.string.cloud_added
            load(api, userId)
        }
    }

    fun removeViewer(batteryId: String, viewerId: String) = withCloud { api, userId ->
        api.revokeAccess(batteryId, viewerId)
        app.repeater.restart() // move to the new channel right away
        load(api, userId)
    }

    fun leave(battery: SharedBattery) = withCloud { api, userId ->
        if (app.hub.isRemote.value && app.hub.device.value?.address == battery.id) app.hub.disconnect()
        api.revokeAccess(battery.id, userId)
        load(api, userId)
    }

    fun watch(battery: SharedBattery) = app.hub.connectRemote(battery)

    fun scannerFailed() {
        _message.value = R.string.cloud_error_scanner
    }

    fun clearMessage() {
        _message.value = null
    }

    private suspend fun load(api: CloudApi, userId: String) {
        _remote.value = api.sharedBatteries()
        _mine.value = api.ownBatteries(userId).map { SharedByMe(it, api.viewers(it.id)) }
    }

    private fun withCloud(block: suspend (CloudApi, String) -> Unit) {
        val api = app.cloud ?: return
        val userId = account.value?.userId ?: return
        task { block(api, userId) }
    }

    private fun task(block: suspend () -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            _message.value = null
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Never log or show the raw message: it can carry the request headers.
                Log.w(TAG, "Cloud action failed: ${e.javaClass.simpleName}")
                _message.value = messageFor(e)
            } finally {
                _busy.value = false
            }
        }
    }

    @StringRes
    private fun messageFor(e: Exception): Int {
        if (e is HttpRequestException || e is IOException) return R.string.cloud_error_network
        val code = (e as? RestException)?.let { "${it.error} ${it.message}" }.orEmpty()
        return when {
            "invalid_credentials" in code -> R.string.cloud_error_credentials
            "email_not_confirmed" in code -> R.string.cloud_error_unconfirmed
            "user_already_exists" in code || "email_exists" in code -> R.string.cloud_error_exists
            "weak_password" in code -> R.string.cloud_error_weak
            "rate_limit" in code -> R.string.cloud_error_rate
            "invite_invalid" in code -> R.string.cloud_error_invite
            "own_battery" in code -> R.string.cloud_error_own
            "too_many_batteries" in code -> R.string.cloud_error_too_many
            else -> R.string.cloud_error_generic
        }
    }

    private companion object {
        const val TAG = "CloudViewModel"
    }
}
