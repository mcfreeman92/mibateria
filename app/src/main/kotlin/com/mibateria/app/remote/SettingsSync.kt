package com.mibateria.app.remote

import android.util.Log
import com.mibateria.app.MiBateriaApp
import com.mibateria.app.alerts.AlertConfig
import com.mibateria.app.alerts.AlertKind
import com.mibateria.app.alerts.AlertRule
import com.mibateria.app.data.TemperatureUnit
import com.mibateria.app.data.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Preferences(
    val temperatureUnit: String? = null,
    val themeMode: String? = null,
    val refreshSeconds: Int? = null,
    val showPowerInNotification: Boolean? = null,
)

@Serializable
data class RuleValue(val enabled: Boolean, val value: Double)

@Serializable
data class Alerts(val masterEnabled: Boolean? = null, val rules: Map<String, RuleValue> = emptyMap()) {
    /** Applies these over [current]; limits this version does not know about are ignored. */
    fun mergeInto(current: AlertConfig): AlertConfig {
        var result = current.copy(masterEnabled = masterEnabled ?: current.masterEnabled)
        for (kind in AlertKind.entries) {
            val rule = rules[kind.name] ?: continue
            result = result.withRule(kind, AlertRule(rule.enabled, rule.value.coerceIn(kind.validRange)))
        }
        return result
    }

    companion object {
        fun of(config: AlertConfig) = Alerts(
            masterEnabled = config.masterEnabled,
            rules = AlertKind.entries.associate { it.name to config.rule(it).let { r -> RuleValue(r.enabled, r.value) } },
        )
    }
}

@Serializable
data class SettingsRow(
    @SerialName("user_id") val userId: String,
    val preferences: Preferences,
    val alerts: Alerts,
)

/**
 * Keeps each account's preferences and alert limits in Supabase. On sign-in the stored copy wins,
 * unless this phone has changes that never reached the server. Device-specific choices (background
 * monitoring, repeater mode, last battery) are deliberately not synced.
 */
@OptIn(FlowPreview::class)
class SettingsSync(private val app: MiBateriaApp, private val api: CloudApi?) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun start() {
        val api = api ?: return
        scope.launch {
            app.account.account.map { it?.userId }.distinctUntilChanged().collectLatest { userId ->
                if (userId != null) sync(api, userId)
            }
        }
    }

    private suspend fun sync(api: CloudApi, userId: String) {
        var skipFirst = false
        if (!app.settings.pendingUpload) {
            val stored = retrying { api.fetchSettings(userId) }
            if (stored != null) {
                apply(stored)
                skipFirst = true
            }
        }
        val settings = app.settings
        combine(
            settings.temperatureUnit,
            settings.themeMode,
            settings.refreshSeconds,
            settings.showPowerInNotification,
            app.alertStore.config,
        ) { unit, theme, refresh, showPower, alerts ->
            SettingsRow(userId, Preferences(unit.name, theme.name, refresh, showPower), Alerts.of(alerts))
        }
            .distinctUntilChanged()
            .drop(if (skipFirst) 1 else 0)
            .onEach { settings.pendingUpload = true }
            .debounce(UPLOAD_DEBOUNCE_MS)
            .collectLatest { row ->
                retrying { api.saveSettings(row) }
                settings.pendingUpload = false
            }
    }

    private fun apply(row: SettingsRow) {
        val prefs = row.preferences
        TemperatureUnit.entries.firstOrNull { it.name == prefs.temperatureUnit }?.let(app.settings::setTemperatureUnit)
        ThemeMode.entries.firstOrNull { it.name == prefs.themeMode }?.let(app.settings::setThemeMode)
        prefs.refreshSeconds?.let(app.settings::setRefreshSeconds)
        prefs.showPowerInNotification?.let(app.settings::setShowPowerInNotification)
        app.alertStore.replace(row.alerts.mergeInto(app.alertStore.config.value))
    }

    private suspend fun <T> retrying(block: suspend () -> T): T {
        while (true) {
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Settings sync failed: ${e.javaClass.simpleName}")
                delay(RETRY_MS)
            }
        }
    }

    private companion object {
        const val TAG = "SettingsSync"
        const val UPLOAD_DEBOUNCE_MS = 1_500L
        const val RETRY_MS = 30_000L
    }
}
