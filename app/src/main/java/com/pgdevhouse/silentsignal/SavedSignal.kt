package com.pgdevhouse.silentsignal

import java.util.Calendar

/** A single saved slot. Existing alarms retain their original ID and wall-clock schedule. */
data class AlarmEntry(
    val id: Int, val hour: Int, val minute: Int, val label: String,
    val daily: Boolean, val enabled: Boolean, val due: Long = 0L,
    val notes: String = "", val repeatMask: Int = 0,
    val durationMs: Long = 0L, val remainingMs: Long = 0L, val endElapsed: Long = 0L,
    val snoozeDue: Long = 0L, val snoozeElapsed: Long = 0L, val autoCount: Int = 0,
    val snoozeOverride: SnoozePolicy? = null,
    val noteRevision: String = "",
    /** Only describes the pending snooze, never the next regular occurrence. */
    val snoozeCount: Int = 0,
    val noteSavedAt: Long = 0L
) {
    fun clearSnooze() = copy(snoozeDue = 0, snoozeElapsed = 0, autoCount = 0, snoozeCount = 0)

    fun withSnooze(event: AlertEvent, automatic: Boolean, wall: Long, elapsed: Long): AlarmEntry {
        require(id == event.id)
        return copy(snoozeDue = wall, snoozeElapsed = elapsed,
            autoCount = event.autoCount + if (automatic) 1 else 0,
            snoozeCount = event.snoozeCount + 1)
    }

    val isTimer get() = durationMs > 0L
    val recurring get() = !isTimer && (daily || repeatMask != 0)
    val snoozing get() = snoozeDue > 0L
    fun left(elapsed: Long): Long = if (enabled && isTimer)
        (endElapsed - elapsed).coerceAtLeast(0L) else remainingMs
    fun nextOccurrence(now: Long): Long {
        val time = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 1)
        }
        val days = repeatMask and 127
        if (!daily && days != 0) {
            while (days and (1 shl (time.get(Calendar.DAY_OF_WEEK) - 1)) == 0) {
                time.add(Calendar.DAY_OF_YEAR, 1)
                time.set(Calendar.HOUR_OF_DAY, hour)
                time.set(Calendar.MINUTE, minute)
            }
        }
        return time.timeInMillis
    }
    fun nextWidgetDue(now: Long): Long = listOf(due.takeIf { enabled } ?: 0L, snoozeDue)
        .filter { it > 0 && it >= now }.minOrNull() ?: 0L
}

data class SnoozePolicy(
    val enabled: Boolean = false,
    val afterSeconds: Int = 60,
    val minutes: Int = 5,
    /** Zero means unlimited automatic snoozes. Manual snoozes do not consume this count. */
    val maxAutomatic: Int = 3,
    val emergencyEnabled: Boolean = false,
    val emergencyAfter: Int = 3
) {
    fun normalized() = copy(afterSeconds = afterSeconds.coerceIn(15, 300),
        minutes = minutes.coerceIn(1, 30), maxAutomatic = maxAutomatic.coerceIn(0, 10),
        emergencyEnabled = emergencyEnabled && emergencyAfter in 1..10,
        emergencyAfter = emergencyAfter.coerceIn(1, 10))

    fun shouldSound(snoozes: Int) = emergencyEnabled && emergencyAfter in 1..10 && snoozes >= emergencyAfter
    fun canReachSoundAutomatically() = enabled && (maxAutomatic == 0 || maxAutomatic >= emergencyAfter)
    fun allowEnoughAutoSnoozes() = copy(enabled = true,
        maxAutomatic = if (maxAutomatic == 0) 0 else maxOf(maxAutomatic, emergencyAfter))

    fun canAutoSnooze(count: Int) = enabled && (maxAutomatic == 0 || count < maxAutomatic)
}

object SlotPolicy {
    const val FREE_LIMIT = 3
    fun canAdd(count: Int, pro: Boolean): Boolean = pro || count < FREE_LIMIT
}

data class AlertEvent(val id: Int, val label: String, val notes: String,
    val autoCount: Int, val token: String, val noteRevision: String = "",
    val snoozeCount: Int = autoCount)
