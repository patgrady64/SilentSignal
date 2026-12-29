package com.pgdevhouse.silentsignal

import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

class ArmAlarmTest {
    private fun at(hour: Int, minute: Int) = Calendar.getInstance().apply {
        clear()
        set(2026, Calendar.JANUARY, 10, hour, minute, 0)
    }

    @Test fun newAlarmIsEnabledAndScheduled() {
        val entry = AlarmEntry(1, 8, 0, "Wake up", false, false)
        val armed = SignalEngine.armAlarm(entry, at(7, 30).timeInMillis)
        assertTrue(armed.enabled)
        assertEquals(at(8, 0).timeInMillis, armed.due)
    }

    @Test fun editingADisabledAlarmReenablesItForItsNextTime() {
        val entry = AlarmEntry(17, 6, 15, "Morning", true, false, 0)
        val armed = SignalEngine.armAlarm(entry, at(8, 0).timeInMillis)
        val tomorrow = at(6, 15).apply { add(Calendar.DAY_OF_YEAR, 1) }.timeInMillis
        assertTrue(armed.enabled)
        assertEquals(17, armed.id)
        assertTrue(armed.daily)
        assertEquals("Morning", armed.label)
        assertEquals(tomorrow, armed.due)
    }
}
