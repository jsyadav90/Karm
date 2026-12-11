package com.offline.reminder

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Paint
import android.graphics.Typeface
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.offline.reminder.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

@Suppress("DEPRECATION")
private fun Intent.pickedRingtoneUri(): Uri? = if (Build.VERSION.SDK_INT >= 33) {
    getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
} else {
    getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
}

object AppPreferencesState {
    val darkMode = mutableStateOf(false)
    val use24Hour = mutableStateOf(false)
}

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("reminder_settings", Context.MODE_PRIVATE)
        AppPreferencesState.darkMode.value = prefs.getBoolean("dark", false)
        AppPreferencesState.use24Hour.value = prefs.getBoolean("24h", false)
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { OfflineReminderTheme { AppContent() } }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch(Dispatchers.IO) {
            ReminderDatabase.get(this@MainActivity).reminderDao().getActive().forEach { reminder ->
                ReminderScheduler.schedule(this@MainActivity, reminder)
            }
        }
    }
}

class ReminderViewModel(context: Context) : ViewModel() {
    private val repository = ReminderRepository(ReminderDatabase.get(context).reminderDao())
    val reminders = repository.observeAll()
    val searchQuery = MutableStateFlow("")

    fun save(reminder: ReminderEntity, context: Context) = viewModelScope.launch {
        val exactAllowed = ReminderScheduler.ensureExactAlarmPermission(context)
        repository.save(reminder)
        if (exactAllowed) ReminderScheduler.schedule(context, reminder)
    }
    fun update(reminder: ReminderEntity, context: Context) = viewModelScope.launch {
        val exactAllowed = ReminderScheduler.ensureExactAlarmPermission(context)
        ReminderScheduler.cancel(context, reminder.id)
        repository.update(reminder)
        if (exactAllowed) ReminderScheduler.schedule(context, reminder)
    }
    fun delete(reminder: ReminderEntity, context: Context) = viewModelScope.launch {
        ReminderScheduler.cancel(context, reminder.id)
        repository.delete(reminder)
    }
    fun complete(reminder: ReminderEntity, context: Context) = viewModelScope.launch {
        if (reminder.recurrenceType != "NONE") {
            repository.completeOccurrence(reminder.id)
        } else {
            repository.complete(reminder.id, !reminder.completed)
            if (!reminder.completed) ReminderScheduler.cancel(context, reminder.id)
            else ReminderScheduler.schedule(context, reminder)
        }
    }
    fun pause(reminder: ReminderEntity) = viewModelScope.launch { repository.pause(reminder.id, !reminder.active) }
}

@Composable
fun OfflineReminderTheme(content: @Composable () -> Unit) {
    val darkPreference = AppPreferencesState.darkMode.value
    val colorScheme = if (darkPreference) darkColorScheme(
        primary = androidx.compose.ui.graphics.Color(0xFF8ED8B0),
        onPrimary = androidx.compose.ui.graphics.Color(0xFF00391D),
        primaryContainer = androidx.compose.ui.graphics.Color(0xFF0B5131),
        secondary = androidx.compose.ui.graphics.Color(0xFFF4B860),
        tertiary = androidx.compose.ui.graphics.Color(0xFF83B9F4),
        surface = androidx.compose.ui.graphics.Color(0xFF121712),
        surfaceVariant = androidx.compose.ui.graphics.Color(0xFF313B33)
    ) else lightColorScheme(
        primary = androidx.compose.ui.graphics.Color(0xFF2C6E49),
        onPrimary = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
        primaryContainer = androidx.compose.ui.graphics.Color(0xFFD7F2DF),
        secondary = androidx.compose.ui.graphics.Color(0xFFB26A00),
        secondaryContainer = androidx.compose.ui.graphics.Color(0xFFFFE2B5),
        tertiary = androidx.compose.ui.graphics.Color(0xFF2F67A5),
        tertiaryContainer = androidx.compose.ui.graphics.Color(0xFFD7E8FF),
        surface = androidx.compose.ui.graphics.Color(0xFFF8FBF8),
        surfaceVariant = androidx.compose.ui.graphics.Color(0xFFE2E8E2)
    )
    MaterialTheme(colorScheme = colorScheme, typography = Typography(), shapes = Shapes(extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(6.dp), small = androidx.compose.foundation.shape.RoundedCornerShape(8.dp), medium = androidx.compose.foundation.shape.RoundedCornerShape(12.dp), large = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)), content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppContent(vm: ReminderViewModel? = null) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val viewModel = vm ?: viewModel(factory = object : androidx.lifecycle.ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T = modelClass.cast(ReminderViewModel(context.applicationContext as android.app.Application)) as T
    })
    val reminders by viewModel.reminders.collectAsState(initial = emptyList())
    var destination by remember { mutableStateOf("Home") }
    var editReminder by remember { mutableStateOf<ReminderEntity?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<ReminderEntity?>(null) }
    var actionTarget by remember { mutableStateOf<ReminderEntity?>(null) }
    var categoryFilter by remember { mutableStateOf("All") }
    var editorDate by remember { mutableStateOf<LocalDate?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = { TopAppBar(title = { Text(if (destination == "Home") stringResource(R.string.app_name) else destination) }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface), navigationIcon = {
            if (destination != "Home") IconButton(onClick = { destination = "Home" }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        }, actions = {
            IconButton(onClick = { destination = "Search" }) { Icon(Icons.Default.Search, "Search") }
            IconButton(onClick = { destination = "Settings" }) { Icon(Icons.Default.Settings, "Settings") }
        }) },
        bottomBar = { NavigationBar(containerColor = MaterialTheme.colorScheme.surface) { listOf("Home", "Calendar", "All", "Settings").forEach { item -> NavigationBarItem(selected = destination == item, onClick = { destination = item }, colors = NavigationBarItemDefaults.colors(selectedIconColor = MaterialTheme.colorScheme.primary, selectedTextColor = MaterialTheme.colorScheme.primary, indicatorColor = MaterialTheme.colorScheme.primaryContainer), icon = { Icon(when (item) { "Home" -> Icons.Default.Home; "Calendar" -> Icons.Default.CalendarMonth; "All" -> Icons.Default.Menu; else -> Icons.Default.Settings }, item) }, label = { Text(item) }) } } },
        floatingActionButton = { if (destination != "Settings") FloatingActionButton(onClick = { editReminder = null; editorDate = null; showEditor = true }) { Icon(Icons.Default.Add, "Add reminder") } }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (destination) {
                "Home" -> HomeScreen(reminders, onEdit = { editReminder = it; showEditor = true }, onDelete = { deleteTarget = it }, onOpenCategory = { categoryFilter = it; destination = "All" }, onLongPress = { actionTarget = it })
                "Calendar" -> CalendarScreen(reminders, onEdit = { editReminder = it; editorDate = null; showEditor = true }, onDelete = { deleteTarget = it }, onAdd = { date -> editReminder = null; editorDate = date; showEditor = true })
                "All" -> ReminderList(reminders, "All", viewModel, context, initialFilter = categoryFilter)
                "Search" -> SearchScreen(reminders, onEdit = { editReminder = it; showEditor = true }, onDelete = { deleteTarget = it })
                "Settings" -> SettingsScreen(context)
            }
        }
    }

    if (showEditor) AddEditReminderDialog(reminder = editReminder, initialDate = editorDate, onDismiss = { showEditor = false }, onSave = { saved ->
        if (editReminder == null) viewModel.save(saved, context) else viewModel.update(saved, context)
        showEditor = false
    })

    deleteTarget?.let { target -> AlertDialog(onDismissRequest = { deleteTarget = null }, title = { Text("Delete reminder?") }, text = { Text("This permanently removes ${target.title}.") }, confirmButton = { TextButton(onClick = { viewModel.delete(target, context); deleteTarget = null }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }) }

    actionTarget?.let { target -> AlertDialog(onDismissRequest = { actionTarget = null }, title = { Text(target.title) }, text = { Text("Choose an action for this reminder.") }, confirmButton = { TextButton(onClick = { viewModel.complete(target, context); actionTarget = null }) { Text("Mark complete") } }, dismissButton = { TextButton(onClick = { viewModel.delete(target, context); actionTarget = null }) { Text("Delete") } }) }
}

