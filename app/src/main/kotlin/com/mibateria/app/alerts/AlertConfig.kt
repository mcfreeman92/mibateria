package com.mibateria.app.alerts

data class AlertRule(val enabled: Boolean, val value: Double)

data class AlertConfig(
    val masterEnabled: Boolean = false,
    val rules: Map<AlertKind, AlertRule> = AlertKind.entries.associateWith { AlertRule(false, it.defaultValue) },
) {
    fun rule(kind: AlertKind): AlertRule = rules[kind] ?: AlertRule(false, kind.defaultValue)

    fun withRule(kind: AlertKind, rule: AlertRule): AlertConfig = copy(rules = rules + (kind to rule))

    val anyRuleEnabled: Boolean get() = rules.values.any { it.enabled }
}
