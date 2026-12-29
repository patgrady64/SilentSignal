package com.pgdevhouse.silentsignal

import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

class AlarmOrderTest {
    @Test fun defaultOrderMatchesPreviousIdSortAndMigratedTimer() {
        assertEquals(listOf(0, 1, 4, 7), normalizedAlarmOrder(emptyList(), listOf(7, 4, 0, 1)))
    }

    @Test fun editingAndNewItemsPreserveOrderAndDeletedIdsDisappear() {
        assertEquals(listOf(4, 0, 1, 9), normalizedAlarmOrder(listOf(4, 0, 7, 1, 4), listOf(1, 9, 0, 4)))
    }

    @Test fun dragMovesEitherDirectionWithoutChangingIds() {
        val order = listOf(1, 2, 3, 4)
        assertEquals(listOf(2, 3, 4, 1), moveAlarmToIndex(order, 1, 3))
        assertEquals(listOf(4, 1, 2, 3), moveAlarmToIndex(order, 4, 0))
        assertEquals(listOf(1, 3, 2, 4), moveAlarmToIndex(order, 3, 1))
        assertEquals(order, moveAlarmToIndex(order, 99, 0))
    }

    @Test fun targetIndexUsesOtherCardsCentersWithUnequalHeights() {
        val order = listOf(1, 2, 3, 4)
        val centers = mapOf(1 to 100f, 2 to 320f, 3 to 710f, 4 to 1000f)
        assertEquals(0, dragTargetIndex(order, 2, 50f, centers))
        assertEquals(1, dragTargetIndex(order, 2, 600f, centers))
        assertEquals(2, dragTargetIndex(order, 2, 800f, centers))
        assertEquals(3, dragTargetIndex(order, 2, 1100f, centers))
    }

    @Test fun weekdayRowsPreserveExistingCalendarBits() {
        assertEquals(listOf("Mon", "Tue", "Wed", "Thu", "Fri"), repeatDayRows[0].map { it.shortName })
        assertEquals(listOf("Sat", "Sun"), repeatDayRows[1].map { it.shortName })
        assertEquals(listOf(2, 4, 8, 16, 32, 64, 1), repeatDayRows.flatten().map { it.bit })
        assertEquals(127, repeatDayRows.flatten().sumOf { it.bit })
        val saturdayAndSunday = repeatDayRows[1].sumOf { it.bit }
        val alarm = AlarmEntry(1, 8, 0, "Weekend", false, true, repeatMask = saturdayAndSunday)
        val friday = Calendar.getInstance().apply { clear(); set(2026, Calendar.JANUARY, 9, 10, 0) }.timeInMillis
        val saturday = Calendar.getInstance().apply { clear(); set(2026, Calendar.JANUARY, 10, 8, 0) }.timeInMillis
        assertEquals(saturday, alarm.nextOccurrence(friday))
    }
}
