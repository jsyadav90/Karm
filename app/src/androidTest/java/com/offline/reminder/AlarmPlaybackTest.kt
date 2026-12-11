package com.offline.reminder

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AlarmPlaybackTest {
    @Test
    fun foregroundAlarmStartsUnderDnd() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = context.getSystemService(NotificationManager::class.java)
        assertTrue("DND is not active", manager.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL)

        val intent = Intent(context, AlarmPlaybackService::class.java).apply {
            putExtra("reminder_id", 999L)
            putExtra("snooze_minutes", 10)
            putExtra("title", "DND Test")
            putExtra("description", "Sound and vibration test")
            putExtra("sound_enabled", true)
            putExtra("vibration_enabled", true)
        }
        context.startForegroundService(intent)
        Thread.sleep(1500)

        val activityManager = context.getSystemService(ActivityManager::class.java)
        val running = activityManager.getRunningServices(20).any { it.service.className == AlarmPlaybackService::class.java.name }
        assertTrue("Alarm foreground service is not running", running)

        Thread.sleep(10_000)
        AlarmPlaybackService.stop(context)
        Thread.sleep(500)
    }
}
