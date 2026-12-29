package com.pgdevhouse.silentsignal

import org.junit.Assert.*
import org.junit.Test

class AlarmCountdownTest {
    @Test fun remainingSecondsRoundUpAndDoNotBecomeNegative() {
        assertEquals(1L, alarmSecondsRemaining(1100, 1000))
        assertEquals(2L, alarmSecondsRemaining(2100, 1000))
        assertEquals(0L, alarmSecondsRemaining(1000, 1000))
        assertEquals(0L, alarmSecondsRemaining(999, 1000))
    }

    @Test fun countdownFormatsHoursMinutesAndSeconds() {
        assertEquals("02:14:09", formatAlarmCountdown(8049000L, 0L))
        assertEquals("00:00:00", formatAlarmCountdown(0L, 1000L))
    }

    @Test fun widgetChronometerBaseUsesElapsedRealtime() {
        assertEquals(18000L, alarmChronometerBase(100000L, 87000L, 5000L))
        assertEquals(5000L, alarmChronometerBase(100000L, 101000L, 5000L))
    }
}
