package com.pgdevhouse.silentsignal

import org.junit.Assert.*
import org.junit.Test

class VibrationLengthTest {
    @Test fun pulseLengthChangesOnTimesOnly() {
        assertArrayEquals(longArrayOf(0, 250, 250, 250, 850), VibrationPatterns.scaledTimings("Pulse", 50))
        assertArrayEquals(longArrayOf(0, 1000, 250, 1000, 850), VibrationPatterns.scaledTimings("Pulse", 200))
        assertArrayEquals(VibrationPatterns.timingsFor("Pulse"), VibrationPatterns.scaledTimings("Pulse", 100))
    }

    @Test fun finiteAlertTruncatesToRequestedLength() {
        assertArrayEquals(longArrayOf(0, 500, 250, 250), VibrationPatterns.boundedTimings("Pulse", 100, 1000))
        assertArrayEquals(longArrayOf(0, 250), VibrationPatterns.boundedTimings("Pulse", 100, 250))
    }

    @Test fun continuousModeHasNoSilentGaps() {
        assertArrayEquals(longArrayOf(0, 31000), VibrationPatterns.boundedTimings("Continuous", 25, 31000))
    }

    @Test fun durationAndPulseLengthAreBounded() {
        assertArrayEquals(VibrationPatterns.scaledTimings("Pulse", 25), VibrationPatterns.scaledTimings("Pulse", 1))
        assertArrayEquals(VibrationPatterns.scaledTimings("Pulse", 300), VibrationPatterns.scaledTimings("Pulse", 600))
        assertEquals(300000L, VibrationPatterns.boundedTimings("SOS", 300, 900000).sum())
    }

    @Test fun allPatternsFinishAtExactDuration() {
        for (pattern in VibrationPatterns.all) {
            for (percent in listOf(25, 100, 300)) {
                for (ms in listOf(1L, 1000L, 30000L, 300000L)) {
                    val result = VibrationPatterns.boundedTimings(pattern.name, percent, ms)
                    assertEquals(ms, result.sum())
                    assertTrue(result.all { it >= 0 })
                    assertTrue(result.filterIndexed { i, _ -> i % 2 == 1 }.sum() > 0)
                }
            }
        }
    }
}
