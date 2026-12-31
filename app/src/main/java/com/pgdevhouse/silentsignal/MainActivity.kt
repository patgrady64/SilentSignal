package com.pgdevhouse.silentsignal

import android.Manifest
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.NotificationManagerCompat
import com.pgdevhouse.silentsignal.ui.theme.SilentSignalTheme
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private lateinit var store: SignalStore
    private var widgetNavigationRequest by mutableIntStateOf(0)
    private var resumed by mutableStateOf(false)
    private var exactPermission by mutableStateOf(false)
    private var notificationPermission by mutableStateOf(false)
    private var fullScreenPermission by mutableStateOf(false)
    private var testDeadline by mutableLongStateOf(0L)
    private var testSecondsLeft by mutableLongStateOf(0L)
    private var testPattern by mutableStateOf("")

    private fun clearTestState() {
        testDeadline = 0L
        testSecondsLeft = 0L
        testPattern = ""
    }

    private fun stopTest() {
        // A real alarm wins if one starts while the settings test is running.
        if (testDeadline > 0L && !SignalService.running && !ReminderVibration.active) SignalEngine.vibrator(this).cancel()
        clearTestState()
    }

    private fun startTest(pattern: String, fullDuration: Boolean, seconds: Int? = null, pulsePercent: Int? = null) {
        if (SignalService.running || ReminderVibration.active || !SignalEngine.vibrator(this).hasVibrator()) return
        stopTest()
        val duration = SignalEngine.vibrate(this, pattern, fullDuration, seconds, pulsePercent)
        if (duration > 0) {
            testPattern = pattern
            testDeadline = SystemClock.elapsedRealtime() + duration
            testSecondsLeft = (duration + 999L) / 1000L
        }
    }

    private fun refreshTest() {
        if (testDeadline == 0L) return
        val left = testDeadline - SystemClock.elapsedRealtime()
        if (SignalService.running || ReminderVibration.active || left <= 0) clearTestState()
        else testSecondsLeft = (left + 999L) / 1000L
    }
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        refreshPermissions()
        ScheduledNotesNotifications.refresh(this)
        NoteReminders(store).refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = SignalStore(this)
        SignalEngine.ensureChannel(this)
        refreshPermissions()
        if (intent.action == NextAlarmWidget.OPEN_ALARMS) widgetNavigationRequest++
        enableEdgeToEdge()
        setContent { SilentSignalTheme { SignalApp() } }
    }
    override fun onResume() {
        super.onResume()
        resumed = true
        refreshPermissions()
        NextAlarmWidget.refreshAll(this)
        ScheduledNotesNotifications.refresh(this)
        NoteReminders(store).refresh()
    }
    override fun onPause() {
        resumed = false
        EmergencyTone.preview.stop()
        stopTest()
        super.onPause()
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == NextAlarmWidget.OPEN_ALARMS) widgetNavigationRequest++
    }
    private fun refreshPermissions() {
        exactPermission = SignalEngine.canSchedule(this)
        fullScreenPermission = SignalEngine.canShowFullScreen(this)
        notificationPermission = NotificationManagerCompat.from(this).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 26 ||
                getSystemService(NotificationManager::class.java).getNotificationChannel(SignalEngine.CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE)
    }
    private fun requestExact() {
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
    }
    private fun requestFullScreen() {
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
            } catch (_: android.content.ActivityNotFoundException) {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
        }
    }

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && !store.prefs.getBoolean("notificationAsked", false) &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            store.prefs.edit().putBoolean("notificationAsked", true).apply()
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }
    }
    @Composable
    private fun SignalApp() {
        var tab by rememberSaveable { mutableStateOf("Home") }
        LaunchedEffect(widgetNavigationRequest) {
            if (widgetNavigationRequest > 0) tab = "Home"
        }
        var entries by remember { mutableStateOf(store.alarms()) }
        var savedOrder by remember { mutableStateOf(store.displayOrder()) }
        val orderedIds = remember(entries, savedOrder) {
            normalizedAlarmOrder(savedOrder, entries.map { it.id })
        }
        val orderedEntries = remember(entries, orderedIds) {
            val byId = entries.associateBy { it.id }
            orderedIds.mapNotNull(byId::get)
        }
        val scrollState = rememberScrollState()
        val reorder = remember { AlarmReorderState() }
        val density = LocalDensity.current
        val scrollEdge = with(density) { 76.dp.toPx() }
        val scrollStep = with(density) { 18.dp.toPx() }
        fun persistOrder(order: List<Int>) {
            store.saveDisplayOrder(order)
            savedOrder = store.displayOrder()
        }
        LaunchedEffect(reorder.draggedId) {
            if (reorder.draggedId != null) {
                while (true) {
                    val step = reorder.scrollDelta(scrollEdge, scrollStep)
                    if (step != 0f) {
                        scrollState.dispatchRawDelta(step)
                        reorder.updateTarget(scrollState.value)
                    }
                    delay(16)
                }
            }
        }
        var wallNow by remember { mutableLongStateOf(System.currentTimeMillis()) }
        var elapsedNow by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
        var active by remember { mutableStateOf(SignalService.current) }
        var reminderToken by remember { mutableStateOf(ReminderVibration.activeToken) }
        var finished by remember { mutableStateOf(store.finishedAlerts()) }
        var pattern by remember { mutableStateOf(store.pattern) }
        var pulsePercent by remember { mutableIntStateOf(store.pulseLengthPercent) }
        var durationText by remember { mutableStateOf(store.alertDurationSeconds.toString()) }
        var policy by remember { mutableStateOf(store.snooze) }
        var scheduledNotifications by remember { mutableStateOf(store.scheduledNoteNotifications) }
        val validDuration = durationText.toIntOrNull()?.takeIf {
            it in VibrationPatterns.MIN_ALERT_SECONDS..VibrationPatterns.MAX_ALERT_SECONDS
        }
        var error by remember { mutableStateOf("") }
        var editing by remember { mutableStateOf<AlarmEntry?>(null) }
        var showEditor by remember { mutableStateOf(false) }
        var newTimer by remember { mutableStateOf(false) }
        var showAdd by remember { mutableStateOf(false) }
        var showPro by remember { mutableStateOf(false) }
        var toDelete by remember { mutableStateOf<AlarmEntry?>(null) }
        var disabledNoteId by rememberSaveable { mutableIntStateOf(-1) }
        var disabledNoteDue by rememberSaveable { mutableLongStateOf(0L) }
        val context = this@MainActivity
        val ready = exactPermission && notificationPermission && SignalEngine.vibrator(context).hasVibrator()
        fun reload() {
            entries = store.alarms()
            wallNow = System.currentTimeMillis()
            elapsedNow = SystemClock.elapsedRealtime()
            active = SignalService.current
            reminderToken = ReminderVibration.activeToken
            finished = store.finishedAlerts()
        }
        fun add(timer: Boolean) {
            showAdd = false
            if (!store.canAdd()) { showPro = true; return }
            editing = null; newTimer = timer; showEditor = true
        }
        fun update(entry: AlarmEntry) { store.replace(entry); reload() }
        fun openNotes(entry: AlarmEntry, edit: Boolean = entry.notes.isBlank(),
                      due: Long = scheduledNoteFor(entry)?.due ?: 0L) {
            startActivity(AlarmNotesActivity.intent(context, entry.id, due, edit))
        }
        fun offerNotesAfterDisable(entry: AlarmEntry) {
            val prompt = earlyNotePrompt(entry, System.currentTimeMillis()) ?: return
            disabledNoteDue = prompt.due
            disabledNoteId = entry.id
        }
        fun disable(entry: AlarmEntry) {
            val latest = store.alarms().firstOrNull { it.id == entry.id } ?: return
            SignalEngine.cancelAll(context, latest.id)
            SignalService.cancelSlot(latest.id)
            update(latest.clearSnooze().copy(enabled = false, due = 0L, endElapsed = 0L))
            offerNotesAfterDisable(latest)
        }
        LaunchedEffect(tab) {
            if (tab != "Home") reorder.cancel()
            if (tab != "Settings") {
                stopTest()
                durationText = store.alertDurationSeconds.toString()
            }
        }
        LaunchedEffect(Unit) {
            while (true) {
                reload(); refreshTest(); delay(250)
            }
        }
        // In-app alerts still open immediately even when Android uses a heads-up
        // notification instead of a full-screen launch.
        LaunchedEffect(active?.token, resumed) {
            if (resumed && active != null && !isFinishing && window.decorView.hasWindowFocus()) {
                startActivity(Intent(context, AlarmAlertActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            }
        }
        Scaffold(containerColor = MaterialTheme.colorScheme.background, bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.navigationBarsPadding()) {
                    if (BuildConfig.PRO_ENABLED) reminderToken?.let { token ->
                        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 14.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("Note reminder", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                            Button(onClick = { ReminderVibration.silence(context, token) }) { Text("Stop vibration") }
                        }
                    }
                    if (testDeadline > 0L && active == null && reminderToken == null) {
                        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 14.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Testing: " + testPattern, fontWeight = FontWeight.Bold)
                                Text("$testSecondsLeft s remaining")
                            }
                            Button(onClick = ::stopTest) { Text("Stop test") }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Home", "Notes", "Settings").forEach { item ->
                            if (item == "Notes") TextButton(onClick = {
                                startActivity(Intent(context, SavedNotesActivity::class.java))
                            }, modifier = Modifier.weight(1f)) { Text(item) }
                            else if (item == tab) Button(onClick = { tab = item }, modifier = Modifier.weight(1f)) { Text(item) }
                            else TextButton(onClick = { tab = item }, modifier = Modifier.weight(1f)) { Text(item) }
                        }
                    }
                }
            }
        }) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).onGloballyPositioned {
                reorder.viewportTop = it.positionInRoot().y
                reorder.viewportBottom = reorder.viewportTop + it.size.height
            }) {
            Column(Modifier.fillMaxSize().verticalScroll(scrollState).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(52.dp).clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
                        Image(painterResource(R.drawable.ic_signal), null, Modifier.size(32.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text("SilentSignal", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(if (BuildConfig.PRO_ENABLED) "Pro" else "Feel the alert. Skip the noise.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (tab == "Home") {
                    featuredNote(orderedEntries)?.let { item ->
                        val schedule = scheduledNoteFor(item)
                        Card(onClick = { openNotes(item) }, modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(if (schedule != null) "Next alarm notes" else "Saved alarm notes",
                                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(item.noteLabel() + (schedule?.let { " • " + formatNoteDate(context, it.due) } ?: ""),
                                    style = MaterialTheme.typography.bodyMedium)
                                Text(item.notes.ifBlank { "No notes yet" }, style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 4, overflow = TextOverflow.Ellipsis)
                                Text(if (item.notes.isBlank()) "+ Add notes" else "View or edit notes",
                                    color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
                if (!SignalEngine.vibrator(context).hasVibrator())
                    Text("This device does not have a vibration motor.", color = MaterialTheme.colorScheme.error)
                val dndFilter = remember(wallNow) {
                    context.getSystemService(NotificationManager::class.java).currentInterruptionFilter
                }
                if (dndFilter == NotificationManager.INTERRUPTION_FILTER_NONE ||
                    dndFilter == NotificationManager.INTERRUPTION_FILTER_PRIORITY) PermissionCard(
                    if (dndFilter == NotificationManager.INTERRUPTION_FILTER_NONE) "Do Not Disturb will block alerts"
                    else "Do Not Disturb is on",
                    if (dndFilter == NotificationManager.INTERRUPTION_FILTER_NONE)
                        "Total silence stops alarm vibration and sound. Turn it off or allow alarms."
                    else "Check that Alarms are allowed, or your alerts may not vibrate or sound.",
                    "Open Do Not Disturb settings"
                ) {
                    runCatching { startActivity(Intent("android.settings.ZEN_MODE_SETTINGS")) }
                        .onFailure { startActivity(Intent(android.provider.Settings.ACTION_SOUND_SETTINGS)) }
                }
                if (!exactPermission) PermissionCard("Allow alarms & timers",
                    "Android needs permission to deliver your alerts at the scheduled time.", "Allow exact alarms", ::requestExact)
                if (!notificationPermission) PermissionCard("Enable notifications",
                    "A silent notification lets you open, snooze or dismiss alerts.", "Enable notifications", ::requestNotifications)
                if (!fullScreenPermission) PermissionCard("Allow alarm pop-ups",
                    "Show your alarm screen over the lock screen.", "Allow full-screen alerts", ::requestFullScreen)
                active?.let { event ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Active alert", style = MaterialTheme.typography.labelMedium)
                                Text(event.label, fontWeight = FontWeight.Bold)
                            }
                            Button(onClick = {
                                startActivity(Intent(context, AlarmAlertActivity::class.java)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                            }) { Text("Open") }
                        }
                    }
                }
                if (tab == "Home") {
                    finished.forEach { alert ->
                        Card(Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Finished alert", style = MaterialTheme.typography.labelMedium)
                                    Text(alert.label, fontWeight = FontWeight.Bold)
                                }
                                Button(onClick = {
                                    startActivity(Intent(context, AlarmAlertActivity::class.java)
                                        .setAction(SignalEngine.ACTION_DISMISS_FINISHED).putExtra("token", alert.token)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                                }) { Text("Dismiss") }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Alarms & timers", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text(if (BuildConfig.PRO_ENABLED) "${entries.size} saved • Unlimited"
                                else "${entries.size} of 3 saved slots",
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(onClick = { if (store.canAdd()) showAdd = true else showPro = true }) { Text("+ Add") }
                    }
                    if (!BuildConfig.PRO_ENABLED) {
                        LinearProgressIndicator(progress = { (entries.size / 3f).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                        if (entries.size > 3) Text("Existing items are preserved. Delete items until you have fewer than three to add another.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    if (entries.isEmpty()) Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("No alarms or timers yet", style = MaterialTheme.typography.titleLarge)
                            Text("Create a named alarm or countdown. Sound is off by default.", textAlign = TextAlign.Center)
                            Button(onClick = { showAdd = true }) { Text("Create your first") }
                        }
                    }
                    if (entries.size > 1) Text("Drag the grip on any card to change its order.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    orderedEntries.forEachIndexed { index, entry -> key(entry.id) {
                        val inAlert = SignalService.isInAlert(entry.id)
                        val dragging = reorder.draggedId == entry.id
                        val indicator = reorder.indicator(entry.id)
                        Box(Modifier.fillMaxWidth()
                            .zIndex(if (dragging) 2f else 0f)
                            .onGloballyPositioned {
                                reorder.measure(entry.id, it.positionInRoot().y + it.size.height / 2f + scrollState.value,
                                    scrollState.value)
                            }) {
                        Card(Modifier.fillMaxWidth().graphicsLayer {
                            translationY = if (dragging) reorder.translation(scrollState.value) else 0f
                            shadowElevation = if (dragging) 12.dp.toPx() else 0f
                            alpha = if (dragging) 0.92f else 1f
                        }, shape = MaterialTheme.shapes.medium,
                            border = if (dragging) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (entries.size > 1) ReorderGrip(entry.id,
                                        entry.label.ifBlank { if (entry.isTimer) "Timer" else "Alarm" },
                                        canMoveUp = index > 0, canMoveDown = index < orderedIds.lastIndex,
                                        onStart = { pointer -> reorder.start(entry.id, pointer, scrollState.value, orderedIds) },
                                        onDrag = { reorder.drag(it, scrollState.value) },
                                        onEnd = { reorder.finish(scrollState.value)?.let { persistOrder(it) } },
                                        onCancel = reorder::cancel,
                                        onMoveUp = { persistOrder(moveAlarmToIndex(orderedIds, entry.id, index - 1)) },
                                        onMoveDown = { persistOrder(moveAlarmToIndex(orderedIds, entry.id, index + 1)) })
                                    Column(Modifier.weight(1f)) {
                                        Text(entry.label.ifBlank { if (entry.isTimer) "Timer" else "Alarm" },
                                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        val timerLeft = if (entry.enabled || entry.remainingMs > 0) entry.left(elapsedNow) else entry.durationMs
                                        Text(if (entry.isTimer) formatDuration(timerLeft) else formatTime(entry.hour, entry.minute),
                                            style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Light)
                                        Text(if (entry.isTimer) when {
                                            entry.enabled -> "Counting down"
                                            entry.remainingMs in 1 until entry.durationMs -> "Paused"
                                            else -> "Timer • " + formatDuration(entry.durationMs)
                                        } else repeatDescription(entry), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (!entry.isTimer && entry.enabled && entry.due > 0) {
                                            Text("Next: " + DateFormat.format("EEE, MMM d", Date(entry.due)),
                                                style = MaterialTheme.typography.bodySmall)
                                            if (exactPermission) Text("In " + formatAlarmCountdown(entry.due, wallNow),
                                                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                                        }
                                        if (entry.snoozing) Text("Snoozed • " + formatDuration((entry.snoozeElapsed - elapsedNow).coerceAtLeast(0)),
                                            color = MaterialTheme.colorScheme.primary)
                                        val snooze = entry.snoozeOverride ?: policy
                                        if (snooze.emergencyEnabled) {
                                            val audioLabel = if (entry.snoozing && snooze.shouldSound(entry.snoozeCount))
                                                "Sound on next alert" else "Sound after ${snooze.emergencyAfter}× snooze"
                                            Text(audioLabel, style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.primary)
                                        }
                                        if (inAlert) Text("Alert active", color = MaterialTheme.colorScheme.primary)
                                    }
                                    if (!entry.isTimer) Switch(checked = entry.enabled || entry.snoozing, enabled = !inAlert,
                                        onCheckedChange = { enabled ->
                                            if (!enabled) disable(entry)
                                            else if (!ready) error = "Enable permissions before turning on this alarm."
                                            else {
                                                val updated = SignalEngine.armAlarm(entry)
                                                if (SignalEngine.scheduleAlarm(context, updated)) update(updated)
                                                else error = "The alarm could not be scheduled."
                                            }
                                        })
                                }
                                if (entry.notes.isNotBlank()) {
                                    OutlinedCard(onClick = { openNotes(entry, edit = false) }, modifier = Modifier.fillMaxWidth()) {
                                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text("Notes", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                            Text(entry.notes, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                            Text("View or edit", style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                } else {
                                    OutlinedButton(onClick = { openNotes(entry, edit = true) }, modifier = Modifier.fillMaxWidth()) {
                                        Text("+ Add notes")
                                    }
                                }
                                if (entry.isTimer) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(enabled = !inAlert && !entry.snoozing && (entry.enabled || ready), onClick = {
                                            val latest = store.alarms().firstOrNull { it.id == entry.id } ?: return@Button
                                            if (latest.enabled) {
                                                val left = latest.left(SystemClock.elapsedRealtime())
                                                if (left > 0) {
                                                    SignalEngine.cancel(context, entry.id)
                                                    update(latest.copy(enabled = false, remainingMs = left, endElapsed = 0, due = 0))
                                                }
                                            } else if (!SignalEngine.startTimer(context, latest,
                                                    latest.remainingMs.takeIf { it > 0 } ?: latest.durationMs))
                                                error = "Could not start the timer."
                                            reload()
                                        }) { Text(if (entry.enabled) "Pause" else if (entry.remainingMs in 1 until entry.durationMs) "Resume" else "Start") }
                                        OutlinedButton(enabled = !inAlert, onClick = {
                                            val latest = store.alarms().firstOrNull { it.id == entry.id } ?: return@OutlinedButton
                                            SignalEngine.cancelAll(context, latest.id)
                                            SignalService.cancelSlot(latest.id)
                                            update(latest.clearSnooze().copy(enabled = false, due = 0, endElapsed = 0,
                                                remainingMs = latest.durationMs))
                                            offerNotesAfterDisable(latest)
                                        }) { Text("Reset") }
                                    }
                                }
                                if (entry.snoozing) TextButton(onClick = {
                                    val latest = store.alarms().firstOrNull { it.id == entry.id } ?: return@TextButton
                                    SignalEngine.cancel(context, latest.id, true)
                                    update(latest.clearSnooze())
                                    // A recurring alarm remains enabled; a standalone snooze is now turned off.
                                    if (!latest.enabled) offerNotesAfterDisable(latest)
                                }) { Text("Cancel snooze") }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(enabled = !inAlert, onClick = {
                                        editing = entry; newTimer = entry.isTimer; showEditor = true
                                    }) { Text("Edit") }
                                    TextButton(onClick = {
                                        if (!store.canAdd()) showPro = true else {
                                            val copy = entry.clearSnooze().copy(id = store.nextId(), label = (entry.label + " copy").take(80),
                                                enabled = false, due = 0, endElapsed = 0, remainingMs = entry.durationMs)
                                            update(copy)
                                        }
                                    }) { Text("Duplicate") }
                                    TextButton(enabled = !inAlert, onClick = { toDelete = entry }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                                }
                            }
                        }
                        if (indicator != 0) {
                            Box(Modifier.align(if (indicator < 0) Alignment.TopCenter else Alignment.BottomCenter)
                                .fillMaxWidth().height(4.dp).background(MaterialTheme.colorScheme.primary,
                                    RoundedCornerShape(2.dp)))
                        }
                        }
                    } }
                    if (!BuildConfig.PRO_ENABLED) Card(onClick = { showPro = true }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text("SilentSignal Pro", fontWeight = FontWeight.Bold)
                            Text("Unlimited alarms and timers, plus reminders for saved notes.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("View plan", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                } else {
                    Text("Settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Scheduled notes notifications", Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleMedium)
                                Switch(checked = scheduledNotifications, onCheckedChange = {
                                    scheduledNotifications = it
                                    store.scheduledNoteNotifications = it
                                })
                            }
                            Text("Show a live countdown for each enabled alarm, running timer, or snooze. Tap its silent notification to open notes.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Snooze & emergency audio", style = MaterialTheme.typography.titleLarge)
                            Text("Defaults for all alarms and timers. Override in any item's editor.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            SnoozeControls(policy) { policy = it; store.snooze = it }
                        }
                    }
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Vibration length", style = MaterialTheme.typography.titleLarge)
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Pulse length", fontWeight = FontWeight.Medium)
                                    Text("$pulsePercent%", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                }
                                Slider(value = pulsePercent.toFloat(),
                                    onValueChange = {
                                        stopTest()
                                        pulsePercent = ((it / 25f).roundToInt() * 25)
                                            .coerceIn(VibrationPatterns.MIN_PULSE_PERCENT, VibrationPatterns.MAX_PULSE_PERCENT)
                                        store.pulseLengthPercent = pulsePercent
                                    },
                                    valueRange = VibrationPatterns.MIN_PULSE_PERCENT.toFloat()..VibrationPatterns.MAX_PULSE_PERCENT.toFloat(),
                                    steps = 10)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Shorter", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("Longer", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (pattern == "Continuous") {
                                    Text("Continuous vibration has no individual pulses; the alert duration controls its length.",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else {
                                    val timings = VibrationPatterns.scaledTimings(pattern, pulsePercent)
                                    val longest = timings.filterIndexed { index, _ -> index % 2 == 1 }.maxOrNull() ?: 0L
                                    Text("Longest pulse: $longest ms. Pauses stay the same.",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text("Maximum alert duration", fontWeight = FontWeight.Medium)
                                OutlinedTextField(value = durationText, onValueChange = { text ->
                                    if (text.length <= 3 && text.all { it.isDigit() }) {
                                        stopTest()
                                        durationText = text
                                        text.toIntOrNull()?.takeIf { it in VibrationPatterns.MIN_ALERT_SECONDS..VibrationPatterns.MAX_ALERT_SECONDS }
                                            ?.let { store.alertDurationSeconds = it }
                                    }
                                }, modifier = Modifier.fillMaxWidth(), label = { Text("Seconds") }, singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    isError = validDuration == null,
                                    supportingText = { Text(when {
                                        validDuration == null -> "Enter 1–300 seconds."
                                        BuildConfig.PRO_ENABLED -> "Alarms and timers use this duration when auto-snooze is off or has reached its limit. Reminders can use separate settings."
                                        else -> "Used when automatic snooze is off or its limit is reached."
                                    }) })
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(10, 30, 60, 300).forEach { seconds ->
                                        OutlinedButton(onClick = {
                                            stopTest()
                                            durationText = seconds.toString()
                                            store.alertDurationSeconds = seconds
                                        }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(2.dp)) {
                                            Text(if (seconds == 300) "5m" else "${seconds}s")
                                        }
                                    }
                                }
                                Button(enabled = validDuration != null && active == null && reminderToken == null && SignalEngine.vibrator(context).hasVibrator(),
                                    modifier = Modifier.fillMaxWidth(), onClick = { startTest(pattern, true) }) {
                                    Text(if (testDeadline > 0L) "Restart full-duration test" else "Test full duration")
                                }
                                OutlinedButton(enabled = active == null && reminderToken == null && SignalEngine.vibrator(context).hasVibrator(),
                                    modifier = Modifier.fillMaxWidth(), onClick = { startTest(pattern, false) }) {
                                    Text("Preview one cycle")
                                }
                                TextButton(onClick = {
                                    stopTest()
                                    pulsePercent = VibrationPatterns.DEFAULT_PULSE_PERCENT
                                    store.pulseLengthPercent = pulsePercent
                                    durationText = VibrationPatterns.DEFAULT_ALERT_SECONDS.toString()
                                    store.alertDurationSeconds = VibrationPatterns.DEFAULT_ALERT_SECONDS
                                }) { Text("Reset lengths to defaults") }
                            }
                        }
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Vibration pattern", style = MaterialTheme.typography.titleLarge)
                                Text(if (BuildConfig.PRO_ENABLED) "Used for alarms and timers, and reminders that share their settings."
                                    else "Used for all alarms and timers. Tap Test to preview one adjusted cycle.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                VibrationPatterns.all.forEach { option ->
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        RadioButton(selected = pattern == option.name,
                                            onClick = { stopTest(); pattern = option.name; store.pattern = option.name })
                                        Column(Modifier.weight(1f)) {
                                            Text(option.name, style = MaterialTheme.typography.bodyLarge)
                                            Text(option.description, style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        TextButton(enabled = active == null && reminderToken == null && SignalEngine.vibrator(context).hasVibrator(),
                                            onClick = { startTest(option.name, false) }) { Text("Test") }
                                    }
                                }
                            }
                        }
                        if (BuildConfig.PRO_ENABLED) {
                            var custom by remember { mutableStateOf(store.reminderCustom) }
                            var reminderPattern by remember { mutableStateOf(store.reminderPattern) }
                            var reminderPulse by remember { mutableIntStateOf(store.reminderPulse) }
                            var reminderDuration by remember { mutableStateOf(store.reminderSeconds.toString()) }
                            val validReminderDuration = reminderDuration.toIntOrNull()?.takeIf { it in 1..300 }
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Note reminder vibration", style = MaterialTheme.typography.titleLarge)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("Use separate vibration settings", Modifier.weight(1f))
                                        Switch(checked = custom, onCheckedChange = {
                                            stopTest(); custom = it; store.reminderCustom = it
                                        })
                                    }
                                    if (custom) {
                                        Text("Pattern")
                                        VibrationPatterns.all.forEach { option ->
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                RadioButton(selected = reminderPattern == option.name, onClick = {
                                                    stopTest(); reminderPattern = option.name; store.reminderPattern = option.name
                                                })
                                                Text(option.name, Modifier.weight(1f))
                                            }
                                        }
                                        Text("Pulse length: $reminderPulse%")
                                        Slider(value = reminderPulse.toFloat(), onValueChange = {
                                            stopTest(); reminderPulse = ((it / 25f).roundToInt() * 25).coerceIn(25, 300)
                                            store.reminderPulse = reminderPulse
                                        }, valueRange = 25f..300f, steps = 10, enabled = reminderPattern != "Continuous")
                                        OutlinedTextField(value = reminderDuration, onValueChange = { text ->
                                            if (text.length <= 3 && text.all { it.isDigit() }) {
                                                stopTest(); reminderDuration = text
                                                text.toIntOrNull()?.takeIf { it in 1..300 }?.let { store.reminderSeconds = it }
                                            }
                                        }, label = { Text("Reminder duration (seconds)") }, singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            isError = validReminderDuration == null,
                                            supportingText = { Text("1–300 seconds") }, modifier = Modifier.fillMaxWidth())
                                    } else Text("Uses the alarm and timer vibration settings.")
                                    Button(enabled = (!custom || validReminderDuration != null) && active == null && reminderToken == null && SignalEngine.vibrator(context).hasVibrator(),
                                        onClick = { startTest(store.effectiveReminderPattern, true, store.effectiveReminderSeconds, store.effectiveReminderPulse) }) {
                                        Text("Test reminder vibration")
                                    }
                                    if (testDeadline > 0L) TextButton(onClick = ::stopTest) { Text("Stop test") }
                                }
                            }
                        }
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Alert delivery", style = MaterialTheme.typography.titleLarge)
                                Text("Exact alarms: " + (if (exactPermission) "Allowed" else "Not allowed"))
                                Text("Notifications: " + (if (notificationPermission) "Enabled" else "Disabled"))
                                Text("Full-screen alarm alerts: " + (if (fullScreenPermission) "Allowed" else "Not allowed"))
                                if (!fullScreenPermission) OutlinedButton(onClick = ::requestFullScreen) { Text("Allow alarm pop-ups") }
                                Text("Auto-snooze uses its own timeout while enabled. System vibration and Do Not Disturb settings may affect delivery.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    Text("SilentSignal ${BuildConfig.VERSION_NAME} • PGDevHouse", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            }
        }
        if (showAdd) AlertDialog(onDismissRequest = { showAdd = false }, title = { Text("Add a saved item") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { add(false) }, modifier = Modifier.fillMaxWidth()) { Text("Alarm") }
                OutlinedButton(onClick = { add(true) }, modifier = Modifier.fillMaxWidth()) { Text("Timer") }
            } }, confirmButton = {}, dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } })
        if (showPro) AlertDialog(onDismissRequest = { showPro = false }, title = { Text("SilentSignal Pro") },
            text = { Text("Free includes three saved alarms and timers combined. Pro adds unlimited slots and date and time reminders for saved notes. Both editions include notes, History, snooze, emergency audio, vibration settings and widgets. The Pro edition is not available for purchase in this build.") },
            confirmButton = { TextButton(onClick = { showPro = false }) { Text("OK") } })
        if (showEditor) {
            SavedEditor(editing, newTimer, ready, onClose = { showEditor = false }) { draft, reminderDue ->
                if (editing == null && !store.canAdd()) { showEditor = false; showPro = true }
                else {
                    val id = editing?.id ?: store.nextId()
                    val original = store.alarms().firstOrNull { it.id == id }
                    fun saveWithNote(saved: AlarmEntry) {
                        update(saved)
                        entries.firstOrNull { it.id == id }?.let { store.scheduleDraft(it, reminderDue) }
                        showEditor = false
                    }
                    var entry = draft.copy(id = id)
                    if (entry.isTimer) {
                        // Preserve a running/paused countdown on a notes/name-only edit.
                        if (original != null && original.durationMs == entry.durationMs) {
                            entry = entry.copy(enabled = original.enabled, due = original.due,
                                endElapsed = original.endElapsed, remainingMs = original.remainingMs,
                                snoozeDue = original.snoozeDue, snoozeElapsed = original.snoozeElapsed,
                                autoCount = original.autoCount, snoozeCount = original.snoozeCount)
                        } else {
                            SignalEngine.cancelAll(context, id)
                            entry = entry.copy(remainingMs = entry.durationMs)
                        }
                        saveWithNote(entry)
                    } else {
                        // Maintain existing behavior: saving an alarm arms it immediately.
                        val armed = SignalEngine.armAlarm(entry)
                        if (!ready || !SignalEngine.scheduleAlarm(context, armed)) error = "Could not schedule the alarm. Check permissions."
                        else {
                            SignalEngine.cancel(context, id, true)
                            saveWithNote(armed)
                        }
                    }
                }
            }
        }
        toDelete?.let { entry ->
            AlertDialog(onDismissRequest = { toDelete = null }, title = { Text("Delete ${if (entry.isTimer) "timer" else "alarm"}?") },
                text = { Text(if (entry.notes.isBlank()) entry.label else
                    "${entry.label} will be deleted. Its note will stay in Notes → History.") }, confirmButton = { TextButton(onClick = {
                    SignalEngine.cancelAll(context, entry.id)
                    SignalService.cancelSlot(entry.id)
                    store.saveAlarms(store.alarms().filterNot { it.id == entry.id })
                    toDelete = null; reload()
                }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } })
        }
        entries.firstOrNull { it.id == disabledNoteId }?.let { entry ->
            AlertDialog(onDismissRequest = { disabledNoteId = -1 },
                title = { Text(if (entry.isTimer) "Timer stopped" else "Alarm turned off") },
                text = { Text("Would you like to read the notes for ${entry.noteLabel()} now?") },
                confirmButton = { TextButton(onClick = {
                    val due = disabledNoteDue
                    disabledNoteId = -1
                    openNotes(entry, edit = false, due = due)
                }) { Text("View notes") } },
                dismissButton = { TextButton(onClick = { disabledNoteId = -1 }) { Text("Not now") } })
        }
        if (error.isNotEmpty()) AlertDialog(onDismissRequest = { error = "" }, title = { Text("SilentSignal") },
            text = { Text(error) }, confirmButton = { TextButton(onClick = { error = "" }) { Text("OK") } })
    }
    @Composable
    private fun PermissionCard(title: String, description: String, button: String, action: () -> Unit) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(description, style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = action) { Text(button) }
            }
        }
    }

    private fun formatTime(hour: Int, minute: Int): String {
        val date = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute) }.time
        return DateFormat.getTimeFormat(this).format(date)
    }

    @Composable
    private fun SavedEditor(entry: AlarmEntry?, isTimer: Boolean, ready: Boolean, onClose: () -> Unit,
                            onSave: (AlarmEntry, Long?) -> Unit) {
        var hour by remember { mutableIntStateOf(entry?.hour ?: 7) }
        var minute by remember { mutableIntStateOf(entry?.minute ?: 0) }
        var name by remember { mutableStateOf(entry?.label?.ifBlank { if (isTimer) "Timer" else "Alarm" } ?: "") }
        var notes by remember { mutableStateOf(entry?.notes ?: "") }
        var reminderDue by remember { mutableStateOf<Long?>(null) }
        var mask by remember { mutableIntStateOf(if (entry?.daily == true) 127 else entry?.repeatMask ?: 0) }
        var repeat by remember { mutableStateOf(mask != 0) }
        var customSnoozeEnabled by remember { mutableStateOf(entry?.snoozeOverride != null) }
        var custom by remember { mutableStateOf(entry?.snoozeOverride ?: store.snooze) }
        val seconds = (entry?.durationMs ?: 300_000L) / 1000
        var h by remember { mutableStateOf((seconds / 3600).toString()) }
        var m by remember { mutableStateOf((seconds / 60 % 60).toString()) }
        var s by remember { mutableStateOf((seconds % 60).toString()) }
        val total = ((h.toLongOrNull() ?: 0) * 3600 + (m.toLongOrNull() ?: 0) * 60 + (s.toLongOrNull() ?: 0)) * 1000L
        val valid = name.isNotBlank() && if (isTimer) total > 0 else (!repeat || mask != 0) && ready
        AlertDialog(onDismissRequest = onClose, title = { Text((if (entry == null) "New " else "Edit ") + if (isTimer) "timer" else "alarm") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(value = notes, onValueChange = { notes = it.take(MAX_NOTE_LENGTH) },
                        label = { Text(if (isTimer) "Timer notes (optional)" else "Alarm notes (optional)") }, placeholder = { Text("What do you want to remember?") },
                        minLines = 3, maxLines = 7, modifier = Modifier.fillMaxWidth())
                    Text("Shown after dismissal and saved in Notes. Earlier versions stay in History when you edit or clear the text.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (notes.isNotBlank()) DraftReminder(reminderDue) { reminderDue = it }
                    HorizontalDivider()
                    OutlinedTextField(value = name, onValueChange = { name = it.take(80) }, label = { Text("Name") },
                        singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (isTimer) {
                        Text("Countdown duration")
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DurationField(h, "Hours", 99, Modifier.weight(1f)) { h = it }
                            DurationField(m, "Min", 59, Modifier.weight(1f)) { m = it }
                            DurationField(s, "Sec", 59, Modifier.weight(1f)) { s = it }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(1, 5, 10, 30).forEach { preset ->
                                OutlinedButton(onClick = { h = "0"; m = preset.toString(); s = "0" },
                                    modifier = Modifier.weight(1f), contentPadding = PaddingValues(2.dp)) { Text("${preset}m") }
                            }
                        }
                    } else {
                        OutlinedButton(onClick = {
                            TimePickerDialog(this@MainActivity, { _, a, b -> hour = a; minute = b },
                                hour, minute, DateFormat.is24HourFormat(this@MainActivity)).show()
                        }, modifier = Modifier.fillMaxWidth()) { Text(formatTime(hour, minute), fontSize = 25.sp, modifier = Modifier.padding(8.dp)) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (repeat) "Recurring alarm" else "One-time alarm", Modifier.weight(1f))
                            Switch(checked = repeat, onCheckedChange = { repeat = it; if (it && mask == 0) mask = 127 })
                        }
                        if (repeat) {
                            repeatDayRows.forEach { days ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    days.forEach { day ->
                                        val selected = mask and day.bit != 0
                                        val shape = RoundedCornerShape(10.dp)
                                        Box(Modifier.weight(1f).heightIn(min = 48.dp)
                                            .clip(shape)
                                            .background(if (selected) MaterialTheme.colorScheme.primaryContainer
                                                else MaterialTheme.colorScheme.surface)
                                            .border(1.dp, if (selected) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.outlineVariant, shape)
                                            .selectable(selected = selected, role = Role.Checkbox,
                                                onClick = { mask = mask xor day.bit })
                                            .semantics { contentDescription = day.fullName },
                                            contentAlignment = Alignment.Center) {
                                            Text(day.shortName, style = MaterialTheme.typography.labelMedium,
                                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                                else MaterialTheme.colorScheme.onSurface)
                                        }
                                    }
                                    kotlin.repeat(5 - days.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                            if (mask == 0) Text("Select at least one day.", color = MaterialTheme.colorScheme.error)
                        }
                        if (!ready) Text("Enable required permissions on Home before saving.", color = MaterialTheme.colorScheme.error)
                        else Text("Saving turns the alarm on automatically.", style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Customize snooze & audio for this item", Modifier.weight(1f))
                        Switch(checked = customSnoozeEnabled, onCheckedChange = { customSnoozeEnabled = it })
                    }
                    if (customSnoozeEnabled) SnoozeControls(custom) { custom = it }
                }
            }, confirmButton = { Button(enabled = valid, onClick = {
                onSave(AlarmEntry(entry?.id ?: -1, hour, minute, name.trim(), !isTimer && repeat && mask == 127,
                    false, notes = notes, repeatMask = if (!isTimer && repeat && mask != 127) mask else 0,
                    durationMs = if (isTimer) total else 0, snoozeOverride = if (customSnoozeEnabled) custom else null), reminderDue)
            }) { Text(if (isTimer) "Save timer" else "Save & turn on") } },
            dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } })
    }
}

