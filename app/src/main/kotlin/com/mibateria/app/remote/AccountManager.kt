package com.mibateria.app.remote

import android.net.Uri
import android.util.Log
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class Account(val userId: String, val email: String)

/** Sign-in state and the account operations (e-mail and password). */
class AccountManager(private val client: SupabaseClient?) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _account = MutableStateFlow<Account?>(null)
    val account: StateFlow<Account?> = _account.asStateFlow()

    /** True after opening a password recovery link, until the new password is saved. */
    private val _recovering = MutableStateFlow(false)
    val recovering: StateFlow<Boolean> = _recovering.asStateFlow()

    private val _linkFailed = MutableStateFlow(false)
    val linkFailed: StateFlow<Boolean> = _linkFailed.asStateFlow()

    val configured: Boolean get() = client != null

    fun start() {
        val client = client ?: return
        scope.launch {
            client.auth.sessionStatus.collect { status ->
                when (status) {
                    is SessionStatus.Authenticated ->
                        status.session.user?.let { _account.value = Account(it.id, it.email.orEmpty()) }
                    is SessionStatus.NotAuthenticated -> _account.value = null
                    // Loading, or no network to refresh the token: keep what we had.
                    else -> Unit
                }
            }
        }
    }

    suspend fun signIn(email: String, password: String) {
        val auth = requireClient().auth
        auth.signInWith(Email) {
            this.email = email
            this.password = password
        }
    }

    /** Returns true when the user still has to confirm the address from their inbox. */
    suspend fun signUp(email: String, password: String, displayName: String): Boolean {
        val auth = requireClient().auth
        auth.signUpWith(Email) {
            this.email = email
            this.password = password
            data = buildJsonObject { put("display_name", displayName) }
        }
        return auth.currentSessionOrNull() == null
    }

    suspend fun sendPasswordReset(email: String) {
        requireClient().auth.resetPasswordForEmail(email, redirectUrl = SupabaseProvider.RECOVERY_REDIRECT)
    }

    suspend fun setNewPassword(password: String) {
        requireClient().auth.updateUser { this.password = password }
        _recovering.value = false
    }

    suspend fun signOut() {
        val auth = requireClient().auth
        try {
            auth.signOut()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // No network: forget the session on this phone anyway.
            auth.clearSession()
        }
        _recovering.value = false
    }

    /** Completes an e-mail confirmation or password recovery link. */
    fun onDeepLink(uri: Uri) {
        val client = client ?: return
        if (uri.scheme != SupabaseProvider.LINK_SCHEME || uri.host != SupabaseProvider.LINK_HOST) return
        scope.launch {
            _linkFailed.value = false
            try {
                val code = uri.getQueryParameter("code") ?: error("link without code")
                client.auth.awaitInitialization()
                client.auth.exchangeCodeForSession(code)
                if (uri.path == SupabaseProvider.RECOVERY_PATH) _recovering.value = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Expired, already used, or requested from another phone.
                Log.w(TAG, "Could not complete the account link: ${e.javaClass.simpleName}")
                _linkFailed.value = true
            }
        }
    }

    private fun requireClient() = checkNotNull(client) { "Supabase is not configured" }

    private companion object {
        const val TAG = "AccountManager"
    }
}
