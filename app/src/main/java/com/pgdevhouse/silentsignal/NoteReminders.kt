package com.pgdevhouse.silentsignal

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.json.JSONObject
import java.util.UUID

internal const val REMINDER_PREFIX = "noteReminder."
private const val CHANNEL = "note_reminders"
private const val STOP_VIBRATION = "com.pgdevhouse.silentsignal.STOP_REMINDER_VIBRATION"
private const val SWIPE_REMINDER = "com.pgdevhouse.silentsignal.SWIPE_REMINDER"

internal val DisplayedNote.reminderKey: String get() = reminderKey(id, revision)

internal enum class ReminderAccess(val message: String) {
    EXACT("Allow Alarms & reminders for SilentSignal to schedule a reminder."),
    NOTIFICATIONS("Allow SilentSignal notifications to receive note reminders."),
    CHANNEL_DISABLED("Turn on the Note reminders notification channel.")
}

/** All writes and broadcasts run on the app's main thread. Only references to saved
 * versions are persisted here. Android intents and notifications never contain note text. */
internal class NoteReminders(private val store: SignalStore) {
    private val context = store.context
    private val manager get() = context.getSystemService(NotificationManager::class.java)
    private val alarms get() = context.getSystemService(AlarmManager::class.java)

    private fun decode(key: String, raw: String): NoteReminder? = runCatching {
        val row = JSONObject(raw)
        NoteReminder(key, row.getString("token"), row.getLong("due"), row.optBoolean("posted"))
            .takeIf { it.due > 0 && it.token.isNotBlank() }
    }.getOrNull()

    private fun records() = store.prefs.all.mapNotNull { (name, value) ->
        if (name.startsWith(REMINDER_PREFIX) && value is String)
            decode(name.removePrefix(REMINDER_PREFIX), value) else null
    }

    fun all() = if (BuildConfig.PRO_ENABLED) records() else emptyList()

    fun get(key: String): NoteReminder? {
        if (!BuildConfig.PRO_ENABLED) return null
        return store.prefs.getString(REMINDER_PREFIX + key, null)?.let { decode(key, it) }
    }

    private fun write(item: NoteReminder) {
        val row = JSONObject().put("token", item.token).put("due", item.due).put("posted", item.posted)
        store.prefs.edit().putString(REMINDER_PREFIX + item.key, row.toString()).apply()
    }

