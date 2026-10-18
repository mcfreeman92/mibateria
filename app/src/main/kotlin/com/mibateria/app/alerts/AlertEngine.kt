package com.mibateria.app.alerts

import com.mibateria.protocol.BatteryInfo
import kotlin.math.abs
import kotlin.math.max

sealed interface AlertEvent {
    val kind: AlertKind

    /** [repeat] is true for the periodic reminder while the limit stays exceeded. */
    data class Triggered(override val kind: AlertKind, val value: Double, val threshold: Double, val repeat: Boolean) : AlertEvent

    data class Cleared(override val kind: AlertKind) : AlertEvent
}

/**
 * Turns a stream of readings into alert events without spamming:
 *  - the limit must stay exceeded for [debounceMs] before it fires (ignores one-sample spikes);
 *  - it fires once, then reminds every [repeatMs] while still exceeded;
 *  - it only clears after the reading is back inside the limit by a small margin (2 %), so a value
 *    hovering right at the threshold does not flip on and off.
 *
 * Call [evaluate] periodically (not only when the reading changes) so the timers advance.
 */
class AlertEngine(
    private val debounceMs: Long = 3_000L,
    private val repeatMs: Long = 10 * 60_000L,
) {
    private class State {
        var violatingSince: Long? = null
        var active = false
        var lastNotified = 0L
    }

    private val states = AlertKind.entries.associateWith { State() }

    fun evaluate(info: BatteryInfo, config: AlertConfig, now: Long): List<AlertEvent> {
        val events = mutableListOf<AlertEvent>()
        for (kind in AlertKind.entries) {
            val rule = config.rule(kind)
            val state = states.getValue(kind)
            val value = if (config.masterEnabled && rule.enabled) kind.measure(info) else null
            val threshold = rule.value
            val margin = max(abs(threshold) * HYSTERESIS, MIN_MARGIN)

            if (state.active) {
                val recovered = value == null ||
                    if (kind.above) value <= threshold - margin else value >= threshold + margin
                if (recovered) {
                    state.active = false
                    state.violatingSince = null
                    events += AlertEvent.Cleared(kind)
                } else if (now - state.lastNotified >= repeatMs) {
                    state.lastNotified = now
                    events += AlertEvent.Triggered(kind, value, threshold, repeat = true)
                }
            } else {
                val violated = value != null && if (kind.above) value > threshold else value < threshold
                if (!violated) {
                    state.violatingSince = null
                } else {
                    val since = state.violatingSince ?: now.also { state.violatingSince = it }
                    if (now - since >= debounceMs) {
                        state.active = true
                        state.lastNotified = now
                        events += AlertEvent.Triggered(kind, value!!, threshold, repeat = false)
                    }
                }
            }
        }
        return events
    }

    /** Forgets everything, e.g. when the battery disconnects. */
    fun reset() {
        states.values.forEach {
            it.active = false
            it.violatingSince = null
        }
    }

    private companion object {
        const val HYSTERESIS = 0.02
        const val MIN_MARGIN = 0.1
    }
}
