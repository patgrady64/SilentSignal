package com.pgdevhouse.silentsignal

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

// Alarm IDs are stable. Archiving changes the storage key but preserves the revision.
// A legacy note with an empty revision gets a fresh UUID on its first text change.
internal fun reminderKey(id: Int, revision: String) = "entry.$id.$revision"

internal data class NoteReminder(
    val key: String, val token: String, val due: Long, val posted: Boolean = false
) {
    fun isDue(now: Long) = posted || due <= now
}

// One wakeup covers simultaneous reminders. Do not loop on a blocked notification.
internal fun nextReminderTime(reminders: Collection<NoteReminder>, now: Long): Long? =
    reminders.filter { !it.isDue(now) }.minOfOrNull { it.due }

internal fun dueReminders(reminders: Collection<NoteReminder>, now: Long) =
    reminders.filter { !it.posted && it.due <= now }.sortedBy { it.due }

// Match Android's zero-based months. Reject non-existent local times during a DST gap.
internal fun reminderTime(year: Int, month: Int, day: Int, hour: Int, minute: Int,
                          zone: TimeZone = TimeZone.getDefault()): Long? = try {
    GregorianCalendar(zone).apply {
        clear()
        isLenient = false
        set(year, month, day, hour, minute, 0)
    }.timeInMillis
} catch (_: IllegalArgumentException) { null }

/** A group due at the same time shares one motor cycle. An old notification
 * must never silence a later reminder or an alarm. */
internal class ReminderCycle(val items: List<NoteReminder>) {
    init { require(items.isNotEmpty()) }
    fun contains(token: String) = items.any { it.token == token }
    val primary get() = items.first()
}

// Use untagged IDs in a separate range so the foreground service can temporarily
// promote one of the already visible reminders without posting a duplicate.
internal val NoteReminder.notificationId: Int get() = (token.hashCode() and 0x3fffffff) or 0x40000000
