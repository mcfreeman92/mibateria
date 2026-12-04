package com.mibateria.app.remote

import android.util.Log
import com.mibateria.app.MiBateriaApp
import com.mibateria.app.ble.ConnectionState
import com.mibateria.app.data.HistorySample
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

/**
 * Saves one sample a minute of the Bluetooth battery to the signed-in account. Samples taken without
 * internet wait in memory (up to a day) and are uploaded when the connection returns.
 */
class CloudHistory(private val app: MiBateriaApp, private val api: CloudApi?) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val outbox = HistoryOutbox()

    private val _batteryIds = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Cloud id of each Bluetooth device seen by this account, by address. */
    val batteryIds: StateFlow<Map<String, String>> = _batteryIds.asStateFlow()

    fun start() {
        val api = api ?: return
        scope.launch {
            combine(app.account.account, app.settings.cloudHistoryEnabled) { account, enabled ->
                account?.userId?.takeIf { enabled }
            }.distinctUntilChanged().collectLatest { userId ->
                // Never upload one account's samples into another.
                outbox.clear()
                _batteryIds.value = emptyMap()
                if (userId != null) record(api)
            }
        }
    }

    private suspend fun record(api: CloudApi) {
        var sampledAt = 0L
        var sampledDevice: String? = null
        var retryAt = 0L
        while (true) {
            val device = app.bleClient.device.value
            val info = app.bleClient.battery.value
            val now = System.currentTimeMillis()
            if (device != null && info != null && app.bleClient.connection.value == ConnectionState.Connected &&
                (device.address != sampledDevice || now - sampledAt >= SAMPLE_EVERY_MS)
            ) {
                outbox.add(device.address, device.name, HistorySample.of(info, app.bleClient.cells.value, now))
                sampledAt = now
                sampledDevice = device.address
            }
            if (now >= retryAt && !upload(api)) retryAt = now + RETRY_MS
            delay(TICK_MS)
        }
    }

    /** Sends what is waiting; false if something failed and should be retried later. */
    private suspend fun upload(api: CloudApi): Boolean {
        var complete = true
        for (batch in outbox.batches()) {
            try {
                val id = _batteryIds.value[batch.address]
                    ?: api.registerBattery(batch.address, batch.name).id.also { _batteryIds.value += batch.address to it }
                api.saveHistory(id, batch.samples.map(HistoryUpload::of))
                outbox.sent(batch)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "History upload failed: ${e.javaClass.simpleName}")
                _batteryIds.value -= batch.address // the battery may have been deleted: register again
                complete = false
            }
        }
        return complete
    }

    private companion object {
        const val TAG = "CloudHistory"
        const val TICK_MS = 5_000L
        const val SAMPLE_EVERY_MS = 60_000L
        const val RETRY_MS = 60_000L
    }
}
