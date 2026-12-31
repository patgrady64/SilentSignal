package com.pgdevhouse.silentsignal

import java.util.Calendar
import java.util.TimeZone

internal fun checkNoteReminders() {
    val zone = TimeZone.getTimeZone("America/New_York")
    val before = reminderTime(2027, Calendar.MARCH, 14, 1, 59, zone)!!
    val after = reminderTime(2027, Calendar.MARCH, 14, 3, 0, zone)!!
    check(after - before == 60_000L)
    check(reminderTime(2027, Calendar.MARCH, 14, 2, 30, zone) == null)
    check(reminderTime(2027, Calendar.FEBRUARY, 29, 0, 0, zone) == null)
    check(reminderTime(2028, Calendar.FEBRUARY, 29, 0, 0, zone) != null)
    check(reminderTime(2027, Calendar.JANUARY, 1, 0, 0, zone)!! -
        reminderTime(2026, Calendar.DECEMBER, 31, 23, 59, zone)!! == 60_000L)

    val alarm = SavedNote("current.3", 3, "Class", "Pack bag", "original", 555, 0)
    val history = alarm.copy(key = "noteHistory.abc", archived = 900)
    val edited = alarm.copy(text = "Bring notes", revision = "new")
    val restored = alarm.copy(revision = "restored")
    val quick = SavedNote("noteHistory.xyz", -1, "Quick note", alarm.text, "", 123, 0)
    check(alarm.reminderKey == history.reminderKey)
    check(alarm.reminderKey == DisplayedNote(3, alarm.text, alarm.revision).reminderKey)
    check(edited.reminderKey != history.reminderKey && restored.reminderKey != history.reminderKey)
    check(quick.reminderKey != quick.copy(key = "noteHistory.other").reminderKey)
    check(alarm.copy(revision = "").reminderKey == history.copy(revision = "").reminderKey)
    check(alarm.copy(revision = "").reminderKey != alarm.copy(id = 4, revision = "").reminderKey)

    val first = NoteReminder(history.reminderKey, "one", 10L)
    val second = NoteReminder(edited.reminderKey, "two", 10L)
    val third = NoteReminder(quick.reminderKey, "three", 15L)
    val items = listOf(third, first, second)
    check(nextReminderTime(emptyList(), 0L) == null)
    check(nextReminderTime(items, 9L) == 10L && dueReminders(items, 9L).isEmpty())
    check(dueReminders(items, 10L) == listOf(first, second))
    check(nextReminderTime(items, 10L) == 15L)
    check(dueReminders(items, 18L) == listOf(first, second, third))
    check(nextReminderTime(items, 18L) == null)
    val posted = first.copy(posted = true)
    check(posted.isDue(0L) && nextReminderTime(listOf(posted), 0L) == null)
    check(dueReminders(listOf(posted, second), 10L) == listOf(second))
    val repeated = NoteReminder(posted.key, "another", 40L)
    check(!repeated.isDue(20L) && nextReminderTime(listOf(repeated), 20L) == 40L)
    check(dueReminders(listOf(repeated), 40L).single().token == "another")
}

internal fun checkReminderVibration() {
    val a = NoteReminder("alarm", "original", 10L, posted = true)
    val b = NoteReminder("timer", "second", 10L, posted = true)
    val later = a.copy(token = "rescheduled", due = 20L)
    val batch = ReminderCycle(listOf(a, b))
    check(batch.primary == a)
    check(batch.contains(a.token) && batch.contains(b.token))
    check(!batch.contains(later.token))
    check(!ReminderCycle(listOf(later)).contains(a.token))
    check(a.notificationId == a.copy(posted = false).notificationId)
    check(a.notificationId != b.notificationId && a.notificationId != later.notificationId)
    check(batch.items.all { it.notificationId > 17 })
    check(runCatching { ReminderCycle(emptyList()) }.isFailure)
}