private fun formatDuration(ms: Long): String {
    val s = (ms.coerceAtLeast(0) + 999L) / 1000L
    return String.format(Locale.US, "%02d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
}
private fun repeatDescription(entry: AlarmEntry): String = when {
    entry.daily -> "Every day"
    entry.repeatMask == 0 -> "One time"
    else -> repeatDayRows.flatten().filter { entry.repeatMask and it.bit != 0 }
        .joinToString(", ") { it.shortName }
}

@Composable
private fun SnoozeControls(value: SnoozePolicy, change: (SnoozePolicy) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Auto-snooze", Modifier.weight(1f), fontWeight = FontWeight.Medium)
        Switch(checked = value.enabled, onCheckedChange = { change(value.copy(enabled = it)) })
    }
    Text("Auto-snooze after: ${value.afterSeconds} seconds", fontWeight = FontWeight.Medium)
    Slider(value = value.afterSeconds.toFloat(), onValueChange = {
        change(value.copy(afterSeconds = ((it / 15f).roundToInt() * 15).coerceIn(15, 300)))
    }, valueRange = 15f..300f, steps = 18, enabled = value.enabled)
    Text("How long the alert vibrates before automatically snoozing.", style = MaterialTheme.typography.bodySmall)
    Text("Snooze duration: ${value.minutes} min", fontWeight = FontWeight.Medium)
    Slider(value = value.minutes.toFloat(), onValueChange = { change(value.copy(minutes = it.roundToInt())) },
        valueRange = 1f..30f, steps = 28)
    Text("Used for automatic and manual snoozes.", style = MaterialTheme.typography.bodySmall)
    Text("Maximum auto-snoozes: " + if (value.maxAutomatic == 0) "Unlimited" else value.maxAutomatic.toString(),
        fontWeight = FontWeight.Medium)
    Slider(value = value.maxAutomatic.toFloat(), onValueChange = { change(value.copy(maxAutomatic = it.roundToInt())) },
        valueRange = 0f..10f, steps = 9, enabled = value.enabled)
    Text("0 = unlimited. After the last auto-snooze, the usual vibration duration applies.",
        style = MaterialTheme.typography.bodySmall)
    HorizontalDivider()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Emergency audio", Modifier.weight(1f), fontWeight = FontWeight.Bold)
        Switch(checked = value.emergencyEnabled, onCheckedChange = { change(value.copy(emergencyEnabled = it)) },
            modifier = Modifier.semantics { contentDescription = "Emergency audio" })
    }
    if (!value.emergencyEnabled) {
        Text("Vibration only. Turn on to add a backup beep after repeated snoozes.",
            style = MaterialTheme.typography.bodySmall)
        return
    }
    val n = value.emergencyAfter
    Text(if (n == 1) "Sound after 1 snooze" else "Sound after $n snoozes", fontWeight = FontWeight.Medium)
    Slider(value = n.toFloat(), onValueChange = { change(value.copy(emergencyAfter = it.roundToInt())) },
        valueRange = 1f..10f, steps = 8,
        modifier = Modifier.semantics { contentDescription = "Snoozes before emergency audio" })
    Text("The first alert only vibrates. Manual and automatic snoozes both count. Alert #${n + 1} and later repeats beep and vibrate until dismissed, snoozed or timed out.",
        style = MaterialTheme.typography.bodySmall)
    if (!value.canReachSoundAutomatically()) {
        Text(if (!value.enabled) "Only manual snoozes count while auto-snooze is off. If you sleep through the vibration, there will be no sound."
            else "The automatic limit is too low to reach sound without a manual snooze.",
            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { change(value.allowEnoughAutoSnoozes()) }) {
            Text(if (value.enabled) "Raise auto-snooze limit to $n"
                else if (value.maxAutomatic in 1 until n) "Enable auto-snooze with limit $n"
                else "Enable auto-snooze")
        }
    }
    val context = LocalContext.current
    DisposableEffect(Unit) { onDispose { EmergencyTone.preview.stop() } }
    Text("Uses Android alarm volume. Do Not Disturb and audio routing can affect sound. Test before relying on it.",
        style = MaterialTheme.typography.bodySmall)
    OutlinedButton(onClick = {
        if (!SignalService.running) {
            val muted = context.getSystemService(AudioManager::class.java)
                .getStreamVolume(AudioManager.STREAM_ALARM) == 0
            val message = when {
                muted -> "Alarm volume is zero. Raise it in Android sound settings."
                !EmergencyTone.preview.play(2) -> "Could not play the test sound."
                else -> null
            }
            if (message != null) android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
        }
    }) { Text("Test sound for 2 seconds") }
}
@Composable
private fun DurationField(value: String, label: String, max: Int, modifier: Modifier, change: (String) -> Unit) {
    OutlinedTextField(value = value, onValueChange = { v ->
        if (v.isEmpty() || (v.length <= 2 && v.all(Char::isDigit) && (v.toIntOrNull() ?: 100) <= max)) change(v)
    }, label = { Text(label) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier)
}
