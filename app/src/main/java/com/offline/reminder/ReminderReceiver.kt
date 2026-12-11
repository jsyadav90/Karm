package com.offline.reminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.offline.reminder.data.ReminderDatabase
import kotlinx.coroutines.*

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra("reminder_id", -1)
        if (id < 0) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob()).launch(Dispatchers.IO) {
            try {
                val reminder = ReminderDatabase.get(context).reminderDao().getById(id) ?: return@launch
                if (!reminder.active || reminder.completed) return@launch

                val trigger = reminder.snoozedUntil ?: reminder.scheduledAt
                if (trigger > System.currentTimeMillis()) {
                    ReminderScheduler.schedule(context, reminder)
                    return@launch
                }

                val channelId = "reminder_notifications"
                val manager = context.getSystemService(NotificationManager::class.java)
                val channel = NotificationChannel(channelId, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Reminder notifications"
                    enableVibration(reminder.vibrationEnabled)
                }
                manager.createNotificationChannel(channel)

                val alarmActivityIntent = Intent(context, AlarmActivity::class.java).apply {
                    putExtra("reminder_id", id)
                    putExtra("title", reminder.title)
                    putExtra("description", reminder.description)
                    putExtra("snooze_minutes", reminder.snoozeMinutes)
                    putExtra("snooze_count", reminder.snoozeCount)
                    putExtra("snooze_limit", context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE).getInt("snooze_limit", -1))
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                val openPending = PendingIntent.getActivity(context, id.toInt() + 200000, alarmActivityIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

                val snoozeIntent = Intent(context, SnoozeReceiver::class.java).apply { putExtra("reminder_id", id) }
                val snoozePending = PendingIntent.getBroadcast(context, id.toInt() + 100000, snoozeIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

                val snoozeActionIntent = Intent(context, AlarmActivity::class.java).apply {
                    putExtras(alarmActivityIntent)
                    putExtra("show_snooze", true)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                val snoozeActionPending = PendingIntent.getActivity(context, id.toInt() + 500000, snoozeActionIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

                val stopIntent = Intent(context, StopReceiver::class.java).apply { putExtra("reminder_id", id) }
                val stopPending = PendingIntent.getBroadcast(context, id.toInt() + 400000, stopIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

                val isLoudAlarm = reminder.alarmType == "LOUD_ALARM"
                val fullScreenAllowed = android.os.Build.VERSION.SDK_INT < 34 || manager.canUseFullScreenIntent()
                val fullScreenPending = PendingIntent.getActivity(context, id.toInt() + 300000, alarmActivityIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

                val notificationBuilder = NotificationCompat.Builder(context, channelId)
                    .setSmallIcon(android.R.drawable.ic_popup_reminder)
                    .setContentTitle(reminder.title)
                    .setContentText(reminder.description.ifBlank { "Reminder is due" })
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setOnlyAlertOnce(true)
                    .setContentIntent(openPending)
                    .setAutoCancel(!isLoudAlarm)
                    .setOngoing(isLoudAlarm)
                    .setCategory(if (isLoudAlarm) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER)
                    .setDeleteIntent(snoozePending)
                    .addAction(android.R.drawable.ic_media_pause, "Snooze", snoozeActionPending)
                    .addAction(android.R.drawable.ic_delete, "Stop", stopPending)

                if (isLoudAlarm && fullScreenAllowed) notificationBuilder.setFullScreenIntent(fullScreenPending, true)
                val notification = notificationBuilder.build()

                if (reminder.notificationEnabled) manager.notify(id.toInt(), notification)

                if (isLoudAlarm) {
                    val alarmIntent = Intent(context, AlarmPlaybackService::class.java).apply {
                        putExtra("reminder_id", id)
                        putExtra("snooze_minutes", reminder.snoozeMinutes)
                        putExtra("title", reminder.title)
                        putExtra("description", reminder.description)
                        putExtra("sound_enabled", reminder.soundEnabled)
                        putExtra("vibration_enabled", reminder.vibrationEnabled)
                        putExtra("ringtone_uri", reminder.ringtoneUri)
                    }
                    context.startForegroundService(alarmIntent)
                    if (!fullScreenAllowed && android.os.Build.VERSION.SDK_INT < 34) context.startActivity(alarmActivityIntent)
                }

                val next = RecurrenceEngine.nextOccurrence(reminder, reminder.scheduledAt)
                if (next != null) {
                    val updated = reminder.copy(scheduledAt = next, occurrenceCount = reminder.occurrenceCount + 1, snoozedUntil = null, snoozeCount = 0)
                    ReminderDatabase.get(context).reminderDao().update(updated)
                    ReminderScheduler.schedule(context, updated)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
