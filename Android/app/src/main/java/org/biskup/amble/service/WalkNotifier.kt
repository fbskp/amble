package org.biskup.amble.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.biskup.amble.AmbleApp
import org.biskup.amble.MainActivity
import org.biskup.amble.R
import org.biskup.amble.ble.PadConnection
import org.biskup.amble.data.Units
import org.biskup.amble.data.tr

/**
 * The walk on the notification shade and lock screen (what the Live Activity is on iOS): speed, distance and a
 * timer, with a pause button. While a real pad is connected it is the notification of a foreground service, which is
 * what lets Android keep the Bluetooth connection alive when the screen is off or the app is in the background.
 */
class WalkNotifier(private val app: AmbleApp) {
    private val manager: NotificationManager get() = app.getSystemService(NotificationManager::class.java)
    private var serviceRunning = false

    fun createChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val channel = NotificationChannel(CHANNEL_ID, app.tr("Walking pad connection"), NotificationManager.IMPORTANCE_LOW).apply {
            description = app.tr("Shown while Amble is connected to your pad, so Android keeps the connection alive during a walk.")
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    /** Brings the notification and the service in line with what the pad and the manual timer are doing. */
    fun refresh() {
        val pad = if (app.settings.isOnboarded) app.pad else null
        val padConnected = pad != null && pad.state == PadConnection.State.Connected && !pad.isDemo
        val walkActive = (pad?.hasWalk == true) || app.manual.isRunning

        if (padConnected) {
            if (!serviceRunning) startService()
            if (serviceRunning) post() else notifyPlain(walkActive)
        } else {
            if (serviceRunning) stopService()
            notifyPlain(walkActive)
        }
    }

    private fun notifyPlain(walkActive: Boolean) {
        if (walkActive) post() else manager.cancel(NOTIFICATION_ID)
    }

    private fun post() {
        try { manager.notify(NOTIFICATION_ID, build()) } catch (e: SecurityException) { /* notifications not allowed */ }
    }

    private fun startService() {
        try {
            ContextCompat.startForegroundService(app, Intent(app, PadService::class.java))
            serviceRunning = true
        } catch (e: Exception) {
            // Android does not allow starting one from the background; the plain notification does the rest.
            Log.w("Amble.Walk", "foreground service not started: ${e.message}")
            serviceRunning = false
        }
    }

    private fun stopService() {
        app.stopService(Intent(app, PadService::class.java))
        serviceRunning = false
    }

    fun serviceStopped() { serviceRunning = false }

    fun build(): Notification {
        val units = Units(app.settings.unitChoice)
        val pad = if (app.settings.isOnboarded) app.pad else null
        val manual = app.manual
        val open = PendingIntent.getActivity(
            app, 0, Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_amble)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setColor(0xFF1A9A7A.toInt())

        val toggle = PendingIntent.getBroadcast(
            app, 1, Intent(app, WalkActionReceiver::class.java).setAction(ACTION_TOGGLE_PAUSE), PendingIntent.FLAG_IMMUTABLE,
        )
        fun clock(seconds: Long) = if (seconds >= 3600) String.format("%d:%02d:%02d", seconds / 3600, seconds % 3600 / 60, seconds % 60)
        else String.format("%d:%02d", seconds / 60, seconds % 60)

        if (manual.isRunning) {
            val seconds = manual.activeSeconds().toLong()
            builder.setContentTitle(if (manual.isPaused) app.tr("Paused") else app.tr("Manual walk"))
            if (manual.isPaused) {
                builder.setContentText(clock(seconds))
            } else {
                builder.setUsesChronometer(true).setShowWhen(true).setWhen(System.currentTimeMillis() - seconds * 1000)
            }
            builder.addAction(0, if (manual.isPaused) app.tr("Resume") else app.tr("Pause"), toggle)
        } else if (pad != null && pad.hasWalk) {
            val seconds = pad.sessionSeconds.toLong()
            val paused = pad.isPaused
            val title = if (paused) app.tr("Paused") else app.tr("Walking · %@", units.speedText(pad.data.speedKmh ?: 0.0))
            builder.setContentTitle(title)
            val details = "${units.distance(pad.sessionDistanceMeters.toDouble())} · ${pad.sessionSteps} ${app.tr("Steps")}" +
                if (paused) " · ${clock(seconds)}" else ""
            builder.setContentText(details)
            if (!paused) builder.setUsesChronometer(true).setShowWhen(true).setWhen(System.currentTimeMillis() - seconds * 1000)
            if (pad.canControl && pad.pauseSupported) {
                builder.addAction(0, if (paused) app.tr("Resume") else app.tr("Pause"), toggle)
            }
        } else {
            builder.setContentTitle(app.tr("Connected to %@", pad?.deviceName ?: app.tr("Walking pad")))
                .setShowWhen(false)
        }
        return builder.build()
    }

    companion object {
        const val CHANNEL_ID = "walk"
        const val NOTIFICATION_ID = 42
        const val ACTION_TOGGLE_PAUSE = "org.biskup.amble.TOGGLE_PAUSE"
    }
}

/** Keeps the process, and with it the Bluetooth connection to the pad, alive while the pad is connected. */
class PadService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as AmbleApp
        val notification = app.notifier.build()
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(WalkNotifier.NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            } else {
                startForeground(WalkNotifier.NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.w("Amble.Walk", "cannot run in the foreground: ${e.message}")
            app.notifier.serviceStopped()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        (application as AmbleApp).notifier.serviceStopped()
        super.onDestroy()
    }
}

/** The pause button of the walk notification. */
class WalkActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == WalkNotifier.ACTION_TOGGLE_PAUSE) (context.applicationContext as AmbleApp).togglePause()
    }
}
