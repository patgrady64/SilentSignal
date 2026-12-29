package com.pgdevhouse.silentsignal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NextAlarmWidgetTest {
    private fun entry(id: Int, due: Long, enabled: Boolean = true) =
        AlarmEntry(id, 7, 30, "Alarm $id", false, enabled, due)

    @Test fun selectsEarliestUpcomingEnabledAlarm() {
        val selected = nextWidgetAlarm(listOf(entry(1, 150), entry(2, 120), entry(3, 110, false)), 100)
        assertEquals(2, selected?.id)
    }

    @Test fun ignoresDisabledOrPastAlarms() {
        assertNull(nextWidgetAlarm(listOf(entry(1, 99), entry(2, 110, false), entry(3, 0)), 100))
    }

    @Test fun acceptsAlarmDueExactlyNow() {
        assertEquals(1, nextWidgetAlarm(listOf(entry(1, 100)), 100)?.id)
    }

    @Test fun noAlarmWhenListEmpty() {
        assertNull(nextWidgetAlarm(emptyList(), 100))
    }
}
