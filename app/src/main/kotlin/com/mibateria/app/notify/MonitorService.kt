package com.mibateria.app.notify

import android.annotation.SuppressLint
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import com.mibateria.app.MiBateriaApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps the process (and therefore the BLE link and the alert checks)
 * alive while the app is closed, and keeps the status notification up to date.
 * [com.mibateria.app.BatteryHub] starts and stops it based on the settings and connection.
 */
class MonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as MiBateriaApp
        if (intent?.action == ACTION_DISCONNECT) {
            app.hub.disconnect()
            stopSelf()
            return START_NOT_STICKY
        }
        ServiceCompat.startForeground(
            this,
            Notifier.STATUS_ID,
            app.notifier.buildStatus(app.hub.status.value),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
        if (job == null) {
            job = scope.launch {
                app.hub.status.collect { status ->
                    app.notifier.updateStatus(app.notifier.buildStatus(status))
                }
            }
            scope.launch { app.settings.repeaterEnabled.collect(::keepCpuAwake) }
        }
        // If the system kills the process the BLE session is gone anyway; nothing to restore.
        return START_NOT_STICKY
    }

    /** A repeater has to keep sending with the screen off, so it holds the CPU while the service runs. */
    @SuppressLint("WakelockTimeout")
    private fun keepCpuAwake(awake: Boolean) {
        if (awake && wakeLock == null) {
            val power = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mibateria:repeater").apply { acquire() }
        } else if (!awake) {
            wakeLock?.release()
            wakeLock = null
        }
    }

    override fun onDestroy() {
        keepCpuAwake(false)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_DISCONNECT = "com.mibateria.app.action.DISCONNECT"
    }
}
