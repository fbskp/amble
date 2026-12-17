package org.biskup.amble.data

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.biskup.amble.AmbleApp
import org.biskup.amble.MainActivity
import org.biskup.amble.R
import java.time.LocalDate
import java.time.ZoneId

/**
 * An optional daily reminder, off by default. Scheduled on the phone only (no server, no account): the next week of
 * reminders is queued whenever the app updates its history, and today's is dropped once a walk has started or is done.
 */
object Reminder {
    const val CHANNEL_ID = "reminder"
    private const val DAYS = 7
    private val MESSAGES = listOf(
        "Psst. The belt is free, and your companion has started yawning.",
        "Time for a slow stroll? Even a few minutes count.",
        "Your weekly goals won't walk themselves. A short stroll?",
        "A message from a very patient friend: it's walk o'clock.",
        "Even a snail gets there in the end. Shall we start today?",
        "No pressure. Just a gentle nudge towards the belt.",
        "Slow steps count too. The belt is waiting.",
        "Your companion has been eyeing the belt all day.",
    )

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val channel = NotificationChannel(CHANNEL_ID, context.tr("Daily reminder"), NotificationManager.IMPORTANCE_DEFAULT)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun hasNotificationPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun intent(context: Context, offset: Int, message: Int, flags: Int): PendingIntent? =
        PendingIntent.getBroadcast(
            context, 7000 + offset,
            Intent(context, ReminderReceiver::class.java).putExtra("message", message),
            flags or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Replaces the queued reminders with the next week's, or with none when the reminder is off. */
    fun reschedule(context: Context, settings: Settings, walkedToday: Boolean) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        for (offset in 0 until DAYS) {
            intent(context, offset, 0, PendingIntent.FLAG_NO_CREATE)?.let { alarms.cancel(it); it.cancel() }
        }
        if (!settings.reminderOn || !hasNotificationPermission(context)) return

        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val minutes = settings.reminderMinutes
        for (offset in 0 until DAYS) {
            val day = LocalDate.now(zone).plusDays(offset.toLong())
            val fire = day.atTime(minutes / 60, minutes % 60).atZone(zone).toInstant().toEpochMilli()
            if (fire <= now) continue
            if (offset == 0 && walkedToday) continue   // no nagging after a walk
            // A different line each day, the same one for the same day however often this runs.
            val index = (day.toEpochDay() % MESSAGES.size).toInt()
            val pending = intent(context, offset, index, PendingIntent.FLAG_UPDATE_CURRENT) ?: continue
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fire, pending)
        }
    }

    fun show(context: Context, index: Int) {
        if (!hasNotificationPermission(context)) return
        // The alarm was set before the walk began, so look again now.
        if ((context.applicationContext as? AmbleApp)?.isWalking == true) return
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_amble)
            .setContentTitle("Amble")
            .setContentText(context.tr(MESSAGES[index.coerceIn(MESSAGES.indices)]))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.tr(MESSAGES[index.coerceIn(MESSAGES.indices)])))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { NotificationManagerCompat.from(context).notify(7001, notification) } catch (e: SecurityException) { /* permission revoked meanwhile */ }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Reminder.show(context, intent.getIntExtra("message", 0))
    }
}

/** Alarms do not survive a restart of the phone, so the queue is rebuilt then. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? AmbleApp ?: return
        Reminder.reschedule(app, app.settings, app.goals.walkedToday)
    }
}
