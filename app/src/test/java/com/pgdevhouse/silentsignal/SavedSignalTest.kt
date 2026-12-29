package com.pgdevhouse.silentsignal

import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

class SavedSignalTest {
    private fun at(day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance().apply { clear(); set(2026, Calendar.JANUARY, day, hour, minute) }.timeInMillis

    @Test fun freeLimitCountsSavedSlotsNotJustActiveOnes() {
        assertTrue(SlotPolicy.canAdd(0, false))
        assertTrue(SlotPolicy.canAdd(2, false))
        assertFalse(SlotPolicy.canAdd(3, false))
        assertFalse(SlotPolicy.canAdd(7, false))
        assertTrue(SlotPolicy.canAdd(100, true))
    }
    @Test fun customWeekdaysSkipUnselectedDays() {
        // Jan 10 2026 is Saturday. Monday = bit 1, Friday = bit 5.
        val a = AlarmEntry(1, 8, 0, "School", false, true, repeatMask = (1 shl 1) or (1 shl 5))
        assertEquals(at(12, 8, 0), a.nextOccurrence(at(10, 7, 0)))
        assertEquals(at(16, 8, 0), a.nextOccurrence(at(12, 8, 0)))
    }
    @Test fun automaticSnoozeCountAndUnlimited() {
        val policy = SnoozePolicy(true, 30, 7, 2)
        assertTrue(policy.canAutoSnooze(0))
        assertTrue(policy.canAutoSnooze(1))
        assertFalse(policy.canAutoSnooze(2))
        assertTrue(policy.copy(maxAutomatic = 0).canAutoSnooze(100))
        assertFalse(policy.copy(enabled = false).canAutoSnooze(0))
    }
    @Test fun normalizingPolicyBounds() {
        assertEquals(SnoozePolicy(true, 15, 30, 10),
            SnoozePolicy(true, -5, 60, 50).normalized())
    }
    @Test fun independentTimerStateAndSnoozeCountdown() {
        val timer = AlarmEntry(3, 0, 0, "Timer", false, true, durationMs = 60000,
            remainingMs = 60000, endElapsed = 90000)
        assertTrue(timer.isTimer)
        assertEquals(30000L, timer.left(60000))
        assertEquals(0L, timer.left(95000))
        assertEquals(12000L, timer.copy(enabled = false, remainingMs = 12000).left(100000))
    }
    @Test fun widgetIgnoresTimersAndShowsPendingSnooze() {
        val alarm = AlarmEntry(1, 7, 0, "Alarm", false, false, snoozeDue = 150)
        val timer = AlarmEntry(2, 0, 0, "Timer", false, true, due = 110, durationMs = 1000)
        assertEquals(1, nextWidgetAlarm(listOf(alarm, timer), 100)?.id)
        assertEquals(150L, nextWidgetAlarm(listOf(alarm, timer), 100)!!.due)
        assertEquals(300L, nextWidgetAlarm(listOf(alarm.copy(enabled = true, due = 300, snoozeDue = 90)), 100)!!.due)
    }
}
