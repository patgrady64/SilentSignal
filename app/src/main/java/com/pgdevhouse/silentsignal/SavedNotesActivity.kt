package com.pgdevhouse.silentsignal

import android.content.SharedPreferences
import android.os.Bundle
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pgdevhouse.silentsignal.ui.theme.SilentSignalTheme
import org.json.JSONObject
import java.util.Date
import java.util.UUID

private const val NOTE_PREFIX = "noteHistory."
private const val STANDALONE = -1
internal data class SavedNote(val key: String, val id: Int, val label: String, val text: String,
    val revision: String, val saved: Long, val archived: Long) {
    val reminderKey get() = if (id == STANDALONE) key else reminderKey(id, revision)
    val history get() = id != STANDALONE && key.startsWith(NOTE_PREFIX)
    val sortTime get() = saved.takeIf { it > 0 } ?: archived
}

// One independent record per archived revision. No alarm or timer slot is consumed.
internal fun SharedPreferences.Editor.archiveNote(id: Int, label: String, text: String,
        revision: String, saved: Long, archived: Long) {
    if (text.isBlank()) return
    val row = JSONObject().put("id", id).put("label", label).put("body", text)
        .put("revision", revision).put("saved", saved).put("archived", archived)
    putString(NOTE_PREFIX + UUID.randomUUID(), row.toString())
}

internal fun SignalStore.savedNotes(): List<SavedNote> {
    val attached = alarms().filter { it.notes.isNotBlank() }.map {
        SavedNote("current.${it.id}", it.id, it.noteLabel(), it.notes, it.noteRevision, it.noteSavedAt, 0L)
    }
    val retained = prefs.all.mapNotNull { (key, value) ->
        if (!key.startsWith(NOTE_PREFIX) || value !is String) return@mapNotNull null
        runCatching {
            val row = JSONObject(value)
            SavedNote(key, row.getInt("id"), row.getString("label"), row.getString("body"),
                row.optString("revision"), row.optLong("saved"), row.optLong("archived"))
        }.getOrNull()
    }
    return (attached + retained).sortedByDescending { it.sortTime }
}

internal fun SignalStore.saveQuickNote(text: String) {
    val editor = prefs.edit()
    editor.archiveNote(STANDALONE, "Quick note", text.take(MAX_NOTE_LENGTH), "", System.currentTimeMillis(), 0L)
    editor.apply()
}

internal fun SignalStore.removeSavedNote(note: SavedNote) {
    if (!note.key.startsWith(NOTE_PREFIX)) return
    if (note.history) {
        // Remove this exact version from any waiting alerts without changing a newer note.
        val shown = DisplayedNote(note.id, note.text, note.revision)
        SignalService.forgetNote(shown)
        finishedAlerts().filter { shown.matches(it) }.forEach {
            archiveFinished(it.copy(notes = "", noteRevision = ""))
        }
    }
    NoteReminders(this).deleteSavedCopy(note)
}

