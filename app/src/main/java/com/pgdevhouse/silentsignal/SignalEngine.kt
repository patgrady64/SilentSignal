package com.pgdevhouse.silentsignal

import android.app.*
import android.content.*
import android.media.AudioAttributes
import android.os.*
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private fun JSONObject.policy(): SnoozePolicy = SnoozePolicy(optBoolean("enabled"),
    optInt("after", 60), optInt("minutes", 5), optInt("max", 3),
    optBoolean("emergencyEnabled", false), optInt("emergencyAfter", 3)).normalized()
private fun SnoozePolicy.json() = JSONObject().put("enabled", enabled).put("after", afterSeconds)
    .put("minutes", minutes).put("max", maxAutomatic)
    .put("emergencyEnabled", emergencyEnabled).put("emergencyAfter", emergencyAfter)

class SignalStore(val context: Context) {
    val prefs = context.getSharedPreferences("silent_signal", Context.MODE_PRIVATE)

    private fun readEntries() : List<AlarmEntry> {
        val array = JSONArray(prefs.getString("alarms", "[]") ?: "[]")
        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            AlarmEntry(o.getInt("id"), o.getInt("hour"), o.getInt("minute"),
                o.getString("label"), o.getBoolean("daily"), o.getBoolean("enabled"), o.optLong("due"),
                o.optString("notes"), o.optInt("repeatMask"), o.optLong("durationMs"),
                o.optLong("remainingMs"), o.optLong("endElapsed"), o.optLong("snoozeDue"),
                o.optLong("snoozeElapsed"), o.optInt("autoCount"), o.optJSONObject("snoozeOverride")?.policy(),
                o.optString("noteRevision"), o.optInt("snoozeCount", o.optInt("autoCount")).coerceAtLeast(0),
                o.optLong("noteSavedAt"))
        }
    }
    private fun encode(entries: List<AlarmEntry>): String {
        val a = JSONArray()
        entries.forEach { e -> a.put(JSONObject().apply {
            put("id", e.id); put("hour", e.hour); put("minute", e.minute)
            put("label", e.label); put("daily", e.daily); put("enabled", e.enabled); put("due", e.due)
            put("notes", e.notes); put("noteSavedAt", e.noteSavedAt); put("noteRevision", e.noteRevision); put("repeatMask", e.repeatMask); put("durationMs", e.durationMs)
            put("remainingMs", e.remainingMs); put("endElapsed", e.endElapsed)
            put("snoozeDue", e.snoozeDue); put("snoozeElapsed", e.snoozeElapsed); put("autoCount", e.autoCount); put("snoozeCount", e.snoozeCount)
            e.snoozeOverride?.let { put("snoozeOverride", it.json()) }
        }) }
        return a.toString()
    }
    /** Migrate the v1.5 singleton timer atomically; keep request ID 0 for its existing PendingIntent. */
    fun alarms(): List<AlarmEntry> {
        val entries = readEntries()
        if (prefs.getBoolean("savedSlotsV2", false)) return entries
        val duration = prefs.getLong("duration", 0L)
        val elapsed = prefs.getLong("endElapsed", 0L)
        val migrated = if (duration > 0L && entries.none { it.id == 0 }) entries + AlarmEntry(
            0, 0, 0, "Timer", false, elapsed > 0L, prefs.getLong("endWall", 0L),
            durationMs = duration, remainingMs = prefs.getLong("remaining", 0L), endElapsed = elapsed)
        else entries
        prefs.edit().putString("alarms", encode(migrated)).putBoolean("savedSlotsV2", true).commit()
        return migrated
    }
    fun saveAlarms(entries: List<AlarmEntry>) {
        val previous = readEntries().associateBy { it.id }
        val now = System.currentTimeMillis()
        val saved = entries.map {
            val prior = previous[it.id]
            retainNoteRevision(it, prior) { UUID.randomUUID().toString() }
                .copy(noteSavedAt = noteTimestamp(it, prior, now))
        }
        // Archive changed or removed notes in the same preferences transaction as the edit.
        val editor = prefs.edit()
        replacedNotes(previous.values, saved).forEach { old ->
            editor.archiveNote(old.id, old.noteLabel(), old.notes, old.noteRevision, old.noteSavedAt, now)
        }
        editor.putString("alarms", encode(saved)).putBoolean("savedSlotsV2", true).apply()
        NextAlarmWidget.refreshAll(context)
        ScheduledNotesNotifications.refresh(context, saved)
    }
    fun replace(entry: AlarmEntry) = saveAlarms(alarms().filterNot { it.id == entry.id } + entry)
    fun updateNote(id: Int, note: String): AlarmEntry? {
        val latest = alarms().firstOrNull { it.id == id } ?: return null
        replace(withEditedNote(latest, note))
        return alarms().firstOrNull { it.id == id }
    }

    /** Return the current saved slot; a newer note is preserved. Clear matching pending snapshots too. */
    internal fun deleteNote(shown: DisplayedNote): AlarmEntry? {
        val latest = alarms().firstOrNull { it.id == shown.id }
        val cleared = latest?.let { clearDisplayedNote(it, shown) }
        if (cleared != null && cleared != latest) replace(cleared)
        val finished = finishedAlerts()
        val updated = finished.map {
            if (shown.matches(it)) it.copy(notes = "", noteRevision = "") else it
        }
        if (updated != finished) writeFinished(updated)
        SignalService.forgetNote(shown)
        return alarms().firstOrNull { it.id == shown.id }
    }

    var scheduledNoteNotifications: Boolean
        get() = prefs.getBoolean("scheduledNoteNotifications", true)
        set(value) {
            prefs.edit().putBoolean("scheduledNoteNotifications", value).apply()
            ScheduledNotesNotifications.refresh(context)
        }

    fun nextId(): Int {
        val id = maxOf(prefs.getInt("nextId", 1), (alarms().maxOfOrNull { it.id } ?: 0) + 1)
        prefs.edit().putInt("nextId", id + 1).apply()
        return id
    }
    fun canAdd() = SlotPolicy.canAdd(alarms().size, BuildConfig.PRO_ENABLED)

    /** Store only the presentation order, never stale alarm objects or deadlines. */
    fun displayOrder(): List<Int> {
        val saved = try {
            val array = JSONArray(prefs.getString("alarmDisplayOrder", "[]") ?: "[]")
            (0 until array.length()).map { array.optInt(it, -1) }.filter { it >= 0 }
        } catch (_: Exception) { emptyList() }
        return normalizedAlarmOrder(saved, alarms().map { it.id })
    }
    fun saveDisplayOrder(order: List<Int>) {
        val valid = normalizedAlarmOrder(order, alarms().map { it.id })
        prefs.edit().putString("alarmDisplayOrder", JSONArray(valid).toString()).apply()
    }

    // A completed alert waiting to be dismissed must not lose its notes when
    // another independently scheduled alarm takes over the vibration motor.
    fun finishedAlerts(): List<AlertEvent> {
        val array = JSONArray(prefs.getString("finishedAlerts", "[]") ?: "[]")
        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            AlertEvent(o.getInt("id"), o.getString("label"), o.optString("notes"),
                o.optInt("count"), o.getString("token"), o.optString("noteRevision"),
                o.optInt("snoozeCount", o.optInt("count")))
        }
    }
    private fun writeFinished(events: List<AlertEvent>) {
        val array = JSONArray()
        events.forEach { event ->
            array.put(JSONObject().put("id", event.id).put("label", event.label)
                .put("notes", event.notes).put("count", event.autoCount).put("token", event.token)
                .put("noteRevision", event.noteRevision).put("snoozeCount", event.snoozeCount))
        }
        prefs.edit().putString("finishedAlerts", array.toString()).apply()
    }
    fun archiveFinished(event: AlertEvent) = writeFinished(finishedAlerts().filterNot { it.token == event.token } + event)
    fun takeFinished(token: String): AlertEvent? {
        val events = finishedAlerts()
        val event = events.firstOrNull { it.token == token } ?: return null
        writeFinished(events.filterNot { it.token == token })
        return event
    }

    var snooze: SnoozePolicy
        get() = try { JSONObject(prefs.getString("snooze", "{}") ?: "{}").policy() }
            catch (_: Exception) { SnoozePolicy() }
        set(value) { prefs.edit().putString("snooze", value.normalized().json().toString()).apply() }
    var pattern: String
        get() = VibrationPatterns.validName(prefs.getString("pattern", "Pulse") ?: "Pulse")
        set(value) { prefs.edit().putString("pattern", VibrationPatterns.validName(value)).apply() }
    var pulseLengthPercent: Int
        get() = prefs.getInt("pulseLengthPercent", VibrationPatterns.DEFAULT_PULSE_PERCENT)
            .coerceIn(VibrationPatterns.MIN_PULSE_PERCENT, VibrationPatterns.MAX_PULSE_PERCENT)
        set(value) { prefs.edit().putInt("pulseLengthPercent",
            value.coerceIn(VibrationPatterns.MIN_PULSE_PERCENT, VibrationPatterns.MAX_PULSE_PERCENT)).apply() }
    var alertDurationSeconds: Int
        get() = prefs.getInt("alertDurationSeconds", VibrationPatterns.DEFAULT_ALERT_SECONDS)
            .coerceIn(VibrationPatterns.MIN_ALERT_SECONDS, VibrationPatterns.MAX_ALERT_SECONDS)
        set(value) { prefs.edit().putInt("alertDurationSeconds",
            value.coerceIn(VibrationPatterns.MIN_ALERT_SECONDS, VibrationPatterns.MAX_ALERT_SECONDS)).apply() }
    var reminderCustom: Boolean
        get() = prefs.getBoolean("reminderCustom", false)
        set(value) { prefs.edit().putBoolean("reminderCustom", value).apply() }
    var reminderPattern: String
        get() = VibrationPatterns.validName(prefs.getString("reminderPattern", "Double tap") ?: "Double tap")
        set(value) { prefs.edit().putString("reminderPattern", VibrationPatterns.validName(value)).apply() }
    var reminderPulse: Int
        get() = prefs.getInt("reminderPulse", 100).coerceIn(25, 300)
        set(value) { prefs.edit().putInt("reminderPulse", value.coerceIn(25, 300)).apply() }
    var reminderSeconds: Int
        get() = prefs.getInt("reminderSeconds", 10).coerceIn(1, 300)
        set(value) { prefs.edit().putInt("reminderSeconds", value.coerceIn(1, 300)).apply() }
    val effectiveReminderPattern get() = if (reminderCustom) reminderPattern else pattern
    val effectiveReminderPulse get() = if (reminderCustom) reminderPulse else pulseLengthPercent
    val effectiveReminderSeconds get() = if (reminderCustom) reminderSeconds else alertDurationSeconds

}

