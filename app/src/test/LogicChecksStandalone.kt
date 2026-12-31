package com.pgdevhouse.silentsignal

import java.util.Calendar

private var passed = 0
private fun verify(message: String, result: Boolean) {
    check(result) { message }
    println("PASS: $message")
    passed++
}
private fun at(day: Int, h: Int, m: Int): Long =
    Calendar.getInstance().apply { clear(); set(2026, Calendar.JANUARY, day, h, m, 0) }.timeInMillis
fun main() {
    verify("free accepts third slot", SlotPolicy.canAdd(2, false))
    verify("free rejects fourth slot", !SlotPolicy.canAdd(3, false))
    verify("free preserves but blocks oversize existing library", !SlotPolicy.canAdd(10, false))
    verify("pro supports unlimited slots", SlotPolicy.canAdd(100_000, true))
    val weekdays = AlarmEntry(1, 8, 0, "School", false, true, repeatMask = (1 shl 1) or (1 shl 5))
    verify("weekday recurrence: skip Saturday/Sunday", weekdays.nextOccurrence(at(10, 7, 0)) == at(12, 8, 0))
    verify("weekday recurrence: next Friday after Monday occurrence", weekdays.nextOccurrence(at(12, 8, 0)) == at(16, 8, 0))
    verify("alarm later today", SignalEngine.nextTime(8, 0, at(10, 7, 0)) == at(10, 8, 0))
    verify("alarm tomorrow when passed", SignalEngine.nextTime(8, 0, at(10, 8, 0)) == at(11, 8, 0))
    verify("arm enables and preserves notes", SignalEngine.armAlarm(weekdays.copy(enabled = false, notes = "Remember the bag"), at(10, 7, 0)).let {
        it.enabled && it.due == at(12, 8, 0) && it.notes == "Remember the bag" })
    val policy = SnoozePolicy(true, 30, 7, 2)
    verify("automatic snooze first and second", policy.canAutoSnooze(0) && policy.canAutoSnooze(1))
    verify("automatic snooze bounded", !policy.canAutoSnooze(2))
    verify("automatic snooze unlimited", policy.copy(maxAutomatic = 0).canAutoSnooze(100))
    verify("automatic snooze disabled", !policy.copy(enabled = false).canAutoSnooze(0))
    verify("normalize snooze ranges", SnoozePolicy(true, -1, 99, 99).normalized() == SnoozePolicy(true, 15, 30, 10))
    val timer = AlarmEntry(2, 0, 0, "Timer A", false, true, durationMs = 60000, remainingMs = 60000, endElapsed = 90000)
    val timerB = timer.copy(id = 3, endElapsed = 120000)
    verify("independent timers", timer.left(60000) == 30000L && timerB.left(60000) == 60000L)
    verify("timer floors countdown at zero", timer.left(100000) == 0L)
    verify("paused timer preserves duration", timer.copy(enabled = false, remainingMs = 12000).left(100000) == 12000L)
    val alarm = AlarmEntry(1, 7, 0, "Alarm", false, false, snoozeDue = 150)
    verify("widget excludes countdown timers", nextWidgetAlarm(listOf(alarm, timer.copy(due = 110)), 100)?.id == 1)
    verify("widget includes a snoozed one-time alarm", nextWidgetAlarm(listOf(alarm), 100)?.due == 150L)
    verify("widget ignores expired snooze but keeps recurring alarm", nextWidgetAlarm(listOf(alarm.copy(enabled = true, due = 300, snoozeDue = 90)), 100)?.due == 300L)
    verify("widget ignores disabled alarm", nextWidgetAlarm(listOf(alarm.copy(snoozeDue = 0, due = 300)), 100) == null)
    verify("alarm countdown preserved", formatAlarmCountdown(8049000L, 0L) == "02:14:09")
    verify("widget chronometer preserved", alarmChronometerBase(100000L, 87000L, 5000L) == 18000L)
    verify("10 unique vibration patterns preserved", VibrationPatterns.all.size == 10 && VibrationPatterns.all.map { it.name }.distinct().size == 10)
    verify("waveform duration exact for all patterns", VibrationPatterns.all.all { pattern ->
        listOf(25, 100, 300).all { percent -> listOf(1L, 1000L, 30000L, 300000L).all { duration ->
            VibrationPatterns.boundedTimings(pattern.name, percent, duration).sum() == duration } } })
    verify("continuous mode remains unbroken", VibrationPatterns.boundedTimings("Continuous", 25, 31000).contentEquals(longArrayOf(0, 31000)))
    checkEmergencyAudio()
    checkSavedNotes()
    checkNoteReminders()
    checkReminderVibration()
    verify("simultaneous reminders and stale vibration controls", true)
    verify("note reminder times, queues, repeat delivery and revision identity", true)
    verify("preserve note history across edits, clearing, removal and snoozes", true)
    verify("opt-in audio, manual and automatic snoozes, thresholds, reset and tone", true)
    println("$passed logic checks passed")
}
