package com.offline.reminder

import android.os.Bundle
import android.os.Build
import android.app.NotificationManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.offline.reminder.data.ReminderDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import kotlin.math.roundToInt
import java.time.format.DateTimeFormatter

class AlarmActivity : ComponentActivity() {
    private var reminderId = -1L
    private var defaultSnoozeMinutes = 10
    private var actionHandled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        reminderId = intent.getLongExtra("reminder_id", -1)
        val id = reminderId
        val title = intent.getStringExtra("title") ?: "Reminder"
        val description = intent.getStringExtra("description") ?: ""
        defaultSnoozeMinutes = intent.getIntExtra("snooze_minutes", 10)
        val snoozeCount = intent.getIntExtra("snooze_count", 0)
        val snoozeLimit = intent.getIntExtra("snooze_limit", -1)
        val canSnooze = snoozeLimit < 0 || snoozeCount < snoozeLimit
        val showSnoozeInitially = intent.getBooleanExtra("show_snooze", false)
        val use24Hour = getSharedPreferences("reminder_settings", MODE_PRIVATE).getBoolean("24h", false)
        getSystemService(NotificationManager::class.java).cancel(id.toInt())
        setContent { OfflineReminderTheme { Surface(Modifier.fillMaxSize()) { AlarmScreen(title, description, use24Hour, canSnooze, showSnoozeInitially, onStop = {
            actionHandled = true
            CoroutineScope(SupervisorJob()).launch(Dispatchers.IO) {
                val dao = ReminderDatabase.get(this@AlarmActivity).reminderDao()
                val reminder = dao.getById(id)
                val now = System.currentTimeMillis()
                if (reminder?.recurrenceType == "NONE") {
                    dao.setCompleted(id, true, now, now)
                    ReminderScheduler.cancel(this@AlarmActivity, id)
                } else if (reminder != null) {
                    dao.completeOccurrence(id, now, now)
                }
            }
            AlarmPlaybackService.stop(this)
            finish()
        }, onSnooze = { minutes ->
            actionHandled = true
            sendBroadcast(android.content.Intent(this, SnoozeReceiver::class.java).apply {
                putExtra("reminder_id", id)
                putExtra("snooze_minutes", minutes)
            })
            AlarmPlaybackService.stop(this)
            finish()
        }, onSnoozeUntil = { until ->
            actionHandled = true
            sendBroadcast(android.content.Intent(this, SnoozeReceiver::class.java).apply {
                putExtra("reminder_id", id)
                putExtra("snooze_until", until)
            })
            AlarmPlaybackService.stop(this)
            finish()
        }) } } }
    }

    override fun onDestroy() {
        if (!actionHandled && !isChangingConfigurations && reminderId >= 0) {
            sendBroadcast(android.content.Intent(this, SnoozeReceiver::class.java).apply {
                putExtra("reminder_id", reminderId)
                putExtra("snooze_minutes", defaultSnoozeMinutes)
            })
        }
        super.onDestroy()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlarmScreen(title: String, description: String, use24Hour: Boolean, canSnooze: Boolean, showSnoozeInitially: Boolean, onStop: () -> Unit, onSnooze: (Int) -> Unit, onSnoozeUntil: (Long) -> Unit) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    var showSnooze by remember(showSnoozeInitially) { mutableStateOf(showSnoozeInitially) }
    val dragOffset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(Unit) { while (true) { now = LocalDateTime.now(); delay(1000) } }

    Box(Modifier.fillMaxSize()) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { }
        Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(48.dp))
            Text(now.format(DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm")), style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Bold)
            Text(now.format(DateTimeFormatter.ofPattern("EEEE, MMM d")), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(72.dp))
            Surface(Modifier.size(96.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.KeyboardArrowUp, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary) }
            }
            Spacer(Modifier.height(18.dp))
            Text("Swipe up to snooze", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(30.dp))
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            if (description.isNotBlank()) Spacer(Modifier.height(10.dp)); Text(description, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Surface(Modifier.fillMaxWidth().height(108.dp).offset { IntOffset(0, dragOffset.value.roundToInt()) }.pointerInput(Unit) {
                detectVerticalDragGestures(onDragEnd = {
                    scope.launch {
                        when {
                            dragOffset.value < -110f -> { haptic.performHapticFeedback(HapticFeedbackType.LongPress); if (canSnooze) showSnooze = true }
                            dragOffset.value > 110f -> { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onStop() }
                        }
                        dragOffset.animateTo(0f, spring())
                    }
                }, onVerticalDrag = { _, delta -> scope.launch { dragOffset.snapTo((dragOffset.value + delta).coerceIn(-220f, 220f)) } })
            }, shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(if (dragOffset.value < 0) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
                    Text(if (dragOffset.value < 0) "Release to snooze" else if (dragOffset.value > 0) "Release to stop" else "Swipe up to snooze · down to stop", style = MaterialTheme.typography.labelLarge)
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { showSnooze = true }, Modifier.weight(1f).height(52.dp), enabled = canSnooze) { Text(if (canSnooze) "Snooze" else "Snooze limit reached") }
                Button(onClick = onStop, Modifier.weight(1f).height(52.dp), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Stop") }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showSnooze) {
        ModalBottomSheet(onDismissRequest = { showSnooze = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            SnoozeSheet(use24Hour = use24Hour, onSnooze = { minutes -> showSnooze = false; onSnooze(minutes) }, onSnoozeUntil = { until -> showSnooze = false; onSnoozeUntil(until) }, onCancel = { showSnooze = false })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SnoozeSheet(use24Hour: Boolean, onSnooze: (Int) -> Unit, onSnoozeUntil: (Long) -> Unit, onCancel: () -> Unit) {
    var customMinutes by remember { mutableStateOf("15") }
    var snoozeAt by remember { mutableStateOf(LocalDateTime.now().plusMinutes(15)) }
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
        Text("Snooze reminder", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Choose when it should ring again.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(18.dp))
        val options = listOf(5 to "5 minutes", 10 to "10 minutes", 15 to "15 minutes", 30 to "30 minutes", 60 to "1 hour", 1440 to "1 day", 2880 to "2 days", 10080 to "1 week")
        options.chunked(2).forEach { row -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) { row.forEach { (minutes, label) -> OutlinedButton(onClick = { onSnooze(minutes) }, Modifier.weight(1f).height(52.dp)) { Text(label) } } } ; Spacer(Modifier.height(8.dp)) }
        Spacer(Modifier.height(8.dp)); OutlinedTextField(customMinutes, { customMinutes = it.filter(Char::isDigit).take(6) }, Modifier.fillMaxWidth(), label = { Text("Custom minutes") }, suffix = { Text("min") })
        Spacer(Modifier.height(8.dp)); OutlinedButton(onClick = { showDate = true }, Modifier.fillMaxWidth()) { Text("Choose exact date and time · " + snoozeAt.format(DateTimeFormatter.ofPattern(if (use24Hour) "MMM d, HH:mm" else "MMM d, h:mm a"))) }
        Spacer(Modifier.height(12.dp)); Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) { TextButton(onClick = onCancel, Modifier.weight(1f)) { Text("Cancel") }; Button(onClick = { customMinutes.toIntOrNull()?.coerceIn(1, 525600)?.let(onSnooze) }, Modifier.weight(1f), enabled = customMinutes.toIntOrNull()?.let { it > 0 } == true) { Text("Snooze") } }
        Spacer(Modifier.height(24.dp))
    }

    if (showDate) {
        val dateState = rememberDatePickerState(initialSelectedDateMillis = snoozeAt.toLocalDate().atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(onDismissRequest = { showDate = false }, confirmButton = { TextButton(onClick = { dateState.selectedDateMillis?.let { millis -> val selected = java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneOffset.UTC).toLocalDate(); snoozeAt = selected.atTime(snoozeAt.toLocalTime()); showTime = true }; showDate = false }) { Text("Next") } }) { DatePicker(state = dateState) }
    }
    if (showTime) {
        val timeState = rememberTimePickerState(initialHour = snoozeAt.hour, initialMinute = snoozeAt.minute, is24Hour = use24Hour)
        AlertDialog(onDismissRequest = { showTime = false }, confirmButton = { TextButton(onClick = { snoozeAt = snoozeAt.withHour(timeState.hour).withMinute(timeState.minute); showTime = false; onSnoozeUntil(snoozeAt.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()) }) { Text("Snooze at this time") } }, dismissButton = { TextButton(onClick = { showTime = false }) { Text("Cancel") } }, text = { TimePicker(state = timeState) })
    }
}
