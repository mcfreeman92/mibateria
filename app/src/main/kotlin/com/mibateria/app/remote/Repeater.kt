package com.mibateria.app.remote

import android.util.Log
import com.mibateria.app.MiBateriaApp
import com.mibateria.app.ble.ConnectionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

sealed interface RepeaterStatus {
    data object Off : RepeaterStatus
    data object NeedsAccount : RepeaterStatus
    data object NeedsBattery : RepeaterStatus
    data object Starting : RepeaterStatus
    data class Live(val batteryId: String, val viewers: Int) : RepeaterStatus
    data object Failed : RepeaterStatus
}

/**
 * Repeater mode: stores the readings of the Bluetooth battery in the database for remote viewers. Only
 * the values that changed are written, at the refresh rate (never faster than [RemotePace] allows) while
 * somebody is watching, and at the heartbeat pace otherwise.
 */
class Repeater(private val app: MiBateriaApp, private val api: CloudApi?) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _status = MutableStateFlow<RepeaterStatus>(RepeaterStatus.Off)
    val status: StateFlow<RepeaterStatus> = _status.asStateFlow()

    private data class Inputs(val enabled: Boolean, val userId: String?, val address: String?, val name: String?)

    fun start() {
        val api = api ?: return
        scope.launch {
            combine(app.settings.repeaterEnabled, app.account.account, app.bleClient.device) { enabled, account, device ->
                Inputs(enabled, account?.userId, device?.address, device?.name)
            }.distinctUntilChanged().collectLatest { input ->
                val waiting = when {
                    !input.enabled -> RepeaterStatus.Off
                    input.userId == null -> RepeaterStatus.NeedsAccount
                    input.address == null -> RepeaterStatus.NeedsBattery
                    else -> null
                }
                if (waiting != null) _status.value = waiting
                else serve(api, checkNotNull(input.address), input.name.orEmpty())
            }
        }
    }

    private suspend fun serve(api: CloudApi, deviceKey: String, name: String) {
        while (true) {
            _status.value = RepeaterStatus.Starting
            try {
                publish(api, api.registerBattery(deviceKey, name))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Repeater interrupted: ${e.javaClass.simpleName}")
                _status.value = RepeaterStatus.Failed
                delay(RETRY_MS)
            }
        }
    }

    private suspend fun publish(api: CloudApi, battery: OwnBattery) {
        // What the database holds, as far as we know. Null makes the next write a whole reading.
        var stored: List<JsonElement>? = null
        var version: Long? = null
        var viewers = 0
        var writtenAt = 0L
        _status.value = RepeaterStatus.Live(battery.id, viewers)

        while (true) {
            val startedAt = System.currentTimeMillis()
            val interval = RemotePace.intervalSeconds(app.settings.refreshSeconds.value)
            val info = app.bleClient.battery.value
            if (info != null && app.bleClient.connection.value == ConnectionState.Connected) {
                val slots = TelemetrySlots.encode(
                    Telemetry.of(info, app.bleClient.cells.value, app.bleClient.hardwareVersion.value),
                )
                val delta = TelemetrySlots.diff(stored, slots)
                val heartbeatDue = startedAt - writtenAt >= RemotePace.HEARTBEAT_MS
                if (stored == null || heartbeatDue || (viewers > 0 && delta.mask != 0L)) {
                    val result = api.pushDelta(battery.id, version, delta, interval)
                    viewers = result.viewers
                    if (result.resync) {
                        stored = null
                        version = null
                    } else {
                        stored = slots
                        version = result.version
                        writtenAt = startedAt
                    }
                    _status.value = RepeaterStatus.Live(battery.id, viewers)
                }
            }
            delay((interval * 1_000L - (System.currentTimeMillis() - startedAt)).coerceAtLeast(MIN_PAUSE_MS))
        }
    }

    private companion object {
        const val TAG = "Repeater"
        const val MIN_PAUSE_MS = 1_000L
        const val RETRY_MS = 10_000L
    }
}