object SignalEngine {
    const val ACTION_FIRE = "com.pgdevhouse.silentsignal.FIRE"
    const val ACTION_SNOOZE_FIRE = "com.pgdevhouse.silentsignal.SNOOZE_FIRE"
    const val ACTION_DISMISS = "com.pgdevhouse.silentsignal.DISMISS"
    const val ACTION_DISMISS_FINISHED = "com.pgdevhouse.silentsignal.DISMISS_FINISHED"
    const val CHANNEL = "silent_alarm_popup"
    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    private fun manager(c: Context) = c.getSystemService(AlarmManager::class.java)
    fun canSchedule(c: Context): Boolean = Build.VERSION.SDK_INT < 31 || manager(c).canScheduleExactAlarms()
    fun canShowFullScreen(c: Context): Boolean = Build.VERSION.SDK_INT < 34 ||
        c.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    fun nextTime(hour: Int, minute: Int, now: Long = System.currentTimeMillis()): Long =
        AlarmEntry(0, hour, minute, "", false, false).nextOccurrence(now)
    fun armAlarm(entry: AlarmEntry, now: Long = System.currentTimeMillis()): AlarmEntry =
        entry.clearSnooze().copy(enabled = true, due = entry.nextOccurrence(now))

    private fun pending(c: Context, id: Int, due: Long = 0L, snooze: Boolean = false, flags: Int = FLAGS) =
        PendingIntent.getBroadcast(c, id, Intent(c, SignalReceiver::class.java)
            .setAction(if (snooze) ACTION_SNOOZE_FIRE else ACTION_FIRE)
            .putExtra("id", id).putExtra("due", due), flags)

