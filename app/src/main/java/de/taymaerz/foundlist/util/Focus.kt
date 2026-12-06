package de.taymaerz.foundlist.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import de.taymaerz.foundlist.reminders.FocusReceiver

/**
 * A focus countdown stored as a deadline, not as a ticking counter: it survives
 * rotation, leaving the editor and process death, and an alarm still tells you
 * when it's over.
 */
object Focus {
    private const val KEY_UNTIL = "focusUntil"
    private const val REQUEST_CODE = 4242

    private fun prefs(context: Context) = context.getSharedPreferences("focus", Context.MODE_PRIVATE)

    fun start(context: Context, minutes: Int) {
        val until = System.currentTimeMillis() + minutes * 60_000L
        prefs(context).edit().putLong(KEY_UNTIL, until).apply()
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = pending(context)
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, until, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, until, pi)
        }
    }

    fun stop(context: Context) {
        prefs(context).edit().putLong(KEY_UNTIL, 0L).apply()
        context.getSystemService(AlarmManager::class.java).cancel(pending(context))
    }

    /** Called by the receiver once the alarm fires. */
    fun finish(context: Context) {
        prefs(context).edit().putLong(KEY_UNTIL, 0L).apply()
    }

    /** Seconds left; 0 when nothing is running or it already ended. */
    fun remainingSeconds(context: Context): Int {
        val until = prefs(context).getLong(KEY_UNTIL, 0L)
        if (until <= 0L) return 0
        return ((until - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
    }

    private fun pending(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context, REQUEST_CODE,
            Intent(context, FocusReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}