/** Only launched from the unlocked app. Never put saved text on the lock screen. */
class SavedNotesActivity : ComponentActivity() {
    private lateinit var store: SignalStore
    private var rows by mutableStateOf<List<SavedNote>>(emptyList())
    private var reminders by mutableStateOf<Map<String, NoteReminder>>(emptyMap())
    private var missingAccess by mutableStateOf<ReminderAccess?>(null)
    private val reminderListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key?.startsWith(REMINDER_PREFIX) == true) reloadReminders()
    }
    private fun reloadReminders() {
        val scheduler = NoteReminders(store)
        reminders = scheduler.all().associateBy { it.key }
        missingAccess = if (reminders.isEmpty()) null else scheduler.missingAccess()
    }
    private fun reload() {
        rows = store.savedNotes()
        reloadReminders()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        store = SignalStore(this)
        val token = intent.data?.takeIf { it.host == "reminder" }?.lastPathSegment
        if (token != null && BuildConfig.PRO_ENABLED) ReminderVibration.silence(this, token, remove = true)
        setContent {
            SilentSignalTheme {
                if (token != null && BuildConfig.PRO_ENABLED) ReminderReader(token) else Notes()
            }
        }
    }
    override fun onStart() {
        super.onStart()
        if (BuildConfig.PRO_ENABLED) store.prefs.registerOnSharedPreferenceChangeListener(reminderListener)
    }
    override fun onStop() {
        store.prefs.unregisterOnSharedPreferenceChangeListener(reminderListener)
        super.onStop()
    }
    override fun onResume() {
        super.onResume()
        if (BuildConfig.PRO_ENABLED) NoteReminders(store).refresh()
        reload()
    }

    @Composable
    private fun ReminderReader(token: String) {
        val item = reminders.values.firstOrNull { it.token == token && it.posted }
        val note = rows.firstOrNull { it.reminderKey == item?.key }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().systemBarsPadding().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Note reminder", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold)
                    TextButton(onClick = { finish() }) { Text("Close") }
                }
                if (item == null || note == null) {
                    Text("This reminder is no longer active.")
                } else {
                    Card(Modifier.weight(1f).fillMaxWidth()) {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(note.label, style = MaterialTheme.typography.titleLarge)
                            Text(reminderDate(this@SavedNotesActivity, item.due),
                                color = MaterialTheme.colorScheme.primary)
                            Text(note.text, style = MaterialTheme.typography.bodyLarge)
                            TextButton(onClick = { copyAlarmNote(this@SavedNotesActivity, note.text) }) { Text("Copy") }
                        }
                    }
                    Text("Marking this reminder done keeps the note.", style = MaterialTheme.typography.bodySmall)
                    ReminderControls(item.key, token) { finish() }
                }
            }
        }
    }

    @Composable
    private fun Notes() {
        var tab by rememberSaveable { mutableStateOf("Current") }
        var search by rememberSaveable { mutableStateOf("") }
        var expanded by rememberSaveable { mutableStateOf("") }
        var composing by rememberSaveable { mutableStateOf(false) }
        var draft by rememberSaveable { mutableStateOf("") }
        var selected by remember { mutableStateOf<SavedNote?>(null) }
        var restoring by remember { mutableStateOf(false) }
        val matches = rows.filter {
            val inTab = when (tab) {
                "Reminders" -> it.reminderKey in reminders
                "History" -> it.history
                else -> !it.history
            }
            inTab && (it.label.contains(search, true) || it.text.contains(search, true))
        }.let { found ->
            if (tab == "Reminders") found.sortedBy { reminders[it.reminderKey]?.due } else found
        }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Saved notes", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold)
                    TextButton(onClick = { composing = true }) { Text("+ Note") }
                    TextButton(onClick = { finish() }) { Text("Done") }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val tabs = if (BuildConfig.PRO_ENABLED) listOf("Current", "History", "Reminders")
                               else listOf("Current", "History")
                    tabs.forEach { name ->
                        FilterChip(selected = tab == name, onClick = { tab = name; expanded = "" },
                            label = { Text(if (name == "Reminders" && reminders.isNotEmpty())
                                "Reminders (${reminders.size})" else name) })
                    }
                }
                OutlinedTextField(value = search, onValueChange = { search = it }, singleLine = true,
                    label = { Text("Search by name or text") }, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (tab == "Reminders") missingAccess?.let { access ->
                        item {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(14.dp)) {
                                    Text(access.message, color = MaterialTheme.colorScheme.error)
                                    TextButton(onClick = { NoteReminders(store).openSettings(access) }) { Text("Open settings") }
                                }
                            }
                        }
                    }
                    if (matches.isEmpty()) item {
                        Text(when {
                            search.isNotBlank() -> "No matching notes."
                            tab == "Reminders" -> "Open a saved note and tap Remind me. Upcoming and due reminders appear here."
                            tab == "History" -> "Previous versions and notes from deleted alarms appear here."
                            else -> "Save a note on an alarm or timer, or tap + Note to write one on its own."
                        })
                    }
                    items(matches, key = { it.key }) { note ->
                        val open = expanded == note.key
                        Card(onClick = {
                            if (!open) reminders[note.reminderKey]?.let {
                                ReminderVibration.silence(this@SavedNotesActivity, it.token)
                            }
                            expanded = if (open) "" else note.key
                        }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(note.label, fontWeight = FontWeight.Bold)
                                Text(when {
                                    note.sortTime == 0L -> "Saved earlier"
                                    else -> (if (note.saved == 0L) "Archived " else "Saved ") +
                                        DateFormat.getMediumDateFormat(this@SavedNotesActivity).format(Date(note.sortTime)) +
                                        " • " + DateFormat.getTimeFormat(this@SavedNotesActivity).format(Date(note.sortTime))
                                }, style = MaterialTheme.typography.bodySmall)
                                Text(note.text, maxLines = if (open) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis)
                                if (!open) {
                                    val item = reminders[note.reminderKey]
                                    Text(if (item == null) "Read note" else
                                        (if (item.isDue(System.currentTimeMillis())) "Due · " else "Reminder · ") +
                                            reminderDate(this@SavedNotesActivity, item.due),
                                        color = MaterialTheme.colorScheme.primary)
                                } else {
                                    ReminderControls(note.reminderKey)
                                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                                        TextButton(onClick = { copyAlarmNote(this@SavedNotesActivity, note.text) }) { Text("Copy") }
                                        if (note.history && store.alarms().any { it.id == note.id && it.notes != note.text }) {
                                            TextButton(onClick = { restoring = true; selected = note }) { Text("Restore") }
                                        }
                                        if (!note.history && note.id != STANDALONE) {
                                            TextButton(onClick = {
                                                startActivity(AlarmNotesActivity.intent(this@SavedNotesActivity, note.id))
                                            }) { Text("View or edit") }
                                        } else TextButton(onClick = { restoring = false; selected = note }) {
                                            Text("Delete", color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (composing) AlertDialog(onDismissRequest = { composing = false },
            title = { Text("Quick note") },
            text = {
                OutlinedTextField(value = draft, onValueChange = { draft = it.take(MAX_NOTE_LENGTH) },
                    minLines = 4, maxLines = 8, label = { Text("Note without an alarm") },
                    supportingText = { Text("${draft.length} / $MAX_NOTE_LENGTH") })
            },
            confirmButton = { TextButton(enabled = draft.isNotBlank(), onClick = {
                store.saveQuickNote(draft)
                draft = ""; composing = false; tab = "Current"; search = ""; expanded = ""; reload()
            }) { Text("Save note") } },
            dismissButton = { TextButton(onClick = { composing = false; draft = "" }) { Text("Discard") } })
        selected?.let { note ->
            AlertDialog(onDismissRequest = { selected = null },
                title = { Text(if (restoring) "Restore this note?" else "Delete this saved copy?") },
                text = { Text(if (restoring) "The current note will move to History. The alarm schedule will stay the same."
                    else if (note.reminderKey in reminders) "This permanently deletes this copy and cancels its reminder. Other versions will stay in Notes."
                    else "This saved copy will be permanently deleted. Other versions will stay in Notes.") },
                confirmButton = { TextButton(onClick = {
                    if (restoring) {
                        if (store.updateNote(note.id, note.text) != null) {
                            tab = "Current"; search = ""; expanded = "current.${note.id}"
                        } else Toast.makeText(this@SavedNotesActivity, "Alarm removed. You can still copy the note.", Toast.LENGTH_LONG).show()
                    } else store.removeSavedNote(note)
                    selected = null; reload()
                }) { Text(if (restoring) "Restore" else "Delete permanently") } },
                dismissButton = { TextButton(onClick = { selected = null }) { Text("Cancel") } })
        }
    }
}
