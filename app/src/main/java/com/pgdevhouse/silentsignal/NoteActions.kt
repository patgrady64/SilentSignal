package com.pgdevhouse.silentsignal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal fun copyAlarmNote(context: Context, text: String) {
    val clip = ClipData.newPlainText("Alarm notes", text)
    // Android's clipboard preview should not expose potentially private notes.
    clip.description.extras = PersistableBundle().apply {
        putBoolean("android.content.extra.IS_SENSITIVE", true)
    }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, "Notes copied", Toast.LENGTH_SHORT).show()
}

@Composable
internal fun NoteActions(shown: DisplayedNote, onCopy: () -> Unit, onDelete: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    ReminderControls(shown.reminderKey)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = onCopy, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
            Text("Copy")
        }
        OutlinedButton(onClick = { confirm = true }, modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
            Text("Archive")
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Move note to History?") },
        text = { Text("The text will stay in Notes → History. This removes it from the alarm or timer without changing the schedule.") },
        confirmButton = { TextButton(onClick = { confirm = false; onDelete() },
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Archive") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
    )
}