    fun cancel(c: Context, id: Int, snooze: Boolean = false) {
        pending(c, id, snooze = snooze, flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)?.let {
            manager(c).cancel(it); it.cancel()
        }
    }
    fun cancelAll(c: Context, id: Int) { cancel(c, id); cancel(c, id, true) }

    fun scheduleAlarm(c: Context, a: AlarmEntry): Boolean = schedule(c, a, false)
    fun scheduleSnooze(c: Context, a: AlarmEntry): Boolean = schedule(c, a, true)
    private fun schedule(c: Context, a: AlarmEntry, snooze: Boolean): Boolean {
        return try {
            if (!canSchedule(c)) false else {
                // Use AlarmClock delivery for all user-facing alerts to avoid idle throttling.
                // Timers and snoozes retain elapsed deadlines for countdowns and restoration.
                if (snooze) {
                    val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), FLAGS)
                    manager(c).setAlarmClock(AlarmManager.AlarmClockInfo(a.snoozeDue, open),
                        pending(c, a.id, a.snoozeElapsed, true)!!)
                } else if (a.isTimer) {
                    val elapsed = a.endElapsed
                    val wallDeadline = System.currentTimeMillis() +
                        (elapsed - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                    val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), FLAGS)
                    manager(c).setAlarmClock(AlarmManager.AlarmClockInfo(wallDeadline, open),
                        pending(c, a.id, elapsed)!!)
                } else {
                    val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), FLAGS)
                    manager(c).setAlarmClock(AlarmManager.AlarmClockInfo(a.due, open), pending(c, a.id, a.due)!!)
                }
                true
            }
        } catch (_: SecurityException) { false }
    }
    fun startTimer(c: Context, entry: AlarmEntry, duration: Long): Boolean {
        if (!entry.isTimer || duration <= 0L) return false
        val t = entry.clearSnooze().copy(enabled = true, remainingMs = duration,
            endElapsed = SystemClock.elapsedRealtime() + duration, due = System.currentTimeMillis() + duration)
        if (!scheduleAlarm(c, t)) return false
        cancel(c, entry.id, true)
        SignalStore(c).replace(t)
        return true
    }
    fun snooze(c: Context, event: AlertEvent, automatic: Boolean, policy: SnoozePolicy): Boolean {
        val store = SignalStore(c)
        val entry = store.alarms().firstOrNull { it.id == event.id } ?: return false
        val ms = policy.minutes * 60_000L
        val updated = entry.withSnooze(event, automatic, System.currentTimeMillis() + ms,
            SystemClock.elapsedRealtime() + ms)
        if (!scheduleSnooze(c, updated)) return false
        store.replace(updated)
        return true
    }
    fun restore(c: Context, reboot: Boolean, timeChanged: Boolean) {
        val store = SignalStore(c)
        if (!canSchedule(c)) {
            ScheduledNotesNotifications.refresh(c)
            return
        }
        val now = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        store.saveAlarms(store.alarms().map { original ->
            var a = original
            if (a.enabled) {
                a = when {
                    a.isTimer && reboot -> {
                        val left = (a.due - now).coerceAtLeast(500L)
                        a.copy(endElapsed = elapsed + left, remainingMs = left)
                    }
                    a.isTimer && timeChanged -> a.copy(due = now + a.left(elapsed))
                    a.isTimer -> a
                    timeChanged -> a.copy(due = a.nextOccurrence(now))
                    a.due > now -> a
                    a.recurring -> a.copy(due = a.nextOccurrence(now))
                    else -> a.copy(enabled = false, due = 0)
                }
                if (a.enabled) scheduleAlarm(c, a)
            }
            if (a.snoozing) {
                a = when {
                    reboot -> a.copy(snoozeElapsed = elapsed + (a.snoozeDue - now).coerceAtLeast(500L))
                    timeChanged -> a.copy(snoozeDue = now + (a.snoozeElapsed - elapsed).coerceAtLeast(0L))
                    else -> a
                }
                scheduleSnooze(c, a)
            }
            a
        })
    }
    @Suppress("DEPRECATION")
    fun vibrator(c: Context): Vibrator = if (Build.VERSION.SDK_INT >= 31)
        c.getSystemService(VibratorManager::class.java).defaultVibrator
    else c.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator

    @Suppress("DEPRECATION")
    fun vibrate(c: Context, pattern: String, fullDuration: Boolean, seconds: Int? = null, pulsePercent: Int? = null): Long {
        val store = SignalStore(c)
        val times = if (fullDuration)
            VibrationPatterns.boundedTimings(pattern, pulsePercent ?: store.pulseLengthPercent, (seconds ?: store.alertDurationSeconds) * 1000L)
        else VibrationPatterns.scaledTimings(pattern, pulsePercent ?: store.pulseLengthPercent)
        val v = vibrator(c)
        if (!v.hasVibrator()) return 0L
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
        if (Build.VERSION.SDK_INT >= 33) {
            v.vibrate(VibrationEffect.createWaveform(times, -1),
                VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_ALARM).build())
        } else if (Build.VERSION.SDK_INT >= 26) {
            v.vibrate(VibrationEffect.createWaveform(times, -1), attrs)
        } else v.vibrate(times, -1, attrs)
        return times.sum()
    }
    fun ensureChannel(c: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL, "Alarm pop-ups", NotificationManager.IMPORTANCE_HIGH)
            channel.description = "Alarm and timer controls"
            channel.setSound(null, null)
            channel.enableVibration(false)
            c.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}

class SignalReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        val snooze = intent.action == SignalEngine.ACTION_SNOOZE_FIRE
        if (!snooze && intent.action != SignalEngine.ACTION_FIRE) return
        val id = intent.getIntExtra("id", -1)
        val due = intent.getLongExtra("due", 0)
        val store = SignalStore(c)
        val a = store.alarms().firstOrNull { it.id == id } ?: return
        if (snooze) {
            if (!a.snoozing || a.snoozeElapsed != due) return
            store.replace(a.clearSnooze())
        } else {
            if (!a.enabled || (if (a.isTimer) a.endElapsed else a.due) != due) return
            val updated = when {
                a.isTimer -> a.copy(enabled = false, due = 0, remainingMs = 0, endElapsed = 0)
                a.recurring -> a.copy(due = a.nextOccurrence(System.currentTimeMillis()))
                else -> a.copy(enabled = false, due = 0)
            }
            // A normal occurrence supersedes any previous pending snooze of that slot.
            SignalEngine.cancel(c, id, true)
            if (updated.enabled) SignalEngine.scheduleAlarm(c, updated)
            store.replace(updated.clearSnooze())
        }
        try {
            ContextCompat.startForegroundService(c, Intent(c, SignalService::class.java)
                .putExtra("id", id).putExtra("label", a.label.ifBlank { if (a.isTimer) "Timer" else "Alarm" })
                .putExtra("notes", a.notes).putExtra("noteRevision", a.noteRevision).putExtra("count", if (snooze) a.autoCount else 0)
                .putExtra("snoozeCount", if (snooze) a.snoozeCount else 0))
        } catch (e: RuntimeException) {
            Log.e("SilentSignal", "Could not start alert service", e)
            if (!SignalService.running) {
                ReminderVibration.stopForAlarm(c)
                SignalEngine.vibrate(c, store.pattern, false)
            }
        }
    }
}
class RestoreReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        SignalEngine.restore(c, i.action == Intent.ACTION_BOOT_COMPLETED,
            i.action == Intent.ACTION_TIME_CHANGED || i.action == Intent.ACTION_TIMEZONE_CHANGED)
        NextAlarmWidget.refreshAll(c)
        NoteReminders(SignalStore(c)).refresh()
    }
}