@Composable
fun SummaryCard(title: String, count: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val container = when (title) { "Today" -> MaterialTheme.colorScheme.primaryContainer; "Overdue" -> MaterialTheme.colorScheme.errorContainer; "Upcoming" -> MaterialTheme.colorScheme.tertiaryContainer; else -> MaterialTheme.colorScheme.secondaryContainer }
    ElevatedCard(onClick = onClick, modifier = modifier.padding(4.dp).height(92.dp), colors = CardDefaults.elevatedCardColors(containerColor = container), elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)) {
        Column(Modifier.padding(14.dp)) { Text(title, style = MaterialTheme.typography.labelLarge); Spacer(Modifier.height(8.dp)); Text(count.toString(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
    }
}

@Composable
fun HomeScreen(reminders: List<ReminderEntity>, onEdit: (ReminderEntity) -> Unit, onDelete: (ReminderEntity) -> Unit, onOpenCategory: (String) -> Unit, onLongPress: (ReminderEntity) -> Unit) {
    val now = System.currentTimeMillis()
    val zone = ZoneId.systemDefault()
    val todayStart = LocalDate.now().atStartOfDay(zone).toInstant().toEpochMilli()
    val tomorrowStart = LocalDate.now().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val dayAfterTomorrowStart = LocalDate.now().plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
    val today = reminders.filter { it.scheduledAt in todayStart until tomorrowStart && it.scheduledAt >= now && !it.completed }
    val tomorrow = reminders.filter { it.scheduledAt in tomorrowStart until dayAfterTomorrowStart && !it.completed }
    val overdue = reminders.filter { (it.scheduledAt < now || it.dueAt?.let { due -> due < now } == true) && !it.completed }
    val completed = reminders.count { it.completed || it.completedOccurrenceCount > 0 }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        item {
            Text(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMMM d")), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                SummaryCard("Today", today.size, Modifier.weight(1f)) { onOpenCategory("Today") }; SummaryCard("Overdue", overdue.size, Modifier.weight(1f)) { onOpenCategory("Overdue") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                SummaryCard("Upcoming", reminders.count { it.scheduledAt >= dayAfterTomorrowStart && !it.completed }, Modifier.weight(1f)) { onOpenCategory("Upcoming") }; SummaryCard("Completed", completed, Modifier.weight(1f)) { onOpenCategory("Completed") }
            }
            Spacer(Modifier.height(16.dp))
        }
        item { Text("Today", style = MaterialTheme.typography.titleLarge); Spacer(Modifier.height(8.dp)) }
        if (today.isEmpty()) item { EmptyState("No upcoming reminders today") } else items(today) { ReminderRow(it, onEdit, onDelete, showDeleteIcon = false, onLongPress = onLongPress) }
        item { Spacer(Modifier.height(16.dp)); Text("Tomorrow", style = MaterialTheme.typography.titleLarge); Spacer(Modifier.height(8.dp)) }
        if (tomorrow.isEmpty()) item { EmptyState("No reminders tomorrow") } else items(tomorrow) { ReminderRow(it, onEdit, onDelete, showDeleteIcon = false, onLongPress = onLongPress) }
        item { Spacer(Modifier.height(16.dp)); Text("Overdue", style = MaterialTheme.typography.titleLarge); Spacer(Modifier.height(8.dp)) }
        if (overdue.isEmpty()) item { EmptyState("Nothing overdue") } else items(overdue) { ReminderRow(it, onEdit, onDelete, showDeleteIcon = false, onLongPress = onLongPress) }
    }
}

@Composable
fun EmptyState(text: String) { Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) { Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant) } }

