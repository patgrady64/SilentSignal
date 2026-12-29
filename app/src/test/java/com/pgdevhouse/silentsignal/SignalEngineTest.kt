package com.pgdevhouse.silentsignal

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class SignalEngineTest {
    private fun at(hour: Int, minute: Int) = Calendar.getInstance().apply {
        clear()
        set(2026, Calendar.JANUARY, 10, hour, minute, 0)
    }
    @Test fun schedulesLaterToday() {
        assertEquals(at(8, 0).timeInMillis, SignalEngine.nextTime(8, 0, at(7, 30).timeInMillis))
    }
    @Test fun schedulesTomorrowWhenTimeAlreadyPassed() {
        val tomorrow = at(7, 0).apply { add(Calendar.DAY_OF_YEAR, 1) }.timeInMillis
        assertEquals(tomorrow, SignalEngine.nextTime(7, 0, at(7, 30).timeInMillis))
    }
    @Test fun schedulesTomorrowWhenTimeMatchesNow() {
        val tomorrow = at(7, 0).apply { add(Calendar.DAY_OF_YEAR, 1) }.timeInMillis
        assertEquals(tomorrow, SignalEngine.nextTime(7, 0, at(7, 0).timeInMillis))
    }
}
