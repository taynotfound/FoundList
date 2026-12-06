package de.taymaerz.foundlist.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import de.taymaerz.foundlist.data.TodoDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Alarms do not survive a reboot, a clock or timezone change can leave them pointing
 * at the wrong wall-clock time, an app update clears them on some OEM builds, and
 * Android 12+ can revoke exact-alarm access at any moment. All of those land here,
 * and all of them are fixed the same way: re-arm every future reminder.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val now = System.currentTimeMillis()
                TodoDatabase.get(context).todos().open().first()
                    .filter { !it.done && it.reminderAt != null && it.reminderAt!! > now }
                    .forEach { Reminders.schedule(context, it) }
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        /** SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED has no public constant. */
        const val EXACT_ALARM_GRANT_CHANGED =
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"

        val ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            EXACT_ALARM_GRANT_CHANGED,
        )
    }
}
