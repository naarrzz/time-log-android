package com.narzalcaide.timelog

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.widget.RemoteViews

object Notifs {
    const val CHANNEL_RUNNING = "running_live"
    private const val CHANNEL_RUNNING_OLD = "running"   // v0.1.0, default importance; importance can't be raised in place
    const val CHANNEL_ALERTS = "alerts"
    const val ID_RUNNING = 1
    const val ID_LONG = 2
    const val ID_GAPS = 3

    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        // High importance so it sorts to the top and shows on the lock screen, but silent.
        val running = NotificationChannel(CHANNEL_RUNNING, "Running timer", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "The tile that's running now, with a timer and Stop."
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        val alerts = NotificationChannel(CHANNEL_ALERTS, "Reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "A tile still running after 4 hours, and gaps left at 9 PM."
        }
        nm.createNotificationChannels(listOf(running, alerts))
        if (nm.getNotificationChannel(CHANNEL_RUNNING_OLD) != null) nm.deleteNotificationChannel(CHANNEL_RUNNING_OLD)
    }

    fun open(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun stop(context: Context): Notification.Action = Notification.Action.Builder(
        Icon.createWithResource(context, R.drawable.ic_stop), context.getString(R.string.stop), tap(context, "timelog://stop"),
    ).build()

    // timelog://stop or timelog://tile/<id>, without opening the app (TapReceiver).
    fun tap(context: Context, uri: String): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri), context, TapReceiver::class.java).addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}

// The Android version of the iOS Live Activity: the running tile with a ticking timer and Stop.
// It's a plain ongoing notification, with no foreground service behind it: Android itself draws the timer, so nothing of
// ours has to keep running, and Google Play has nothing to review. It stays when the app is closed, and BootReceiver
// brings it back after a restart or an update. Android 14 and newer let you swipe away any app's ongoing notification
// while the phone is unlocked, with or without a service.
object LiveNotification {
    // Android 16 reads this extra (Notification.EXTRA_REQUEST_PROMOTED_ONGOING) to ask for a Live Update.
    private const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"

    @SuppressLint("MissingPermission")   // canPost checks it
    fun sync(context: Context, snap: Snapshot?) {
        val nm = context.getSystemService(NotificationManager::class.java)
        val running = snap?.running
        if (running?.let { System.currentTimeMillis() - it.start > Alerts.LONG_AFTER_MS } != true) nm.cancel(Notifs.ID_LONG)   // stopped or switched
        if (running == null) nm.cancel(Notifs.ID_RUNNING)
        else if (Notifs.canPost(context)) nm.notify(Notifs.ID_RUNNING, build(context, running))
    }

    private fun build(context: Context, running: Running): Notification {
        Notifs.ensureChannels(context)
        val color = parseColor(running.color)
        val since = since(context, running)
        val secondary = if (running.sub.isNullOrBlank()) since else "${running.sub} · $since"

        @Suppress("DEPRECATION")
        val builder = Notification.Builder(context, Notifs.CHANNEL_RUNNING)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle(running.name)
            .setContentText(secondary)
            .setWhen(running.start)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            // Never pops up over the screen (it would cover the widget that was just tapped). The channel stays high, so it's on top.
            .setGroup("running").setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY)
            .setColor(color)
            .setPriority(Notification.PRIORITY_MAX)   // older OEM sorting; channel importance rules on 8.0+
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(Notifs.open(context))
            .addAction(Notifs.stop(context))
        if (Build.VERSION.SDK_INT >= 31) builder.setCategory(Notification.CATEGORY_STOPWATCH)

        // Android 16: a Live Update (pinned on top, on the lock screen, and a chip with the timer in the status bar).
        // Android only allows it for its own layout, so the big timer below is for every other phone.
        val live = Build.VERSION.SDK_INT >= 36 &&
            context.getSystemService(NotificationManager::class.java).canPostPromotedNotifications()
        if (live) builder.addExtras(Bundle().apply { putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true) })
        else builder.setStyle(Notification.DecoratedCustomViewStyle()).setCustomContentView(bigTimer(context, running, color, secondary))
        return builder.build()
    }

    // A real ticking timer in the content, since some phones (ColorOS) show the start time in the header
    // instead of honoring setUsesChronometer. Not colorized: the tile color is only the thin bar, so the card
    // matches the system's other notifications and the text keeps the system's contrast.
    private fun bigTimer(context: Context, running: Running, color: Int, secondary: String) =
        RemoteViews(context.packageName, R.layout.notif_running).apply {
            setInt(R.id.notif_accent, "setColorFilter", color)
            setTextViewText(R.id.notif_title, running.name)
            setTextViewText(R.id.notif_sub, secondary)
            setChronometer(
                R.id.notif_chrono,
                SystemClock.elapsedRealtime() - (System.currentTimeMillis() - running.start), null, true,
            )
        }
}
