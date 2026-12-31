package com.pgdevhouse.silentsignal

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pgdevhouse.silentsignal.ui.theme.SilentSignalTheme

/** A private, independent notes reader/editor. Never invokes the alarm scheduler. */
class AlarmNotesActivity : ComponentActivity() {
    companion object {
        private const val ACTION_OPEN_NOTES = "com.pgdevhouse.silentsignal.OPEN_NOTES"
        private const val EXTRA_ID = "note_entry_id"
        private const val EXTRA_DUE = "note_scheduled_due"
        private const val EXTRA_EDIT = "note_edit"
        fun intent(context: Context, id: Int, due: Long = 0L, edit: Boolean = false) =
            Intent(context, AlarmNotesActivity::class.java)
                .setAction(ACTION_OPEN_NOTES)
                .setData(Uri.parse("silentsignal://notes/$id"))
                .putExtra(EXTRA_ID, id)
                .putExtra(EXTRA_DUE, due)
                .putExtra(EXTRA_EDIT, edit)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val id = intent.getIntExtra(EXTRA_ID, -1)
        val requestedDue = intent.getLongExtra(EXTRA_DUE, 0L)
        val edit = intent.getBooleanExtra(EXTRA_EDIT, false)
        setContent {
            SilentSignalTheme {
                NotesScreen(id, requestedDue, edit)
            }
        }
    }

    @Composable
    private fun NotesScreen(id: Int, requestedDue: Long, startEditing: Boolean) {
        val store = remember { SignalStore(this) }
        var entry by remember { mutableStateOf(store.alarms().firstOrNull { it.id == id }) }
        var draft by rememberSaveable { mutableStateOf(entry?.notes.orEmpty()) }
        var editing by rememberSaveable { mutableStateOf(startEditing) }
        var reminderDue by rememberSaveable { mutableStateOf<Long?>(null) }
        var discardDialog by rememberSaveable { mutableStateOf(false) }
        var error by remember { mutableStateOf("") }
        val focus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(editing, entry != null) {
            if (editing && entry != null) {
                focus.requestFocus()
                keyboard?.show()
            }
        }

        fun close() {
            if (editing && (draft != entry?.notes.orEmpty() || reminderDue != null)) discardDialog = true
            else finish()
        }
        BackHandler { close() }

        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()
                .verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (entry?.isTimer == true) "Timer notes" else "Alarm notes", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                val alarm = entry
                if (alarm == null) {
                    Text("This alarm or timer has been deleted.")
                    Button(onClick = { finish() }, modifier = Modifier.fillMaxWidth()) { Text("Done") }
                } else {
                    Text(alarm.noteLabel(), style = MaterialTheme.typography.titleLarge)
                    val due = requestedDue.takeIf { it > 0 } ?: scheduledNoteFor(alarm)?.due
                    if (due != null) Text("Scheduled time: " + formatNoteDate(this@AlarmNotesActivity, due),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else Text("Saved note", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (editing) {
                        OutlinedTextField(value = draft, onValueChange = { draft = it.take(MAX_NOTE_LENGTH) },
                            label = { Text("Notes") }, placeholder = { Text("What do you want to remember?") },
                            minLines = 4, maxLines = 9, modifier = Modifier.fillMaxWidth().focusRequester(focus),
                            textStyle = MaterialTheme.typography.bodyLarge)
                        Text("${draft.length} / $MAX_NOTE_LENGTH", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (draft.isNotBlank()) DraftReminder(reminderDue) { reminderDue = it }
                        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                        Button(modifier = Modifier.fillMaxWidth(), onClick = {
                            val saved = store.updateNote(id, draft)
                            if (saved == null) {
                                error = "This alarm no longer exists."
                            } else {
                                entry = saved
                                draft = saved.notes
                                editing = false
                                keyboard?.hide()
                                error = ""
                                val dueToSave = reminderDue
                                reminderDue = null
                                if (dueToSave != null && saved.notes.isNotBlank()) {
                                    store.scheduleDraft(saved, dueToSave)
                                } else Toast.makeText(this@AlarmNotesActivity,
                                    if (saved.notes.isBlank()) "Previous text moved to History" else "Saved in Notes",
                                    Toast.LENGTH_SHORT).show()
                            }
                        }) { Text("Save notes") }
                        OutlinedButton(onClick = { close() }, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
                    } else {
                        Card(Modifier.fillMaxWidth().heightIn(min = 130.dp, max = 320.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp)) {
                                Text(alarm.notes.ifBlank { "No notes yet." }, style = MaterialTheme.typography.bodyLarge,
                                    color = if (alarm.notes.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant
                                    else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        if (alarm.notes.isNotBlank()) {
                            key(alarm.id, alarm.noteRevision, alarm.notes) {
                                NoteActions(alarm.displayedNote(), onCopy = { copyAlarmNote(this@AlarmNotesActivity, alarm.notes) },
                                    onDelete = {
                                        val saved = store.deleteNote(alarm.displayedNote())
                                        entry = saved
                                        draft = saved?.notes.orEmpty()
                                        Toast.makeText(this@AlarmNotesActivity,
                                            if (saved?.notes?.isNotBlank() == true) "Newer notes kept"
                                            else "Saved in Notes → History", Toast.LENGTH_SHORT).show()
                                    })
                            }
                        }
                        Button(onClick = { draft = alarm.notes; editing = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (alarm.notes.isBlank()) "Add notes" else "Edit notes")
                        }
                        OutlinedButton(onClick = { finish() }, modifier = Modifier.fillMaxWidth()) { Text("Done") }
                    }
                }
            }
        }
        if (discardDialog) AlertDialog(onDismissRequest = { discardDialog = false },
            title = { Text("Discard unsaved notes?") },
            text = { Text("Your previous saved notes will be kept.") },
            confirmButton = { TextButton(onClick = { finish() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { discardDialog = false }) { Text("Keep editing") } })
    }
}
