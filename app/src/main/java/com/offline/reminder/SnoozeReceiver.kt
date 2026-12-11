package com.offline.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.offline.reminder.data.ReminderDatabase
import kotlinx.coroutines.*

class SnoozeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra("reminder_id", -1)
        val pending = goAsync()
        CoroutineScope(SupervisorJob()).launch(Dispatchers.IO) {
            try {
                val dao = ReminderDatabase.get(context).reminderDao()
                val reminder = dao.getById(id) ?: return@launch
                val prefs = context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE)
                val limit = prefs.getInt("snooze_limit", -1)
                if (limit >= 0 && reminder.snoozeCount >= limit) {
                    AlarmPlaybackService.stop(context)
                    return@launch
                }
                val minutes = intent.getIntExtra("snooze_minutes", reminder.snoozeMinutes)
                val requestedUntil = intent.getLongExtra("snooze_until", -1L)
                val until = if (requestedUntil > System.currentTimeMillis()) requestedUntil else System.currentTimeMillis() + minutes.coerceIn(1, 525600) * 60_000L
                val count = reminder.snoozeCount + 1
                dao.snooze(id, until, count, System.currentTimeMillis())
                context.getSystemService(Context.NOTIFICATION_SERVICE)?.let { service ->
                    (service as android.app.NotificationManager).cancel(id.toInt())
                }
                AlarmPlaybackService.stop(context)
                ReminderScheduler.schedule(context, reminder.copy(snoozedUntil = until, snoozeCount = count))
            } finally { pending.finish() }
        }
    }
}