    private fun notificationAccess(): ReminderAccess? {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return ReminderAccess.NOTIFICATIONS
        if (Build.VERSION.SDK_INT >= 26) {
            if (manager.getNotificationChannel(CHANNEL) == null) {
                val channel = NotificationChannel(CHANNEL, "Note reminders", NotificationManager.IMPORTANCE_DEFAULT)
                channel.description = "Reminders you set for saved notes"
                channel.setSound(null, null)
                channel.enableVibration(false)
                manager.createNotificationChannel(channel)
            }
            if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE)
                return ReminderAccess.CHANNEL_DISABLED
        }
        return null
    }

    fun missingAccess(): ReminderAccess? =
        if (!SignalEngine.canSchedule(context)) ReminderAccess.EXACT else notificationAccess()

    fun openSettings(access: ReminderAccess) {
        val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        val target = when {
            access == ReminderAccess.EXACT && Build.VERSION.SDK_INT >= 31 ->
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, details.data)
            access == ReminderAccess.CHANNEL_DISABLED && Build.VERSION.SDK_INT >= 26 ->
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL)
            Build.VERSION.SDK_INT >= 26 ->
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            else -> details
        }
        runCatching { context.startActivity(target) }.onFailure { context.startActivity(details) }
    }

    private fun wakeup() = PendingIntent.getBroadcast(context, 0,
        Intent(context, NoteReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)

    private fun arm(next: Long?) {
        if (next == null) alarms.cancel(wakeup())
        else alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, wakeup())
    }

    /** Replace one reminder only after Android accepts the wakeup. A new token
     * makes an old notification or an already open reader harmless. */
    fun schedule(key: String, due: Long, expectedToken: String?): String? {
        if (!BuildConfig.PRO_ENABLED) return "Note reminders require Pro."
        val old = get(key)
        if (old?.token != expectedToken) return "This reminder changed. Reopen the note and try again."
        if (store.savedNotes().none { it.reminderKey == key }) return "This note is no longer saved."
        val existing = records()
        val used = existing.mapTo(hashSetOf()) { it.notificationId }
        val item = generateSequence { NoteReminder(key, UUID.randomUUID().toString(), due) }
            .first { it.notificationId !in used }
        val updated = existing.filterNot { it.key == key } + item
        try {
            missingAccess()?.let { return it.message }
            val now = System.currentTimeMillis()
            if (due <= now) return "Choose a future date and time."
            arm(nextReminderTime(updated, now))
        } catch (e: RuntimeException) {
            Log.w("SilentSignal", "Unable to schedule a note reminder", e)
            return "Couldn't schedule this reminder. Check Alarms & reminders access and try again."
        }
        write(item)
        if (old != null) dismissNotification(old)
        deliverDue(updated, System.currentTimeMillis())
        return null
    }

    private fun dismissNotification(item: NoteReminder) {
        ReminderVibration.silence(context, item.token, remove = true)
        manager.cancel(item.notificationId)
        // Remove notifications posted by v2.6.0 before the upgrade.
        manager.cancel(CHANNEL + item.token, 1)
    }

    // Permanent deletion also removes the exact reminder, even after a downgrade.
    fun deleteSavedCopy(note: SavedNote) {
        require(note.history || note.id < 0)
        val item = store.prefs.getString(REMINDER_PREFIX + note.reminderKey, null)
            ?.let { decode(note.reminderKey, it) }
        store.prefs.edit().remove(note.key).remove(REMINDER_PREFIX + note.reminderKey).apply()
        if (item != null) {
            dismissNotification(item)
            refresh(cancelIfEmpty = true)
        }
    }

    fun clear(item: NoteReminder) {
        if (get(item.key)?.token != item.token) return
        store.prefs.edit().remove(REMINDER_PREFIX + item.key).apply()
        dismissNotification(item)
        refresh(cancelIfEmpty = true)
    }

    internal fun notification(item: NoteReminder, vibrating: Boolean): Notification {
        val read = Intent(context, SavedNotesActivity::class.java)
            .setData(Uri.parse("silentsignal://reminder/${item.token}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val open = PendingIntent.getActivity(context, 0, read, PendingIntent.FLAG_IMMUTABLE)
        fun stop(action: String) = PendingIntent.getBroadcast(context, 0,
            Intent(context, NoteReminderReceiver::class.java).setAction(action).setData(read.data),
            PendingIntent.FLAG_IMMUTABLE)
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentTitle("Note reminder")
            .setContentText("Tap to read your note or set another reminder.")
            .setContentIntent(open)
            .setWhen(item.due)
            // Silence the old v2.6.0 channel's double buzz as well as new installs.
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
        if (vibrating) {
            builder.setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setDeleteIntent(stop(SWIPE_REMINDER))
                .addAction(0, "Stop vibration", stop(STOP_VIBRATION))
        }
        return builder.build()
    }

    internal fun endVibration(items: List<NoteReminder>, removedToken: String?) {
        val visible = manager.activeNotifications.filter { it.tag == null }.map { it.id }.toSet()
        for (item in items) {
            if (item.token == removedToken) manager.cancel(item.notificationId)
            else if (item.notificationId in visible && get(item.key)?.token == item.token)
                manager.notify(item.notificationId, notification(item, vibrating = false))
        }
    }

    private fun deliverDue(items: List<NoteReminder>, now: Long) {
        val due = dueReminders(items, now)
        if (due.isEmpty()) return
        val keys = store.savedNotes().mapTo(hashSetOf()) { it.reminderKey }
        try {
            if (notificationAccess() != null) return
        } catch (e: RuntimeException) {
            Log.w("SilentSignal", "Reminder still available in Notes", e)
            return
        }
        val vibrating = SignalService.deadlineElapsed == 0L &&
            runCatching { SignalEngine.vibrator(context).hasVibrator() }.getOrDefault(false)
        val delivered = mutableListOf<NoteReminder>()
        for (item in due) {
            if (item.key !in keys) {
                store.prefs.edit().remove(REMINDER_PREFIX + item.key).apply()
                continue
            }
            try {
                manager.notify(item.notificationId, notification(item, vibrating))
                // Keep it in Notes until the user explicitly finishes or replaces it.
                write(item.copy(posted = true))
                delivered.add(item)
            } catch (e: RuntimeException) {
                Log.w("SilentSignal", "Reminder still available in Notes", e)
            }
        }
        if (vibrating) ReminderVibration.start(context, delivered)
    }

    /** Reconcile on boot, clock changes, app updates, permission recovery and wakeups.
     * Always consult persisted state, including when a cancelled alarm is already in flight. */
    fun refresh(cancelIfEmpty: Boolean = false) {
        val items = records()
        if (items.isEmpty()) {
            if (cancelIfEmpty) alarms.cancel(wakeup())
            return
        }
        if (!BuildConfig.PRO_ENABLED) {
            alarms.cancel(wakeup())
            items.forEach { dismissNotification(it) }
            return
        }
        val now = System.currentTimeMillis()
        try {
            if (SignalEngine.canSchedule(context)) arm(nextReminderTime(items, now))
        } catch (e: RuntimeException) {
            Log.w("SilentSignal", "Could not restore a note reminder", e)
        }
        deliverDue(items, now)
    }
}

class NoteReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!BuildConfig.PRO_ENABLED) return
        when (intent.action) {
            STOP_VIBRATION, SWIPE_REMINDER -> intent.data?.lastPathSegment?.let {
                ReminderVibration.silence(context, it, remove = intent.action == SWIPE_REMINDER)
            }
            else -> NoteReminders(SignalStore(context)).refresh()
        }
    }
}
