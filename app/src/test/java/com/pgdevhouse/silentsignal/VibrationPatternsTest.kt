package com.pgdevhouse.silentsignal

import org.junit.Assert.*
import org.junit.Test

class VibrationPatternsTest {
    @Test fun allPatternsAreUniqueAndValid() {
        val patterns = VibrationPatterns.all
        assertEquals(10, patterns.size)
        assertEquals(patterns.size, patterns.map { it.name }.distinct().size)
        assertEquals(patterns.size, patterns.map { it.timings }.distinct().size)
        for (p in patterns) {
            assertEquals(0L, p.timings.first())
            assertTrue(p.timings.all { it >= 0L })
            assertTrue(p.timings.filterIndexed { i, _ -> i % 2 == 1 }.sum() > 0L)
            assertTrue(p.timings.sum() <= 6000L)
            assertArrayEquals(p.timings.toLongArray(), VibrationPatterns.timingsFor(p.name))
        }
    }

    @Test fun originalThreePatternsRemainUnchanged() {
        assertArrayEquals(longArrayOf(0, 500, 250, 500, 850), VibrationPatterns.timingsFor("Pulse"))
        assertArrayEquals(longArrayOf(0, 180, 140, 180, 140, 180, 750), VibrationPatterns.timingsFor("Short bursts"))
        assertArrayEquals(longArrayOf(0, 1300, 350), VibrationPatterns.timingsFor("Long buzz"))
    }

    @Test fun unknownPatternFallsBackSafely() {
        assertEquals("Pulse", VibrationPatterns.validName("unknown"))
        assertArrayEquals(VibrationPatterns.timingsFor("Pulse"), VibrationPatterns.timingsFor("unknown"))
    }
}
