package com.pgdevhouse.silentsignal

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import android.text.format.DateFormat
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.util.Date

/** Passive scheduled notifications, completely separate from the vibration/FGS alert. */
internal object ScheduledNotesNotifications {
    const val CHANNEL = "scheduled_alarm_notes"
    const val TAG = "scheduled_signal_note"

    private fun ensureChannel(manager: NotificationManager) {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL, "Scheduled alarms & notes", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Silent live countdowns for scheduled alarms and timers; tap to open their notes."
            channel.setSound(null, null)
            channel.enableVibration(false)
            channel.setShowBadge(false)
            manager.createNotificationChannel(channel)
        }
    }

    /** Reconcile against actual saved slots after any schedule mutation, restore or permission change. */
    fun refresh(context: Context, entries: List<AlarmEntry>? = null) {
        val c = context.applicationContext
        val manager = c.getSystemService(NotificationManager::class.java)
        val store = SignalStore(c)
        try {
            ensureChannel(manager)
            val enabled = store.scheduledNoteNotifications && SignalEngine.canSchedule(c) &&
                NotificationManagerCompat.from(c).areNotificationsEnabled() &&
                (Build.VERSION.SDK_INT < 26 ||
                    manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE)
            val desired = if (enabled) (entries ?: store.alarms()).mapNotNull { entry ->
                scheduledNoteFor(entry)?.let { entry to it }
            } else emptyList()
            val desiredIds = desired.map { it.first.id }.toSet()

            // Tag namespace prevents collision with the foreground service's untagged notification ID 17.
            manager.activeNotifications.filter { it.tag == TAG && it.id !in desiredIds }
                .forEach { manager.cancel(TAG, it.id) }
            // Keep one clock sample for all slots in this reconciliation.
            val nowWall = System.currentTimeMillis()
            val nowElapsed = SystemClock.elapsedRealtime()
            desired.forEach { (entry, schedule) ->
                val intent = AlarmNotesActivity.intent(c, entry.id, schedule.due)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val open = PendingIntent.getActivity(c, entry.id, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                val prefix = if (schedule.snoozed) "Snoozed until" else if (entry.isTimer) "Timer ends" else "Alarm at"
                val summary = "$prefix ${formatNoteDate(c, schedule.due)}"
                val countdownBase = scheduledCountdownBase(entry, schedule, nowWall, nowElapsed)
                val noteHint = if (entry.notes.isNotBlank()) "Tap to read or edit notes" else "Tap to add notes"
                fun countdownView(expanded: Boolean) = RemoteViews(c.packageName, R.layout.notification_scheduled_countdown).apply {
                    setTextViewText(R.id.scheduled_notification_title, entry.noteLabel())
                    setTextViewText(R.id.scheduled_notification_schedule, summary)
                    setTextViewText(R.id.scheduled_notification_hint, noteHint)
                    setViewVisibility(R.id.scheduled_notification_hint, if (expanded) View.VISIBLE else View.GONE)
                    // SystemUI ticks the Chronometer locally, even after the app process exits.
                    setChronometerCountDown(R.id.scheduled_notification_countdown, true)
                    setChronometer(R.id.scheduled_notification_countdown, countdownBase,
                        c.getString(R.string.notification_countdown_format), true)
                }
                val notification = NotificationCompat.Builder(c, CHANNEL)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(entry.noteLabel())
                    .setContentText("$summary • Tap for notes")
                    .setCustomContentView(countdownView(expanded = false))
                    .setCustomBigContentView(countdownView(expanded = true))
                    .setStyle(NotificationCompat.DecoratedCustomViewStyle())
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .setSilent(true)
                    .setOnlyAlertOnce(true)
                    .setOngoing(true)
                    .setAutoCancel(false)
                    .setWhen(schedule.due)
                    .setShowWhen(false)
                    .setContentIntent(open)
                    .build()
                manager.notify(TAG, entry.id, notification)
            }
        } catch (e: RuntimeException) {
            // A denied permission or OEM notification failure must never interfere with alarm delivery.
            Log.w("SilentSignal", "Could not refresh scheduled notes notifications", e)
        }
    }
}

internal fun formatNoteDate(context: Context, due: Long): String {
    val date = Date(due)
    return "${DateFormat.format("EEE, MMM d", date)} • ${DateFormat.getTimeFormat(context).format(date)}"
}