class SignalService : Service() {
    companion object {
        private var instance: SignalService? = null
        var current: AlertEvent? = null
            private set
        val running get() = current != null
        var startedAt = 0L
            private set
        var deadlineElapsed = 0L
            private set
        fun dismiss(token: String): AlertEvent? = instance?.finishCurrent(token, false)
        fun manualSnooze(token: String): Boolean = instance?.snoozeCurrent(token, false) ?: false
        fun policyFor(c: Context, event: AlertEvent): SnoozePolicy {
            instance?.takeIf { current?.token == event.token && it.deadlineForPolicyReady }?.let { return it.currentPolicy }
            val store = SignalStore(c)
            return store.alarms().firstOrNull { it.id == event.id }?.snoozeOverride ?: store.snooze
        }
        internal fun forgetNote(shown: DisplayedNote) {
            current?.takeIf { shown.matches(it) }?.let { current = it.copy(notes = "", noteRevision = "") }
            instance?.let { service ->
                val updated = service.queue.map { if (shown.matches(it)) it.copy(notes = "", noteRevision = "") else it }
                service.queue.clear()
                service.queue.addAll(updated)
            }
        }
        fun queuedCount(): Int = instance?.queue?.size ?: 0
        fun isInAlert(id: Int): Boolean = current?.id == id || instance?.queue?.any { it.id == id } == true
        fun cancelSlot(id: Int) {
            val service = instance ?: return
            service.queue.removeAll { it.id == id }
            current?.takeIf { it.id == id }?.let { service.finishCurrent(it.token, false) }
        }
    }
    private val queue = ArrayDeque<AlertEvent>()
    private val handler = Handler(Looper.getMainLooper())
    private val tone = EmergencyTone()
    private var wakeLock: PowerManager.WakeLock? = null
    private var currentPolicy = SnoozePolicy()
    private var deadlineForPolicyReady = false
    private val endAlert = Runnable {
        val event = current ?: return@Runnable
        tone.stop()
        if (currentPolicy.canAutoSnooze(event.autoCount)) {
            if (!snoozeCurrent(event.token, true)) {
                // Leave a dismissible notification if Android refuses to schedule the snooze.
                SignalEngine.vibrator(this).cancel()
                deadlineElapsed = 0
                releaseWake()
                if (queue.isNotEmpty()) {
                    SignalStore(this).archiveFinished(event)
                    finishCurrent(event.token, false)
                } else showNotification(event, "Could not auto-snooze • Tap to dismiss", false)
            }
        } else {
            // Keep the alert available for explicit dismissal/notes after the vibration ends.
            SignalEngine.vibrator(this).cancel()
            deadlineElapsed = 0
            releaseWake()
            if (queue.isNotEmpty()) {
                SignalStore(this).archiveFinished(event)
                finishCurrent(event.token, false)
            }
            else showNotification(event, "Alert finished • Tap to dismiss", false)
        }
    }

