package com.mibateria.app.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import com.mibateria.app.MainActivity
import com.mibateria.app.R
import com.mibateria.app.alerts.AlertEvent
import com.mibateria.app.alerts.AlertKind
import com.mibateria.app.data.TemperatureUnit
import com.mibateria.app.ui.formatDuration
import com.mibateria.app.ui.screens.alertTitleRes

/** Builds and posts the persistent status notification and the alert notifications. */
class Notifier(private val context: Context) {

    private val manager = NotificationManagerCompat.from(context)

    fun createChannels() {
        val system = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        system.createNotificationChannel(
            NotificationChannel(CHANNEL_STATUS, context.getString(R.string.channel_status), NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            },
        )
        system.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERTS, context.getString(R.string.channel_alerts), NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
            },
        )
    }

    // ---- Persistent status bar ---------------------------------------------------------------

    fun buildStatus(s: StatusSnapshot): Notification {
        val (title, text) = statusTexts(s)
        val icon = if (s.connected && s.soc != null) socIcon(s.soc) else IconCompat.createWithResource(context, R.drawable.ic_stat_battery)
        return NotificationCompat.Builder(context, CHANNEL_STATUS)
            .setSmallIcon(icon)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openAppIntent())
            .addAction(0, context.getString(R.string.notif_action_disconnect), disconnectIntent())
            .build()
    }

    private fun statusTexts(s: StatusSnapshot): Pair<String, String> {
        if (!s.connected) {
            val text = s.soc?.let { context.getString(R.string.notif_reconnecting, it) } ?: context.getString(R.string.devices_reconnecting)
            return context.getString(R.string.notif_offline) to text
        }
        val soc = s.soc ?: return context.getString(R.string.app_name) to context.getString(R.string.notif_waiting)
        val state = context.getString(
            when (s.state) {
                PowerState.Charging -> R.string.notif_charging
                PowerState.Discharging -> R.string.notif_discharging
                PowerState.Idle -> R.string.notif_idle
            },
        )
        val parts = buildList {
            s.hoursToEmpty?.let { add(context.getString(R.string.notif_time_empty, formatDuration(it))) }
            s.hoursToFull?.let { add(context.getString(R.string.notif_time_full, formatDuration(it))) }
            if (s.showPower) add("%.1f W".format(s.powerWatts))
        }
        return "$soc% · $state" to parts.joinToString(" · ")
    }

    fun updateStatus(notification: Notification) = notifyIfAllowed(STATUS_ID, notification)

    /** Status-bar icon that shows the charge percentage as digits. */
    private fun socIcon(soc: Int): IconCompat {
        val size = 96
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
            textSize = if (soc >= 100) 54f else 76f
        }
        val baseline = size / 2f - (paint.descent() + paint.ascent()) / 2f
        Canvas(bitmap).drawText(soc.toString(), size / 2f, baseline, paint)
        return IconCompat.createWithBitmap(bitmap)
    }

    // ---- Alerts ------------------------------------------------------------------------------

    fun postAlert(event: AlertEvent.Triggered, temperature: TemperatureUnit) {
        val text = context.getString(
            R.string.alert_text,
            event.kind.unit.format(event.value, temperature),
            event.kind.unit.format(event.threshold, temperature),
        )
        post(alertId(event.kind), context.getString(alertTitleRes(event.kind)), text)
    }

    fun postTest() = post(TEST_ID, context.getString(R.string.alerts_test_title), context.getString(R.string.alerts_test_text))

    fun cancelAlert(kind: AlertKind) = manager.cancel(alertId(kind))

    fun cancelAllAlerts() = AlertKind.entries.forEach(::cancelAlert)

    private fun post(id: Int, title: String, text: String) {
        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_battery)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent())
            .build()
        notifyIfAllowed(id, notification)
    }

    @SuppressLint("MissingPermission") // checked in canNotify()
    private fun notifyIfAllowed(id: Int, notification: Notification) {
        if (canNotify()) manager.notify(id, notification)
    }

    private fun canNotify() = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED ||
        android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU

    private fun alertId(kind: AlertKind) = ALERT_ID_BASE + kind.ordinal

    // ---- Intents -----------------------------------------------------------------------------

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun disconnectIntent(): PendingIntent = PendingIntent.getService(
        context, 1,
        Intent(context, MonitorService::class.java).setAction(MonitorService.ACTION_DISCONNECT),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val STATUS_ID = 1
        private const val TEST_ID = 2
        private const val ALERT_ID_BASE = 100
        private const val CHANNEL_STATUS = "status"
        private const val CHANNEL_ALERTS = "alerts"
    }
}
