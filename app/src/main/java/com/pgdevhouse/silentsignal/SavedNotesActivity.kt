package com.pgdevhouse.silentsignal

import android.content.SharedPreferences
import android.os.Bundle
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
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
    prefs.edit().remove(note.key).apply()
}

/** Only launched from the unlocked app. Never put saved text on the lock screen. */
class SavedNotesActivity : ComponentActivity() {
    private lateinit var store: SignalStore
    private var rows by mutableStateOf<List<SavedNote>>(emptyList())
    private fun reload() { rows = store.savedNotes() }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        store = SignalStore(this)
        setContent { SilentSignalTheme { Notes() } }
    }
    override fun onResume() { super.onResume(); reload() }

    @Composable
    private fun Notes() {
        var history by rememberSaveable { mutableStateOf(false) }
        var search by rememberSaveable { mutableStateOf("") }
        var expanded by rememberSaveable { mutableStateOf("") }
        var composing by rememberSaveable { mutableStateOf(false) }
        var draft by rememberSaveable { mutableStateOf("") }
        var selected by remember { mutableStateOf<SavedNote?>(null) }
        var restoring by remember { mutableStateOf(false) }
        val matches = rows.filter { it.history == history &&
            (it.label.contains(search, true) || it.text.contains(search, true)) }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Saved notes", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold)
                    TextButton(onClick = { finish() }) { Text("Done") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !history, onClick = { history = false }, label = { Text("Current") })
                    FilterChip(selected = history, onClick = { history = true }, label = { Text("History") })
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { composing = true }) { Text("+ Note") }
                }
                OutlinedTextField(value = search, onValueChange = { search = it }, singleLine = true,
                    label = { Text("Search by name or text") }, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (matches.isEmpty()) item {
                        Text(when {
                            search.isNotBlank() -> "No matching notes."
                            history -> "Previous versions and notes from deleted alarms appear here."
                            else -> "Save a note on an alarm or timer, or tap + Note to write one on its own."
                        })
                    }
                    items(matches, key = { it.key }) { note ->
                        val open = expanded == note.key
                        Card(onClick = { expanded = if (open) "" else note.key }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(note.label, fontWeight = FontWeight.Bold)
                                Text(when {
                                    note.sortTime == 0L -> "Saved earlier"
                                    else -> (if (note.saved == 0L) "Archived " else "Saved ") +
                                        DateFormat.getMediumDateFormat(this@SavedNotesActivity).format(Date(note.sortTime)) +
                                        " • " + DateFormat.getTimeFormat(this@SavedNotesActivity).format(Date(note.sortTime))
                                }, style = MaterialTheme.typography.bodySmall)
                                Text(note.text, maxLines = if (open) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis)
                                if (!open) Text("Read note", color = MaterialTheme.colorScheme.primary)
                                else {
                                    Row {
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
                draft = ""; composing = false; history = false; search = ""; expanded = ""; reload()
            }) { Text("Save note") } },
            dismissButton = { TextButton(onClick = { composing = false; draft = "" }) { Text("Discard") } })
        selected?.let { note ->
            AlertDialog(onDismissRequest = { selected = null },
                title = { Text(if (restoring) "Restore this note?" else "Delete this saved copy?") },
                text = { Text(if (restoring) "The current note will move to History. The alarm schedule will stay the same."
                    else "This saved copy will be permanently deleted. Other versions will stay in Notes.") },
                confirmButton = { TextButton(onClick = {
                    if (restoring) {
                        if (store.updateNote(note.id, note.text) != null) {
                            history = false; search = ""; expanded = "current.${note.id}"
                        } else Toast.makeText(this@SavedNotesActivity, "Alarm removed. You can still copy the note.", Toast.LENGTH_LONG).show()
                    } else store.removeSavedNote(note)
                    selected = null; reload()
                }) { Text(if (restoring) "Restore" else "Delete permanently") } },
                dismissButton = { TextButton(onClick = { selected = null }) { Text("Cancel") } })
        }
    }
}
