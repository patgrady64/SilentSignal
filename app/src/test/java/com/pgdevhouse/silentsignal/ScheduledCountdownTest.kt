package com.pgdevhouse.silentsignal

import org.junit.Assert.*
import org.junit.Test

class ScheduledCountdownTest {
    private val now = 100_000L
    private val elapsed = 20_000L
    private val alarm = AlarmEntry(1, 7, 0, "Morning", true, true, 190_000L)
    private val timer = AlarmEntry(2, 0, 0, "Tea", false, true, 130_000L,
        durationMs = 30_000L, remainingMs = 30_000L, endElapsed = 50_000L)

    private fun base(entry: AlarmEntry, wall: Long = now, monotonic: Long = elapsed) =
        scheduledCountdownBase(entry, scheduledNoteFor(entry)!!, wall, monotonic)

    @Test fun eachEnabledAlarmHasAnIndependentCountdown() {
        assertEquals(110_000L, base(alarm))
        assertEquals(200_000L, base(alarm.copy(id = 3, due = 280_000L)))
        assertEquals(50_000L, base(timer))
        assertNull(scheduledNoteFor(alarm.copy(enabled = false)))
        assertNull(scheduledNoteFor(timer.copy(enabled = false)))
    }

    @Test fun wallClockAlarmsAndRecurringOccurrencesUseTheirCurrentDueTime() {
        assertEquals(100_000L, base(alarm, wall = now + 10_000L))
        assertEquals(86_510_000L, base(alarm.copy(due = alarm.due + 86_400_000L)))
        assertEquals(elapsed, base(alarm.copy(due = now - 1)))
    }

    @Test fun timersFollowElapsedRealtimeEvenWhenWallClockChanges() {
        assertEquals(50_000L, base(timer, wall = now + 90_000L))
        assertEquals(50_000L, base(timer, wall = now - 90_000L))
        assertEquals(50_000L, base(timer.copy(due = now + 20_000L), monotonic = elapsed + 10_000L))
        assertEquals(60_000L, base(timer, monotonic = 60_000L))
    }

    @Test fun snoozesUseOwnDeadlineUntilRegularOccurrenceBecomesEarlier() {
        val snoozed = alarm.copy(snoozeDue = 160_000L, snoozeElapsed = 80_000L)
        assertEquals(80_000L, base(snoozed))
        assertEquals(80_000L, base(snoozed.copy(enabled = false)))
        assertEquals(80_000L, base(snoozed, wall = now + 10_000L))
        assertEquals(110_000L, base(snoozed.copy(snoozeDue = 200_000L, snoozeElapsed = 120_000L)))
        assertEquals(110_000L, base(snoozed.copy(snoozeDue = 0L, snoozeElapsed = 0L)))
    }

    @Test fun legacyDeadlinesWithoutElapsedTimeFallBackToWallClock() {
        assertEquals(50_000L, base(timer.copy(endElapsed = 0L)))
        assertEquals(80_000L, base(alarm.copy(snoozeDue = 160_000L, snoozeElapsed = 0L)))
    }

    @Test fun editingOrClearingNotesDoesNotChangeCountdown() {
        val edited = withEditedNote(alarm, "Bring a notebook")
        assertEquals(base(alarm), base(edited))
        assertEquals(base(alarm), base(clearDisplayedNote(edited, edited.displayedNote())))
    }
}
