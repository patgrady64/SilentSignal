package com.pgdevhouse.silentsignal

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.SharedPreferences
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar

internal fun reminderDate(context: Context, due: Long): String {
    val date = Date(due)
    return DateFormat.getMediumDateFormat(context).format(date) + " • " +
        DateFormat.getTimeFormat(context).format(date)
}

@Composable
private fun ReminderDialog(initial: Long?, draft: Boolean, onClose: () -> Unit, save: (Long) -> String?) {
    val context = LocalContext.current
    val reminders = remember(context) { NoteReminders(SignalStore(context)) }
    val owner = LocalLifecycleOwner.current
    var access by remember { mutableStateOf(reminders.missingAccess()) }
    DisposableEffect(owner) {
        val listener = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) access = reminders.missingAccess()
        }
        owner.lifecycle.addObserver(listener)
        onDispose { owner.lifecycle.removeObserver(listener) }
    }
    val seed = remember {
        val now = System.currentTimeMillis()
        GregorianCalendar().apply { timeInMillis = initial?.takeIf { it > now } ?: (now + 3600000L) }
    }
    var year by rememberSaveable { mutableIntStateOf(seed.get(Calendar.YEAR)) }
    var month by rememberSaveable { mutableIntStateOf(seed.get(Calendar.MONTH)) }
    var day by rememberSaveable { mutableIntStateOf(seed.get(Calendar.DAY_OF_MONTH)) }
    var hour by rememberSaveable { mutableIntStateOf(seed.get(Calendar.HOUR_OF_DAY)) }
    var minute by rememberSaveable { mutableIntStateOf(seed.get(Calendar.MINUTE)) }
    var picker by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val preview = GregorianCalendar().apply { set(year, month, day, 12, 0) }
    val clock = GregorianCalendar().apply { clear(); set(2000, 0, 1, hour, minute) }
    if (picker.isNotEmpty()) {
        DisposableEffect(picker, context) {
            val dialog = if (picker == "date") {
                DatePickerDialog(context, { _, y, m, d -> year = y; month = m; day = d; error = null },
                    year, month, day).apply { datePicker.minDate = System.currentTimeMillis() }
            } else {
                TimePickerDialog(context, { _, h, m -> hour = h; minute = m; error = null },
                    hour, minute, DateFormat.is24HourFormat(context))
            }
            dialog.setOnDismissListener { picker = "" }
            dialog.show()
            onDispose { dialog.setOnDismissListener(null); dialog.dismiss() }
        }
    }
    AlertDialog(onDismissRequest = onClose, title = { Text("Remind me") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (draft) "The reminder starts when you save this note."
                     else "Your phone will vibrate using your reminder vibration settings.")
                OutlinedButton(onClick = { picker = "date" }, modifier = Modifier.fillMaxWidth()) {
                    Text("Date · " + DateFormat.getMediumDateFormat(context).format(preview.time))
                }
                OutlinedButton(onClick = { picker = "time" }, modifier = Modifier.fillMaxWidth()) {
                    Text("Time · " + DateFormat.getTimeFormat(context).format(clock.time))
                }
                access?.let { missing ->
                    Text(missing.message, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { reminders.openSettings(missing) }) { Text("Open settings") }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { Button(enabled = access == null, onClick = {
            val due = reminderTime(year, month, day, hour, minute)
            access = reminders.missingAccess()
            error = when {
                access != null -> null
                due == null -> "That time doesn't exist on this date. Choose another time."
                due <= System.currentTimeMillis() -> "Choose a future date and time."
                else -> save(due)
            }
            if (error == null && access == null) onClose()
        }) { Text(if (draft) "Use this time" else "Set reminder") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } })
}

// New or edited text has no permanent revision until the parent editor saves it.
@Composable
internal fun DraftReminder(due: Long?, onChange: (Long?) -> Unit) {
    if (!BuildConfig.PRO_ENABLED) return
    var choosing by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth()) {
        TextButton(onClick = { choosing = true }, modifier = Modifier.weight(1f)) {
            Text(if (due == null) "Remind me" else reminderDate(context, due))
        }
        if (due != null) TextButton(onClick = { onChange(null) }) { Text("Remove") }
    }
    if (choosing) ReminderDialog(due, draft = true, onClose = { choosing = false }) {
        onChange(it)
        null
    }
}

internal fun SignalStore.scheduleDraft(entry: AlarmEntry, due: Long?) {
    if (!BuildConfig.PRO_ENABLED || due == null || entry.notes.isBlank()) return
    val key = entry.displayedNote().reminderKey
    val reminders = NoteReminders(this)
    val problem = reminders.schedule(key, due, reminders.get(key)?.token)
    Toast.makeText(context, if (problem == null) "Reminder set for " + reminderDate(context, due)
        else "Note saved without a new reminder. $problem", Toast.LENGTH_LONG).show()
}

@Composable
internal fun ReminderControls(noteKey: String, readerToken: String? = null, onFinished: () -> Unit = {}) {
    if (!BuildConfig.PRO_ENABLED) return
    val context = LocalContext.current
    val store = remember(context) { SignalStore(context) }
    val reminders = remember(store) { NoteReminders(store) }
    var current by remember(noteKey) { mutableStateOf(reminders.get(noteKey)) }
    DisposableEffect(store, noteKey) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == REMINDER_PREFIX + noteKey) current = reminders.get(noteKey)
        }
        store.prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { store.prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val item = current
    if (readerToken != null && item?.token != readerToken) return
    var isDue by remember(item) { mutableStateOf(item?.isDue(System.currentTimeMillis()) == true) }
    LaunchedEffect(item) {
        if (item != null && !isDue) {
            delay((item.due - System.currentTimeMillis()).coerceAtLeast(0))
            isDue = item.isDue(System.currentTimeMillis())
        }
    }
    var choosing by rememberSaveable(noteKey, item?.token) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        if (item != null && readerToken == null) {
            Text((if (isDue) "Due · " else "Reminder · ") + reminderDate(context, item.due),
                color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = {
                if (item != null) ReminderVibration.silence(context, item.token)
                choosing = true
            }, modifier = Modifier.weight(1f)) {
                Text(when {
                    item == null -> "Remind me"
                    isDue -> "Remind me again"
                    else -> "Change reminder"
                })
            }
            if (item != null) TextButton(onClick = {
                reminders.clear(item)
                onFinished()
            }, modifier = Modifier.weight(1f)) { Text(if (isDue) "Mark done" else "Cancel reminder") }
        }
    }
    if (choosing) ReminderDialog(item?.due, draft = false, onClose = { choosing = false }) { due ->
        val problem = reminders.schedule(noteKey, due, item?.token)
        if (problem == null) {
            Toast.makeText(context, "Reminder set for " + reminderDate(context, due), Toast.LENGTH_LONG).show()
            onFinished()
        }
        problem
    }
}