    override fun onCreate() { super.onCreate(); instance = this }
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) { stopSelf(); return START_NOT_STICKY }
        val event = AlertEvent(intent.getIntExtra("id", -1), intent.getStringExtra("label") ?: "SilentSignal",
            intent.getStringExtra("notes") ?: "", intent.getIntExtra("count", 0), UUID.randomUUID().toString(),
            intent.getStringExtra("noteRevision").orEmpty(), intent.getIntExtra("snoozeCount", 0))
        queue.addLast(event)
        if (current == null) startNext()
        else if (deadlineElapsed == 0L) current?.let {
            SignalStore(this).archiveFinished(it)
            finishCurrent(it.token, false)
        }
        return START_NOT_STICKY
    }
    private fun showNotification(event: AlertEvent, detail: String, popup: Boolean) {
        SignalEngine.ensureChannel(this)
        val base = Intent(this, AlarmAlertActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .setData(android.net.Uri.parse("silentsignal://alert/${event.token}"))
            .putExtra("token", event.token)
        val open = PendingIntent.getActivity(this, 28, base,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val dismiss = PendingIntent.getActivity(this, 29, Intent(base).setAction(SignalEngine.ACTION_DISMISS),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = NotificationCompat.Builder(this, SignalEngine.CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(event.label).setContentText(detail)
            .setCategory(NotificationCompat.CATEGORY_ALARM).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPriority(NotificationCompat.PRIORITY_MAX).setDefaults(0).setSound(null).setVibrate(longArrayOf(0L))
            .setOngoing(true).setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open).addAction(0, "Dismiss", dismiss)
        if (popup) builder.setFullScreenIntent(open, true)
        startForeground(17, builder.build())
    }
    private fun startNext() {
        val event = queue.removeFirstOrNull() ?: run { stopSelf(); return }
        ReminderVibration.stopForAlarm(this)
        current = event
        startedAt = System.currentTimeMillis()
        deadlineForPolicyReady = false
        currentPolicy = policyFor(this, event)
        deadlineForPolicyReady = true
        val store = SignalStore(this)
        // Auto-snooze timing takes precedence over ordinary vibration duration while eligible.
        val seconds = if (currentPolicy.canAutoSnooze(event.autoCount)) currentPolicy.afterSeconds
            else store.alertDurationSeconds
        EmergencyTone.preview.stop()
        val useSound = currentPolicy.shouldSound(event.snoozeCount)
        val detail = if (useSound) "Emergency audio • Snoozed ${event.snoozeCount}×" else "Vibration alert"
        showNotification(event, "$detail • Tap to open or dismiss", true)
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SilentSignal:Alert").apply {
                setReferenceCounted(false); acquire(seconds * 1000L + 5000L)
            }
        // Keep both outputs independent. Even a motor error must leave the snooze timer running.
        deadlineElapsed = SystemClock.elapsedRealtime() + seconds * 1000L
        handler.postDelayed(endAlert, seconds * 1000L)
        if (useSound && !tone.play(seconds)) {
            showNotification(event, "Audio unavailable • Tap to open or dismiss", false)
        }
        try {
            SignalEngine.vibrate(this, store.pattern, true, seconds)
        } catch (failure: RuntimeException) {
            Log.w("SilentSignal", "Vibration unavailable", failure)
        }
    }
    private fun releaseWake() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }
    private fun snoozeCurrent(token: String, automatic: Boolean): Boolean {
        val event = current?.takeIf { it.token == token } ?: return false
        if (!SignalEngine.snooze(this, event, automatic, currentPolicy)) return false
        finishCurrent(token, true)
        return true
    }
    private fun finishCurrent(token: String, snoozed: Boolean): AlertEvent? {
        val event = current?.takeIf { it.token == token } ?: return null
        handler.removeCallbacks(endAlert)
        tone.stop()
        if (!ReminderVibration.active) SignalEngine.vibrator(this).cancel()
        releaseWake()
        current = null
        deadlineForPolicyReady = false
        deadlineElapsed = 0L
        if (!snoozed) {
            val store = SignalStore(this)
            store.alarms().firstOrNull { it.id == event.id }?.let {
                if (!it.snoozing && (it.autoCount != 0 || it.snoozeCount != 0)) store.replace(it.clearSnooze())
            }
        }
        if (queue.isNotEmpty()) startNext() else stopSelf()
        return event
    }
    override fun onDestroy() {
        handler.removeCallbacks(endAlert)
        tone.stop()
        releaseWake()
        if (!ReminderVibration.active) SignalEngine.vibrator(this).cancel()
        current = null
        startedAt = 0L
        deadlineElapsed = 0L
        instance = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
