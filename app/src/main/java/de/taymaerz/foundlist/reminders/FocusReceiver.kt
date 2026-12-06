package de.taymaerz.foundlist.reminders

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import de.taymaerz.foundlist.R
import de.taymaerz.foundlist.util.Focus

/** Fires when a focus timer reaches zero, whether or not the app is open. */
class FocusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Focus.finish(context)
        if (!Reminders.canNotify(context)) return
        Reminders.ensureChannel(context)
        val notif = NotificationCompat.Builder(context, Reminders.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Focus time done ✨")
            .setContentText("Nice work. Come back when you're ready.")
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java)
            .notify(FOCUS_NOTIFICATION_ID, notif)
    }

    private companion object {
        const val FOCUS_NOTIFICATION_ID = 4242
    }
}