@Composable
fun ReminderRow(reminder: ReminderEntity, onEdit: (ReminderEntity) -> Unit, onDelete: (ReminderEntity) -> Unit, showDeleteIcon: Boolean = true, onLongPress: ((ReminderEntity) -> Unit)? = null) {
    ElevatedCard(Modifier.fillMaxWidth().padding(vertical = 4.dp).combinedClickable(onClick = { onEdit(reminder) }, onLongClick = { onLongPress?.invoke(reminder) })) {
        Column(Modifier.padding(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(reminder.title, fontWeight = FontWeight.SemiBold); if (reminder.description.isNotBlank()) Text(reminder.description, maxLines = 2) }
                if (reminder.completed || reminder.completedOccurrenceCount > 0) Icon(Icons.Default.CheckCircle, "Completed", tint = MaterialTheme.colorScheme.primary)
                if (showDeleteIcon) IconButton(onClick = { onDelete(reminder) }) { Icon(Icons.Default.Delete, "Delete") }
            }
            val date = Instant.ofEpochMilli(reminder.scheduledAt).atZone(ZoneId.systemDefault())
            Text("Original: " + date.format(DateTimeFormatter.ofPattern("MMM d, yyyy - h:mm a")), style = MaterialTheme.typography.labelLarge)
            reminder.snoozedUntil?.let { until -> Text("Next alarm: " + Instant.ofEpochMilli(until).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d, yyyy - h:mm a")), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
            reminder.dueAt?.let { due -> Text("Due: " + Instant.ofEpochMilli(due).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d, yyyy - h:mm a")), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error) }
            if (reminder.recurrenceType != "NONE") Text("Repeats: ${reminder.recurrenceType.lowercase()}", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
fun ReminderList(reminders: List<ReminderEntity>, title: String, vm: ReminderViewModel, context: Context, initialFilter: String = "All") {
    var deleteTarget by remember { mutableStateOf<ReminderEntity?>(null) }
    var filter by remember(initialFilter) { mutableStateOf(initialFilter) }
    val now = System.currentTimeMillis()
    val zone = ZoneId.systemDefault()
    val todayStart = LocalDate.now().atStartOfDay(zone).toInstant().toEpochMilli()
    val tomorrowStart = LocalDate.now().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val filtered = remember(reminders, filter, now) {
        reminders.filter { reminder ->
            when (filter) {
                "Upcoming" -> reminder.scheduledAt > now && !reminder.completed
                "Today" -> reminder.scheduledAt in todayStart until tomorrowStart && !reminder.completed
                "Overdue" -> (reminder.scheduledAt < now || reminder.dueAt?.let { it < now } == true) && !reminder.completed
                "Completed" -> reminder.completed || reminder.completedOccurrenceCount > 0
                "Recurring" -> reminder.recurrenceType != "NONE"
                else -> true
            }
        }.sortedWith(compareBy<ReminderEntity> {
            when {
                it.completed || it.completedOccurrenceCount > 0 -> 3
                it.snoozedUntil?.let { until -> until > now } == true -> 2
                it.scheduledAt <= now -> 0
                else -> 1
            }
        }.thenBy { it.snoozedUntil ?: it.scheduledAt })
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        item { Text(title, style = MaterialTheme.typography.titleLarge); Spacer(Modifier.height(8.dp)) }
        item { LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("All", "Upcoming", "Today", "Overdue", "Completed", "Recurring").forEach { option -> item { FilterChip(selected = filter == option, onClick = { filter = option }, label = { Text(option) }) } } }; Spacer(Modifier.height(10.dp)) }
        if (filtered.isEmpty()) item { EmptyState("No reminders in this category") }
        items(filtered, key = { it.id }) { reminder ->
            ElevatedCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { ReminderRowContent(reminder) }
                    IconButton(onClick = { vm.complete(reminder, context) }) { Icon(if (reminder.completed) Icons.Default.Refresh else Icons.Default.Check, "Toggle completed") }
                    IconButton(onClick = { deleteTarget = reminder }) { Icon(Icons.Default.Delete, "Delete") }
                    IconButton(onClick = { vm.pause(reminder) }) { Icon(if (reminder.active) Icons.Default.Pause else Icons.Default.PlayArrow, "Pause or resume") }
                }
            }
        }
    }
    deleteTarget?.let { target -> AlertDialog(onDismissRequest = { deleteTarget = null }, title = { Text("Delete reminder?") }, text = { Text("This permanently removes ${target.title}.") }, confirmButton = { TextButton(onClick = { vm.delete(target, context); deleteTarget = null }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }) }
}

@Composable
fun ReminderRowContent(reminder: ReminderEntity) {
    Column(Modifier.padding(4.dp)) {
        Text(reminder.title, fontWeight = FontWeight.SemiBold)
        if (reminder.description.isNotBlank()) Text(reminder.description, maxLines = 2)
        Text("Original: " + Instant.ofEpochMilli(reminder.scheduledAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d, yyyy - h:mm a")), style = MaterialTheme.typography.labelLarge)
        reminder.snoozedUntil?.let { until -> Text("Next alarm: " + Instant.ofEpochMilli(until).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d, yyyy - h:mm a")), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
        reminder.dueAt?.let { due -> Text("Due: " + Instant.ofEpochMilli(due).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d, yyyy - h:mm a")), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
fun SearchScreen(reminders: List<ReminderEntity>, onEdit: (ReminderEntity) -> Unit, onDelete: (ReminderEntity) -> Unit) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, reminders) { reminders.filter { it.title.contains(query, true) || it.description.contains(query, true) } }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Search title or description") }, leadingIcon = { Icon(Icons.Default.Search, null) })
        Spacer(Modifier.height(12.dp))
        LazyColumn { if (filtered.isEmpty()) item { EmptyState("No matching reminders") } else items(filtered) { ReminderRow(it, onEdit, onDelete) } }
    }
}

@Composable
fun CalendarScreen(reminders: List<ReminderEntity>, onEdit: (ReminderEntity) -> Unit, onDelete: (ReminderEntity) -> Unit, onAdd: (LocalDate) -> Unit) {
    var month by remember { mutableStateOf(YearMonth.now()) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    val zone = ZoneId.systemDefault()
    val monthStart = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val monthEnd = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val occurrenceCounts = remember(reminders, month) {
        reminders.flatMap { reminder -> RecurrenceEngine.occurrencesInRange(reminder, monthStart, monthEnd) }
            .groupingBy { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }.eachCount()
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.Default.ChevronLeft, "Previous month") }
            Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = { month = month.plusMonths(1) }) { Icon(Icons.Default.ChevronRight, "Next month") }
        }
        val first = month.atDay(1)
        val startOffset = (first.dayOfWeek.value % 7)
        val days = month.lengthOfMonth()
        Column {
            listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat").forEach { }
            for (row in 0 until 6) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    for (col in 0 until 7) {
                        val index = row * 7 + col - startOffset + 1
                        if (index in 1..days) {
                            val date = month.atDay(index)
                            val count = occurrenceCounts[date] ?: 0
                            TextButton(onClick = { selectedDate = date }, Modifier.width(46.dp).height(46.dp), colors = ButtonDefaults.textButtonColors(containerColor = if (selectedDate == date) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(index.toString()); if (count > 0) Text(count.toString(), style = MaterialTheme.typography.labelSmall) }
                            }
                        } else Spacer(Modifier.width(46.dp).height(46.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp)); Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(selectedDate.toString(), style = MaterialTheme.typography.titleMedium); Spacer(Modifier.weight(1f)); TextButton(onClick = { onAdd(selectedDate) }) { Text("Add") } }
        val dayStart = selectedDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = selectedDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val selected = reminders.filter { RecurrenceEngine.occurrencesInRange(it, dayStart, dayEnd).isNotEmpty() }
        if (selected.isEmpty()) EmptyState("No reminders for this date") else LazyColumn { items(selected) { ReminderRow(it, onEdit, onDelete) } }
    }
}

@Composable
fun SettingsScreen(context: Context) {
    val prefs = remember { context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE) }
    var dark by remember { mutableStateOf(prefs.getBoolean("dark", false)) }
    var twentyFour by remember { mutableStateOf(prefs.getBoolean("24h", false)) }
    var vibration by remember { mutableStateOf(prefs.getBoolean("vibration", true)) }
    var snoozeUnit by remember { mutableStateOf(prefs.getString("snooze_unit", "MINUTES") ?: "MINUTES") }
    var snoozeValue by remember { mutableStateOf(prefs.getInt("snooze", 10).let { minutes -> when (prefs.getString("snooze_unit", "MINUTES")) { "HOURS" -> minutes / 60; "DAYS" -> minutes / 1440; else -> minutes } }.toString()) }
    var snoozeLimit by remember { mutableIntStateOf(prefs.getInt("snooze_limit", -1)) }
    var cleanupValue by remember { mutableStateOf(prefs.getInt("cleanup_value", 30).toString()) }
    var cleanupUnit by remember { mutableStateOf(prefs.getString("cleanup_unit", "DAYS") ?: "DAYS") }
    var showClearDataDialog by remember { mutableStateOf(false) }
    var defaultRingtoneUri by remember { mutableStateOf(prefs.getString("default_ringtone_uri", null)) }

    val ringtonePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            defaultRingtoneUri = result.data?.pickedRingtoneUri()?.toString()
            prefs.edit().putString("default_ringtone_uri", defaultRingtoneUri).apply()
        }
    }
    val ringtoneName = remember(defaultRingtoneUri) {
        defaultRingtoneUri?.let { uri -> try { RingtoneManager.getRingtone(context, Uri.parse(uri))?.getTitle(context) } catch (_: Exception) { null } } ?: "System default alarm"
    }

    fun saveDefaultSnooze(valueText: String = snoozeValue, unit: String = snoozeUnit) {
        val value = valueText.toIntOrNull()?.coerceIn(1, 365) ?: 10
        val minutes = when (unit) { "HOURS" -> value * 60; "DAYS" -> value * 1440; else -> value }
        prefs.edit().putInt("snooze", minutes).putString("snooze_unit", unit).apply()
    }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) }
        item { SettingsCard("Appearance") { SettingsToggle("Dark mode", dark) { dark = it; prefs.edit().putBoolean("dark", it).apply(); AppPreferencesState.darkMode.value = it }; SettingsToggle("24-hour time", twentyFour) { twentyFour = it; prefs.edit().putBoolean("24h", it).apply(); AppPreferencesState.use24Hour.value = it }; SettingsToggle("Vibration", vibration) { vibration = it; prefs.edit().putBoolean("vibration", it).apply() } } }
        item { SettingsCard("Default snooze") {
            Text("Use this when a reminder is snoozed without a custom duration.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp)); Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(snoozeValue, { val value = it.filter(Char::isDigit).take(3); snoozeValue = value; saveDefaultSnooze(value, snoozeUnit) }, Modifier.weight(1f), label = { Text("Duration") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("MINUTES", "HOURS", "DAYS").forEach { unit -> FilterChip(selected = snoozeUnit == unit, onClick = { snoozeUnit = unit; saveDefaultSnooze(snoozeValue, unit) }, label = { Text(unit.lowercase().replaceFirstChar { it.uppercase() }) }) } }
            }
        } }
        item { SettingsCard("Snooze limit") {
            Text("Maximum snoozes allowed for one reminder occurrence.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp)); Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(1 to "1", 2 to "2", 3 to "3", 5 to "5", -1 to "Unlimited").forEach { (limit, label) -> FilterChip(selected = snoozeLimit == limit, onClick = { snoozeLimit = limit; prefs.edit().putInt("snooze_limit", limit).apply() }, label = { Text(label) }) } }
        } }
        item { SettingsCard("Default ringtone") {
            Text("Used by all reminders unless a specific reminder overrides it.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp)); OutlinedButton(onClick = {
                val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply { putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM); putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true); putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true); defaultRingtoneUri?.let { putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(it)) } }
                ringtonePicker.launch(intent)
            }, Modifier.fillMaxWidth()) { Text("$ringtoneName") }
            if (defaultRingtoneUri != null) TextButton(onClick = { defaultRingtoneUri = null; prefs.edit().remove("default_ringtone_uri").apply() }) { Text("Use system default") }
        } }
        item { SettingsCard("Auto-delete completed reminders") {
            Text("Completed reminders older than this period will be removed from device storage.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp)); Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(cleanupValue, { value -> cleanupValue = value.filter(Char::isDigit).take(3); prefs.edit().putInt("cleanup_value", cleanupValue.toIntOrNull()?.coerceIn(1, 365) ?: 30).apply(); CleanupWorker.schedule(context); CleanupWorker.runNow(context) }, Modifier.weight(1f), label = { Text("Duration") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("DAYS", "MONTHS", "YEARS").forEach { unit -> FilterChip(selected = cleanupUnit == unit, onClick = { cleanupUnit = unit; prefs.edit().putString("cleanup_unit", unit).apply(); CleanupWorker.schedule(context); CleanupWorker.runNow(context) }, label = { Text(unit.lowercase().replaceFirstChar { it.uppercase() }) }) } }
            }
        } }
        item { SettingsCard("App data") {
            Text("Permanently remove reminders, settings, cache, and local app files.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp)); OutlinedButton(onClick = { showClearDataDialog = true }, Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Clear all app data") }
        } }
        item { SettingsCard("Alarm permission") {
            val alarmManager = context.getSystemService(AlarmManager::class.java)
            val exact = Build.VERSION.SDK_INT < 31 || alarmManager.canScheduleExactAlarms()
            Text(if (exact) "Exact alarms are available" else "Exact alarm access is disabled. Open system settings to enable it.", style = MaterialTheme.typography.bodyMedium)
            if (!exact) TextButton(onClick = { context.startActivity(Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }) }) { Text("Open exact alarm settings") }
            if (Build.VERSION.SDK_INT >= 34) {
                val manager = context.getSystemService(NotificationManager::class.java)
                val fullScreenAllowed = manager.canUseFullScreenIntent()
                Spacer(Modifier.height(8.dp)); Text(if (fullScreenAllowed) "Full-screen alarm access is available" else "Full-screen alarm access is disabled. The app will use a foreground alarm screen when permitted.", style = MaterialTheme.typography.bodyMedium)
                if (!fullScreenAllowed) TextButton(onClick = { context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).setData(Uri.parse("package:${context.packageName}")).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }) }) { Text("Open full-screen alarm settings") }
            }
        } }
    }

    if (showClearDataDialog) {
        AlertDialog(onDismissRequest = { showClearDataDialog = false }, title = { Text("Clear all app data?") }, text = { Text("This permanently deletes all reminders, settings, and local files. It cannot be undone.") }, confirmButton = { TextButton(onClick = {
            ReminderDatabase.clearAll(context)
            AppPreferencesState.darkMode.value = false
            AppPreferencesState.use24Hour.value = false
            showClearDataDialog = false
        }) { Text("Clear data") } }, dismissButton = { TextButton(onClick = { showClearDataDialog = false }) { Text("Cancel") } })
    }
}

