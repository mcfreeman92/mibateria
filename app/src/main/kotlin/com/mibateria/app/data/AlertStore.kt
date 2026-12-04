package com.mibateria.app.data

import android.content.Context
import com.mibateria.app.alerts.AlertConfig
import com.mibateria.app.alerts.AlertKind
import com.mibateria.app.alerts.AlertRule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** SharedPreferences-backed alert limits exposed as a flow. */
class AlertStore(context: Context) {
    private val prefs = context.getSharedPreferences("alerts", Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(load())
    val config: StateFlow<AlertConfig> = _config.asStateFlow()

    fun setMasterEnabled(enabled: Boolean) {
        _config.value = _config.value.copy(masterEnabled = enabled)
        prefs.edit().putBoolean(KEY_MASTER, enabled).apply()
    }

    fun setRule(kind: AlertKind, rule: AlertRule) {
        _config.value = _config.value.withRule(kind, rule)
        prefs.edit()
            .putBoolean("${kind.name}_enabled", rule.enabled)
            .putFloat("${kind.name}_value", rule.value.toFloat())
            .apply()
    }

    /** Replaces everything, e.g. with the limits stored in the account. */
    fun replace(config: AlertConfig) {
        setMasterEnabled(config.masterEnabled)
        AlertKind.entries.forEach { setRule(it, config.rule(it)) }
    }

    private fun load(): AlertConfig = AlertConfig(
        masterEnabled = prefs.getBoolean(KEY_MASTER, false),
        rules = AlertKind.entries.associateWith {
            AlertRule(
                enabled = prefs.getBoolean("${it.name}_enabled", false),
                value = prefs.getFloat("${it.name}_value", it.defaultValue.toFloat()).toDouble(),
            )
        },
    )

    private companion object {
        const val KEY_MASTER = "master_enabled"
    }
}
