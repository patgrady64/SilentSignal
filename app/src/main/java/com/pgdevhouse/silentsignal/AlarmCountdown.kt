package com.pgdevhouse.silentsignal

import java.util.Locale

/** Seconds remaining, rounded up so that the display reaches zero only when due. */
internal fun alarmSecondsRemaining(dueMillis: Long, nowMillis: Long): Long {
    val remaining = (dueMillis - nowMillis).coerceAtLeast(0L)
    return remaining / 1000L + if (remaining % 1000L == 0L) 0L else 1L
}

/** A stable HH:MM:SS display, even when hours exceed 24 after a clock change. */
internal fun formatAlarmCountdown(dueMillis: Long, nowMillis: Long): String {
    val seconds = alarmSecondsRemaining(dueMillis, nowMillis)
    return String.format(Locale.getDefault(), "%02d:%02d:%02d", seconds / 3600L, seconds / 60L % 60L, seconds % 60L)
}

/** Convert a scheduled wall-clock time to Android Chronometer's monotonic base. */
internal fun alarmChronometerBase(dueMillis: Long, nowWallMillis: Long, nowElapsedMillis: Long): Long =
    nowElapsedMillis + (dueMillis - nowWallMillis).coerceAtLeast(0L)

/** Base for the scheduled notification's native Android countdown.
 * Ordinary alarms use wall-clock time. Running timers and snoozes have their own
 * monotonic deadlines, so a wall-clock adjustment does not change their remaining time.
 * Legacy entries without an elapsed deadline fall back to their saved wall time.
 */
internal fun scheduledCountdownBase(
    entry: AlarmEntry, scheduled: ScheduledNote, nowWallMillis: Long, nowElapsedMillis: Long
): Long {
    val elapsedDeadline = when {
        scheduled.snoozed -> entry.snoozeElapsed
        entry.isTimer -> entry.endElapsed
        else -> 0L
    }
    return if (elapsedDeadline > 0L) elapsedDeadline.coerceAtLeast(nowElapsedMillis)
        else alarmChronometerBase(scheduled.due, nowWallMillis, nowElapsedMillis)
}