@Composable
fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)) {
        Column(Modifier.padding(16.dp)) { Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold); Spacer(Modifier.height(8.dp)); content() }
    }
}

@Composable
fun SettingsToggle(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) { Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) { Text(label); Switch(checked = checked, onCheckedChange = onChecked, modifier = Modifier.semantics { contentDescription = label }) } }

private fun formatManualTime(hour: Int, minute: Int, use24Hour: Boolean): String = if (use24Hour) {
    String.format(Locale.US, "%02d:%02d", hour, minute)
} else {
    LocalTime.of(hour, minute).format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))
}

internal fun isFutureSchedule(scheduledAt: Long, now: Long = System.currentTimeMillis()) = scheduledAt > now

internal fun parseManualTime(text: String, use24Hour: Boolean): Pair<Int, Int>? {
    val clean = text.trim().uppercase(Locale.US)
    return if (use24Hour) {
        Regex("^(\\d{1,2}):(\\d{2})$").matchEntire(clean)?.let {
            val hour = it.groupValues[1].toIntOrNull() ?: return null
            val minute = it.groupValues[2].toIntOrNull() ?: return null
            if (hour in 0..23 && minute in 0..59) hour to minute else null
        }
    } else {
        Regex("^(\\d{1,2}):(\\d{2})\\s*(AM|PM)$").matchEntire(clean)?.let {
            val value = it.groupValues[1].toIntOrNull() ?: return null
            val minute = it.groupValues[2].toIntOrNull() ?: return null
            val isPm = it.groupValues[3] == "PM"
            if (value in 1..12 && minute in 0..59) {
                val hour = (value % 12) + if (isPm) 12 else 0
                hour to minute
            } else null
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClockDial(timeState: TimePickerState, use24Hour: Boolean, mode: String, period: String, onPeriodChange: (String) -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val surface = MaterialTheme.colorScheme.surface
    Canvas(Modifier.fillMaxWidth().height(280.dp).pointerInput(mode, use24Hour, timeState.hour, timeState.minute) {
        detectTapGestures { offset ->
            val centerX = size.width / 2f
            val centerY = size.height / 2f
            val angle = ((atan2(offset.y - centerY, offset.x - centerX) * 180f / PI.toFloat()) + 90f + 360f) % 360f
            if (mode == "HOUR") {
                val selected = (round(angle / if (use24Hour) 15f else 30f).toInt()) % (if (use24Hour) 24 else 12)
                timeState.hour = if (use24Hour) selected else (selected % 12) + if (period == "PM") 12 else 0
            } else {
                timeState.minute = (round(angle / 6f).toInt()) % 60
            }
        }
    }) {
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        val radius = size.minDimension / 2f - 26.dp.toPx()
        drawCircle(color = surface)
        drawCircle(color = primary.copy(alpha = 0.10f), radius = radius)

        val selected = if (mode == "HOUR") {
            if (use24Hour) timeState.hour else timeState.hour % 12
        } else timeState.minute
        val step = if (mode == "HOUR") (if (use24Hour) 15f else 30f) else 6f
        val selectedAngle = (selected * step - 90f) * PI.toFloat() / 180f
        val handEndX = centerX + cos(selectedAngle) * radius * 0.72f
        val handEndY = centerY + sin(selectedAngle) * radius * 0.72f
        drawLine(color = primary, start = androidx.compose.ui.geometry.Offset(centerX, centerY), end = androidx.compose.ui.geometry.Offset(handEndX, handEndY), strokeWidth = 4.dp.toPx())
        drawCircle(color = primary, radius = 14.dp.toPx(), center = androidx.compose.ui.geometry.Offset(handEndX, handEndY))

        val paint = Paint().apply {
            textAlign = Paint.Align.CENTER
            textSize = 15.dp.toPx()
            typeface = Typeface.DEFAULT_BOLD
            color = onSurface.toArgb()
        }
        val values = if (mode == "HOUR") {
            if (use24Hour) (0..23).toList() else listOf(12, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11)
        } else (0..55 step 5).toList()
        values.forEachIndexed { index, value ->
            val angle = (index * step - 90f) * PI.toFloat() / 180f
            val labelRadius = radius * 0.82f
            val x = centerX + cos(angle) * labelRadius
            val y = centerY + sin(angle) * labelRadius + paint.textSize / 3f
            drawContext.canvas.nativeCanvas.drawText(value.toString(), x, y, paint)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualTimeDialog(initial: ZonedDateTime, use24Hour: Boolean, onDismiss: () -> Unit, onConfirm: (Int, Int) -> Unit) {
    val timeState = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = use24Hour)
    var hourValue by remember(timeState.hour) { mutableStateOf(TextFieldValue(if (use24Hour) "%02d".format(timeState.hour) else (timeState.hour % 12).let { if (it == 0) 12 else it }.toString())) }
    var minuteValue by remember(timeState.minute) { mutableStateOf(TextFieldValue("%02d".format(timeState.minute))) }
    var period by remember(timeState.hour) { mutableStateOf(if (timeState.hour >= 12) "PM" else "AM") }
    var clockMode by remember { mutableStateOf("HOUR") }
    var manualError by remember { mutableStateOf(false) }

    fun updateClockFromFields() {
        val hourNumber = hourValue.text.toIntOrNull()
        val minuteNumber = minuteValue.text.toIntOrNull()
        val validHour = if (use24Hour) hourNumber in 0..23 else hourNumber in 1..12
        val validMinute = minuteNumber in 0..59
        if (validHour && validMinute) {
            val hour24 = if (use24Hour) hourNumber!! else (hourNumber!! % 12) + if (period == "PM") 12 else 0
            timeState.hour = hour24
            timeState.minute = minuteNumber!!
            manualError = false
        } else manualError = true
    }

    LaunchedEffect(timeState.hour, timeState.minute) {
        hourValue = TextFieldValue(if (use24Hour) "%02d".format(timeState.hour) else (timeState.hour % 12).let { if (it == 0) 12 else it }.toString())
        minuteValue = TextFieldValue("%02d".format(timeState.minute))
        period = if (timeState.hour >= 12) "PM" else "AM"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set time") },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                ) {
                    Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = hourValue, onValueChange = { value -> hourValue = value.copy(text = value.text.filter(Char::isDigit).take(2)); updateClockFromFields() }, Modifier.width(92.dp).onFocusChanged { focus -> if (focus.isFocused) { clockMode = "HOUR"; hourValue = hourValue.copy(selection = TextRange(0, hourValue.text.length)) } }, textStyle = MaterialTheme.typography.headlineMedium.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number), singleLine = true, isError = manualError)
                        Text(" : ", style = MaterialTheme.typography.headlineMedium)
                        OutlinedTextField(value = minuteValue, onValueChange = { value -> minuteValue = value.copy(text = value.text.filter(Char::isDigit).take(2)); updateClockFromFields() }, Modifier.width(92.dp).onFocusChanged { focus -> if (focus.isFocused) { clockMode = "MINUTE"; minuteValue = minuteValue.copy(selection = TextRange(0, minuteValue.text.length)) } }, textStyle = MaterialTheme.typography.headlineMedium.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number), singleLine = true, isError = manualError)
                        if (!use24Hour) {
                            Spacer(Modifier.width(10.dp))
                            Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline), color = MaterialTheme.colorScheme.surface) {
                                Column {
                                    listOf("AM", "PM").forEach { value ->
                                        TextButton(onClick = { period = value; updateClockFromFields() }, Modifier.height(34.dp), colors = ButtonDefaults.textButtonColors(containerColor = if (period == value) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)) { Text(value) }
                                    }
                                }
                            }
                        }
                    }
                }
                if (manualError) Text("Enter a valid time", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = clockMode == "HOUR", onClick = { clockMode = "HOUR" }, label = { Text("Hour") })
                    FilterChip(selected = clockMode == "MINUTE", onClick = { clockMode = "MINUTE" }, label = { Text("Minute") })
                }
                Spacer(Modifier.height(8.dp))
                ClockDial(timeState = timeState, use24Hour = use24Hour, mode = clockMode, period = period, onPeriodChange = { period = it })
            }
        },
        confirmButton = { TextButton(onClick = { updateClockFromFields(); if (!manualError) onConfirm(timeState.hour, timeState.minute) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun EditorSection(title: String, containerColor: androidx.compose.ui.graphics.Color, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth().padding(vertical = 5.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp), color = containerColor) {
        Column(Modifier.padding(14.dp)) { Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold); Spacer(Modifier.height(8.dp)); content() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditReminderDialog(reminder: ReminderEntity?, initialDate: LocalDate? = null, onDismiss: () -> Unit, onSave: (ReminderEntity) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE) }
    val zone = ZoneId.systemDefault()
    val initial = reminder?.scheduledAt?.let { Instant.ofEpochMilli(it).atZone(zone) }
        ?: initialDate?.atTime(LocalTime.now())?.atZone(zone)
        ?: Instant.ofEpochMilli(System.currentTimeMillis()).atZone(zone)
    var title by remember { mutableStateOf(reminder?.title ?: "") }
    var description by remember { mutableStateOf(reminder?.description ?: "") }
    var dateTime by remember { mutableStateOf(initial) }
    var dueDateTime by remember { mutableStateOf(reminder?.dueAt?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()) }) }
    var alarmType by remember { mutableStateOf(reminder?.alarmType ?: "NOTIFICATION") }
    var recurrence by remember { mutableStateOf(reminder?.recurrenceType ?: "NONE") }
    var interval by remember { mutableIntStateOf(reminder?.interval ?: 1) }
    var vibration by remember { mutableStateOf(reminder?.vibrationEnabled ?: prefs.getBoolean("vibration", true)) }
    var sound by remember { mutableStateOf(reminder?.soundEnabled ?: true) }
    var ringtoneUri by remember { mutableStateOf(reminder?.ringtoneUri) }
    var titleError by remember { mutableStateOf(false) }
    var timeError by remember { mutableStateOf(false) }
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    var showDueDate by remember { mutableStateOf(false) }
    var showDueTime by remember { mutableStateOf(false) }
    val use24Hour = AppPreferencesState.use24Hour.value
    val timePattern = if (use24Hour) "HH:mm" else "h:mm a"

    val ringtonePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            ringtoneUri = result.data?.pickedRingtoneUri()?.toString()
        }
    }
    val ringtoneName = remember(ringtoneUri) {
        ringtoneUri?.let { RingtoneManager.getRingtone(context, Uri.parse(it))?.getTitle(context) } ?: "System default alarm"
    }

    AlertDialog(onDismissRequest = onDismiss, icon = { Icon(Icons.Default.EditCalendar, null, tint = MaterialTheme.colorScheme.primary) }, title = { Text(if (reminder == null) "Add reminder" else "Edit reminder") }, containerColor = MaterialTheme.colorScheme.surface, titleContentColor = MaterialTheme.colorScheme.primary, text = {
        LazyColumn(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f), androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).padding(8.dp)) {
            item { EditorSection("Details", MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)) {
                OutlinedTextField(title, { title = it.take(120); titleError = false }, Modifier.fillMaxWidth(), label = { Text("Reminder title") }, isError = titleError, supportingText = if (titleError) { { Text("A title is required") } } else null, colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f), unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)))
                Spacer(Modifier.height(8.dp)); OutlinedTextField(description, { description = it.take(4000) }, Modifier.fillMaxWidth(), label = { Text("Description") }, minLines = 3, colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f), unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)))
            } }
            item { EditorSection("Reminder schedule", MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)) { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedButton(onClick = { showDate = true }, Modifier.weight(1f), colors = ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f))) { Text(dateTime.format(DateTimeFormatter.ofPattern("MMM d, yyyy"))) }; OutlinedButton(onClick = { showTime = true }, Modifier.weight(1f), colors = ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f))) { Text(dateTime.format(DateTimeFormatter.ofPattern(timePattern))) } }; if (timeError) Text("Reminder time must be in the future", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium) } }
            item { EditorSection("Due date (optional)", MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)) { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedButton(onClick = { showDueDate = true }, Modifier.weight(1f), colors = ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f))) { Text(dueDateTime?.format(DateTimeFormatter.ofPattern("MMM d, yyyy")) ?: "Set due date") }; OutlinedButton(onClick = { showDueTime = true }, Modifier.weight(1f), enabled = dueDateTime != null, colors = ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f))) { Text(dueDateTime?.format(DateTimeFormatter.ofPattern(timePattern)) ?: "Time") } }; if (dueDateTime != null) TextButton(onClick = { dueDateTime = null }) { Text("Clear due date") } } }
            item { EditorSection("Reminder type", MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)) { listOf("NOTIFICATION", "LOUD_ALARM", "NONE").forEach { type -> Row(Modifier.fillMaxWidth().clickable { alarmType = type }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) { RadioButton(selected = alarmType == type, onClick = { alarmType = type }); Text(when (type) { "NOTIFICATION" -> "Normal notification"; "LOUD_ALARM" -> "Loud alarm"; else -> "No notification or alarm" }) } } } }
            item { EditorSection("Repeat", MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)) { listOf("NONE", "DAILY", "WEEKLY", "MONTHLY", "YEARLY", "CUSTOM_DAYS", "CUSTOM_WEEKS", "CUSTOM_MONTHS").forEach { repeat -> Row(Modifier.fillMaxWidth().clickable { recurrence = repeat }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) { RadioButton(selected = recurrence == repeat, onClick = { recurrence = repeat }); Text(repeat.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }) } } } }
            if (recurrence.startsWith("CUSTOM")) item { EditorSection("Custom interval", MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)) { OutlinedTextField(interval.toString(), { interval = it.toIntOrNull()?.coerceIn(1, 365) ?: 1 }, Modifier.fillMaxWidth(), label = { Text("Custom interval") }) } }
            item { EditorSection("Sound & vibration", MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)) { SettingsToggle("Sound", sound) { sound = it }; SettingsToggle("Vibration", vibration) { vibration = it }; if (sound) OutlinedButton(onClick = {
                val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                    putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                    ringtoneUri?.let { putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(it)) }
                }
                ringtonePicker.launch(intent)
            }, Modifier.fillMaxWidth()) { Text("Ringtone: $ringtoneName") } } }
        }
    }, confirmButton = { TextButton(onClick = {
        if (title.isBlank()) { titleError = true } else {
            val millis = dateTime.toInstant().toEpochMilli()
            if (!isFutureSchedule(millis)) {
                timeError = true
                return@TextButton
            }
            val id = reminder?.id ?: (System.currentTimeMillis() * 1000 + (0..999).random())
            val nowMillis = System.currentTimeMillis()
            onSave(ReminderEntity(id = id, title = title.trim(), description = description.trim(), scheduledAt = millis, timezone = ZoneId.systemDefault().id, dueAt = dueDateTime?.toInstant()?.toEpochMilli(), alarmType = alarmType, notificationEnabled = alarmType != "NONE", soundEnabled = sound, vibrationEnabled = vibration, ringtoneUri = ringtoneUri, recurrenceType = recurrence, interval = interval, snoozeMinutes = reminder?.snoozeMinutes ?: prefs.getInt("snooze", 10), createdAt = reminder?.createdAt ?: nowMillis, updatedAt = nowMillis, occurrenceCount = reminder?.occurrenceCount ?: 0, active = reminder?.active ?: true, completed = reminder?.completed ?: false, completedAt = reminder?.completedAt, completedOccurrenceCount = reminder?.completedOccurrenceCount ?: 0, dismissed = reminder?.dismissed ?: false))
        }
    }) { Text("Save") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })

    if (showDate) {
        val dateState = rememberDatePickerState(initialSelectedDateMillis = dateTime.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(onDismissRequest = { showDate = false }, confirmButton = { TextButton(onClick = { dateState.selectedDateMillis?.let { millis -> val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate(); dateTime = date.atTime(dateTime.toLocalTime()).atZone(ZoneId.systemDefault()); timeError = false }; showDate = false }) { Text("OK") } }) { DatePicker(state = dateState) }
    }
    if (showTime) {
        ManualTimeDialog(initial = dateTime, use24Hour = use24Hour, onDismiss = { showTime = false }, onConfirm = { hour, minute -> dateTime = dateTime.withHour(hour).withMinute(minute); timeError = false; showTime = false })
    }
    if (showDueDate) {
        val dateState = rememberDatePickerState(initialSelectedDateMillis = (dueDateTime ?: dateTime).toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(onDismissRequest = { showDueDate = false }, confirmButton = { TextButton(onClick = { dateState.selectedDateMillis?.let { millis -> val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate(); val base = dueDateTime ?: dateTime; dueDateTime = date.atTime(base.toLocalTime()).atZone(ZoneId.systemDefault()) }; showDueDate = false }) { Text("OK") } }) { DatePicker(state = dateState) }
    }
    if (showDueTime) {
        val initialDueTime = dueDateTime ?: dateTime.withHour(18).withMinute(0)
        ManualTimeDialog(initial = initialDueTime, use24Hour = use24Hour, onDismiss = { showDueTime = false }, onConfirm = { hour, minute -> dueDateTime = initialDueTime.withHour(hour).withMinute(minute); showDueTime = false })
    }
}
