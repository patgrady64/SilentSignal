package com.pgdevhouse.silentsignal

import org.junit.Assert.*
import org.junit.Test

class AlarmNotePolicyTest {
    private val alarm = AlarmEntry(3, 7, 0, "Wake", false, true, 3000, notes = "Bring a notebook")

    @Test fun enabledAlarmHasNotificationEvenWithoutNotes() {
        assertEquals(ScheduledNote(3, 3000, false), scheduledNoteFor(alarm))
        assertEquals(ScheduledNote(3, 3000, false), scheduledNoteFor(alarm.copy(notes = "")))
        assertNull(scheduledNoteFor(alarm.copy(enabled = false)))
        assertNull(scheduledNoteFor(alarm.copy(due = 0)))
    }

    @Test fun earliestSnoozeOrRegularTimeIsSelected() {
        assertEquals(ScheduledNote(3, 2000, true), scheduledNoteFor(alarm.copy(snoozeDue = 2000)))
        assertEquals(ScheduledNote(3, 3000, false), scheduledNoteFor(alarm.copy(snoozeDue = 5000)))
        assertEquals(ScheduledNote(3, 5000, true), scheduledNoteFor(alarm.copy(enabled = false, snoozeDue = 5000)))
        assertNull(scheduledNoteFor(alarm.copy(enabled = false, snoozeDue = 0)))
    }

    @Test fun earlyDisablePromptRequiresFutureAlertAndNonblankNote() {
        assertEquals(ScheduledNote(3, 3000, false), earlyNotePrompt(alarm, 2999))
        assertNull(earlyNotePrompt(alarm, 3000))
        assertNull(earlyNotePrompt(alarm.copy(notes = "  "), 1000))
        assertNull(earlyNotePrompt(alarm.copy(enabled = false), 1000))
        assertNotNull(earlyNotePrompt(alarm.copy(enabled = false, snoozeDue = 3000), 1000))
    }

    @Test fun nextNoteIsFeaturedWithoutReplacingUserOrder() {
        val later = alarm.copy(id = 4, due = 5000)
        val blank = alarm.copy(id = 5, due = 2000, notes = "")
        val disabled = alarm.copy(id = 6, enabled = false)
        assertEquals(alarm, featuredNote(listOf(later, blank, disabled, alarm)))
        assertEquals(disabled, featuredNote(listOf(blank, disabled)))
        assertEquals(blank, featuredNote(listOf(blank)))
        assertNull(featuredNote(emptyList()))
    }

    @Test fun editingNotesDoesNotModifyAlarmOrTimerSchedulingState() {
        val timer = alarm.copy(id = 9, durationMs = 50000, endElapsed = 70000,
            remainingMs = 20000, snoozeDue = 5000, snoozeElapsed = 80000,
            autoCount = 2, snoozeOverride = SnoozePolicy(true, 30, 5, 3))
        assertEquals(alarm.copy(notes = "Updated"), withEditedNote(alarm, "Updated"))
        assertEquals(timer.copy(notes = "Updated"), withEditedNote(timer, "Updated"))
        assertEquals(MAX_NOTE_LENGTH, withEditedNote(timer, "x".repeat(MAX_NOTE_LENGTH + 1)).notes.length)
    }
}
