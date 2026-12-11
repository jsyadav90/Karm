package com.offline.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.offline.reminder.data.ReminderDatabase
import kotlinx.coroutines.*

class StopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra("reminder_id", -1)
        val pending = goAsync()
        CoroutineScope(SupervisorJob()).launch(Dispatchers.IO) {
            try {
                val dao = ReminderDatabase.get(context).reminderDao()
                val reminder = dao.getById(id) ?: return@launch
                val now = System.currentTimeMillis()
                if (reminder.recurrenceType == "NONE") {
                    dao.setCompleted(id, true, now, now)
                    ReminderScheduler.cancel(context, id)
                } else {
                    dao.completeOccurrence(id, now, now)
                }
                context.getSystemService(Context.NOTIFICATION_SERVICE)?.let { service ->
                    (service as android.app.NotificationManager).cancel(id.toInt())
                }
                AlarmPlaybackService.stop(context)
            } finally { pending.finish() }
        }
    }
}
