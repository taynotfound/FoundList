package de.taymaerz.foundlist.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import de.taymaerz.foundlist.data.Todo

object Reminders {
    const val CHANNEL_ID = "todo_reminders"
    /** id used by the "send a test reminder" button, never a real task */
    const val TEST_ID = -7L

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Task reminders", NotificationManager.IMPORTANCE_HIGH)
        )
    }

    /** Android 13+: without this permission notify() silently does nothing. */
    fun notificationsAllowed(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** Permission check in the form lint (and the platform) wants before notify(). */
    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || androidx.core.content.ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.POST_NOTIFICATIONS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /** Android 12+: without the grant, alarms fall back to inexact timing. */
    fun exactAlarmsAllowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 ||
            context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** Posts a real notification in ten seconds, through the same alarm path as tasks. */
    fun test(context: Context) {
        ensureChannel(context)
        val at = System.currentTimeMillis() + 10_000L
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = pending(context, TEST_ID, "Test reminder \u2014 if you can read this, reminders work")
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun schedule(context: Context, todo: Todo) {
        val at = todo.reminderAt ?: return
        if (at <= System.currentTimeMillis()) return
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = pending(context, todo.id, todo.title)
        // exact if allowed, inexact otherwise — a todo reminder a minute late is fine
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun cancel(context: Context, id: Long) {
        val am = context.getSystemService(AlarmManager::class.java)
        am.cancel(pending(context, id, ""))
    }

    private fun pending(context: Context, id: Long, title: String): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java)
            .putExtra("id", id)
            .putExtra("title", title)
        return PendingIntent.getBroadcast(
            context, id.toInt(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
