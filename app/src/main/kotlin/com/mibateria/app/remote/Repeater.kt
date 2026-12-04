package com.mibateria.app.remote

import android.util.Log
import com.mibateria.app.MiBateriaApp
import com.mibateria.app.ble.ConnectionState
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.broadcast
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.presenceDataFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield

sealed interface RepeaterStatus {
    data object Off : RepeaterStatus
    data object NeedsAccount : RepeaterStatus
    data object NeedsBattery : RepeaterStatus
    data object Starting : RepeaterStatus
    data class Live(val batteryId: String, val viewers: Int) : RepeaterStatus
    data object Failed : RepeaterStatus
}

/**
 * Repeater mode: forwards the readings of the Bluetooth battery to Supabase. It broadcasts live only
 * while somebody is watching (which keeps the message quota low) and stores the latest reading every
 * minute so viewers still see something if this phone goes offline.
 */
class Repeater(private val app: MiBateriaApp, private val client: SupabaseClient?, private val api: CloudApi?) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val generation = MutableStateFlow(0)

    private val _status = MutableStateFlow<RepeaterStatus>(RepeaterStatus.Off)
    val status: StateFlow<RepeaterStatus> = _status.asStateFlow()

    private data class Inputs(val enabled: Boolean, val userId: String?, val address: String?, val name: String?, val generation: Int)

    fun start() {
        val client = client ?: return
        val api = api ?: return
        scope.launch {
            combine(app.settings.repeaterEnabled, app.account.account, app.bleClient.device, generation) { enabled, account, device, gen ->
                Inputs(enabled, account?.userId, device?.address, device?.name, gen)
            }.distinctUntilChanged().collectLatest { input ->
                val waiting = when {
                    !input.enabled -> RepeaterStatus.Off
                    input.userId == null -> RepeaterStatus.NeedsAccount
                    input.address == null -> RepeaterStatus.NeedsBattery
                    else -> null
                }
                if (waiting != null) _status.value = waiting
                else serve(client, api, checkNotNull(input.address), input.name.orEmpty())
            }
        }
    }

    /** Rejoins with fresh data, e.g. right after removing a viewer rotated the channel. */
    fun restart() {
        generation.value++
    }

    private suspend fun serve(client: SupabaseClient, api: CloudApi, deviceKey: String, name: String) {
        while (true) {
            _status.value = RepeaterStatus.Starting
            try {
                publish(client, api, api.registerBattery(deviceKey, name))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Repeater interrupted: ${e.javaClass.simpleName}")
                _status.value = RepeaterStatus.Failed
                delay(RETRY_MS)
            }
        }
    }

    /** Publishes on the battery's channel; returns when that channel has been rotated. */
    private suspend fun publish(client: SupabaseClient, api: CloudApi, battery: OwnBattery) {
        val channel = client.channel(BatteryChannel.topic(battery.channelKey)) { isPrivate = true }
        try {
            coroutineScope {
                var viewers = 0
                val presence = launch {
                    channel.presenceDataFlow<PresenceInfo>().collect { members ->
                        viewers = members.count { it.role == PresenceInfo.VIEWER }
                        _status.value = RepeaterStatus.Live(battery.id, viewers)
                    }
                }
                yield() // let the presence listener register before joining
                withTimeoutOrNull(JOIN_TIMEOUT_MS) { channel.subscribe(blockUntilSubscribed = true) }
                    ?: error("Could not join the battery channel")
                _status.value = RepeaterStatus.Live(battery.id, viewers)

                var savedAt = 0L
                while (true) {
                    val info = app.bleClient.battery.value
                    if (info != null && app.bleClient.connection.value == ConnectionState.Connected) {
                        val reading = Telemetry.of(info, app.bleClient.cells.value, app.bleClient.hardwareVersion.value)
                        if (viewers > 0 && channel.status.value == RealtimeChannel.Status.SUBSCRIBED) {
                            channel.broadcast(BatteryChannel.EVENT, reading)
                        }
                        val now = System.currentTimeMillis()
                        if (now - savedAt >= SAVE_EVERY_MS) {
                            savedAt = now
                            if (api.saveState(battery.id, reading) != battery.channelKey) break
                        }
                    }
                    delay(PUBLISH_EVERY_MS)
                }
                presence.cancel()
            }
        } finally {
            withContext(NonCancellable) { runCatching { client.realtime.removeChannel(channel) } }
        }
    }

    private companion object {
        const val TAG = "Repeater"
        const val PUBLISH_EVERY_MS = 2_000L
        const val SAVE_EVERY_MS = 60_000L
        const val JOIN_TIMEOUT_MS = 15_000L
        const val RETRY_MS = 10_000L
    }
}
