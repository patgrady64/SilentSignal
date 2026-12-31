package com.pgdevhouse.silentsignal

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.format.DateFormat
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pgdevhouse.silentsignal.ui.theme.SilentSignalTheme
import kotlinx.coroutines.delay
import java.util.Date

class AlarmAlertActivity : ComponentActivity() {
    private val dismissedNotes = mutableStateListOf<AlertEvent>()
    private var error by mutableStateOf("")

    @Suppress("DEPRECATION")
    private fun lockScreenAlert(show: Boolean) {
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(show)
            setTurnScreenOn(show)
        } else if (show) window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
    }
    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getParcelableArrayList<Bundle>("dismissedNotes")?.forEach { item ->
            dismissedNotes.add(AlertEvent(item.getInt("id"), item.getString("label").orEmpty(),
                item.getString("notes").orEmpty(), item.getInt("count"), item.getString("token").orEmpty(),
                item.getString("revision").orEmpty(), item.getInt("snoozeCount", item.getInt("count"))))
        }
        lockScreenAlert(dismissedNotes.isEmpty())
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleAction(intent)
        if (dismissedNotes.isEmpty() && !SignalService.running) { finishAndRemoveTask(); return }
        setContent { SilentSignalTheme { AlertScreen() } }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putParcelableArrayList("dismissedNotes", ArrayList(dismissedNotes.map { event ->
            Bundle().apply {
                putInt("id", event.id); putString("label", event.label); putString("notes", event.notes)
                putInt("count", event.autoCount); putInt("snoozeCount", event.snoozeCount); putString("token", event.token); putString("revision", event.noteRevision)
            }
        }))
        super.onSaveInstanceState(outState)
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAction(intent)
    }
    private fun handleAction(intent: Intent) {
        val token = intent.getStringExtra("token") ?: return
        when (intent.action) {
            SignalEngine.ACTION_DISMISS -> dismiss(token)
            SignalEngine.ACTION_DISMISS_FINISHED -> SignalStore(this).takeFinished(token)?.let { showDismissed(it) }
        }
    }
    private fun dismiss(token: String) {
        val event = SignalService.dismiss(token) ?: return
        showDismissed(event)
    }
    private fun showDismissed(event: AlertEvent) {
        if (event.notes.isNotBlank()) {
            // Keep notes private on a locked device; they appear once the phone is unlocked.
            if (dismissedNotes.none { it.token == event.token }) dismissedNotes.add(event)
            lockScreenAlert(false)
        } else if (!SignalService.running && dismissedNotes.isEmpty()) finishAndRemoveTask()
    }
    private fun afterNoteClosed() {
        if (dismissedNotes.isNotEmpty()) return
        if (SignalService.running) lockScreenAlert(true) else finishAndRemoveTask()
    }
    private fun finishNotes() {
        if (dismissedNotes.isNotEmpty()) dismissedNotes.removeAt(0)
        afterNoteClosed()
    }
    private fun deleteNotes(event: AlertEvent) {
        val shown = event.displayedNote()
        val latest = SignalStore(this).deleteNote(shown)
        dismissedNotes.removeAll { shown.matches(it) }
        Toast.makeText(this, if (latest?.notes?.isNotBlank() == true) "Newer notes kept"
            else "Saved in Notes → History", Toast.LENGTH_SHORT).show()
        afterNoteClosed()
    }
    @Composable
    private fun AlertScreen() {
        var event by remember { mutableStateOf(SignalService.current) }
        var secondsLeft by remember { mutableLongStateOf(0L) }
        var started by remember { mutableLongStateOf(SignalService.startedAt) }
        var queued by remember { mutableIntStateOf(SignalService.queuedCount()) }
        LaunchedEffect(Unit) {
            while (true) {
                event = SignalService.current
                started = SignalService.startedAt
                queued = SignalService.queuedCount()
                secondsLeft = ((SignalService.deadlineElapsed - SystemClock.elapsedRealtime()).coerceAtLeast(0L) + 999L) / 1000L
                if (event == null && dismissedNotes.isEmpty()) { finishAndRemoveTask(); break }
                delay(150)
            }
        }
        BackHandler { if (dismissedNotes.isNotEmpty()) finishNotes() else event?.let { dismiss(it.token) } }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 28.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
                Text("SilentSignal", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                val note = dismissedNotes.firstOrNull()
                if (note != null) {
                    key(note.token) {
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        Text("Alarm dismissed", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                        Text(note.label, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("Notes", style = MaterialTheme.typography.titleMedium)
                        Text(note.notes, style = MaterialTheme.typography.bodyLarge)
                        if (dismissedNotes.size > 1) Text("${dismissedNotes.size - 1} more dismissed note(s)",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        NoteActions(note.displayedNote(), onCopy = { copyAlarmNote(this@AlarmAlertActivity, note.notes) },
                            onDelete = { deleteNotes(note) })
                        Button(onClick = ::finishNotes, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                            Text(if (dismissedNotes.size > 1) "Next note" else "Done")
                        }
                    }
                    }
                } else {
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
                        Box(Modifier.size(92.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center) { Image(painterResource(R.drawable.ic_signal), null, Modifier.size(54.dp)) }
                        Text(DateFormat.getTimeFormat(this@AlarmAlertActivity).format(Date(started.takeIf { it > 0 } ?: System.currentTimeMillis())),
                            fontSize = 52.sp, fontWeight = FontWeight.Light, color = MaterialTheme.colorScheme.primary)
                        Text(event?.label.orEmpty(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        event?.let {
                            val policy = SignalService.policyFor(this@AlarmAlertActivity, it)
                            val status = when {
                                secondsLeft == 0L -> "Alert finished"
                                policy.shouldSound(it.snoozeCount) -> "Emergency audio • Snoozed ${it.snoozeCount}×"
                                policy.shouldSound(it.snoozeCount + 1) -> "Vibrating • Next snooze adds sound"
                                else -> "Vibrating now"
                            }
                            Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                            if (secondsLeft > 0) Text(if (policy.canAutoSnooze(it.autoCount)) "Auto-snooze in $secondsLeft s" else "$secondsLeft s remaining")
                        }
                        if (queued > 0) Text("$queued additional alert(s) waiting", color = MaterialTheme.colorScheme.primary)
                        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                    }
                    event?.let { alert ->
                        val policy = SignalService.policyFor(this@AlarmAlertActivity, alert)
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = {
                                if (!SignalService.manualSnooze(alert.token)) error = "Snooze could not be scheduled. Check alarm permission."
                                else if (!SignalService.running) finishAndRemoveTask()
                            }, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) { Text("Snooze ${policy.minutes} min") }
                            Button(onClick = { dismiss(alert.token) }, modifier = Modifier.fillMaxWidth().heightIn(min = 68.dp)) {
                                Text("DISMISS", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
