package com.offline.reminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.*
import androidx.core.app.NotificationCompat

class AlarmPlaybackService : Service() {
    private var ringtone: Ringtone? = null
    private var vibrator: Vibrator? = null
    private var stopRequested = false
    private var reminderId = -1L
    private var defaultSnoozeMinutes = 10

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopRequested = true
            stopSelf()
            return START_NOT_STICKY
        }
        reminderId = intent?.getLongExtra("reminder_id", -1L) ?: -1L
        defaultSnoozeMinutes = intent?.getIntExtra("snooze_minutes", 10) ?: 10
        val title = intent?.getStringExtra("title") ?: "Reminder"
        val description = intent?.getStringExtra("description") ?: ""
        val soundEnabled = intent?.getBooleanExtra("sound_enabled", true) ?: true
        val vibrationEnabled = intent?.getBooleanExtra("vibration_enabled", true) ?: true
        val selectedRingtone = intent?.getStringExtra("ringtone_uri")
            ?: getSharedPreferences("reminder_settings", Context.MODE_PRIVATE).getString("default_ringtone_uri", null)
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel("loud_alarm", "Loud alarms", NotificationManager.IMPORTANCE_HIGH)
        manager.createNotificationChannel(channel)
        val notification = NotificationCompat.Builder(this, "loud_alarm")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(description)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .build()
        startForeground(9001, notification)

        if (soundEnabled) {
            val selected = selectedRingtone?.let { uri ->
                try { RingtoneManager.getRingtone(this, Uri.parse(uri)) } catch (_: Exception) { null }
            }
            val fallback = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
            ringtone = (selected ?: fallback)?.also { it.play() }
        }
        if (vibrationEnabled) {
            vibrator = getSystemService(Vibrator::class.java)?.also { vibrator ->
                vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 300), 0))
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        ringtone?.stop()
        vibrator?.cancel()
        if (!stopRequested && reminderId >= 0) {
            sendBroadcast(Intent(this, SnoozeReceiver::class.java).apply {
                putExtra("reminder_id", reminderId)
                putExtra("snooze_minutes", defaultSnoozeMinutes)
            })
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.offline.reminder.action.STOP_ALARM"
        fun stop(context: Context) {
            context.startService(Intent(context, AlarmPlaybackService::class.java).setAction(ACTION_STOP))
        }
    }
}
