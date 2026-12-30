package com.pgdevhouse.silentsignal

// Also run by LogicChecksStandalone when Gradle isn't available.
internal fun checkEmergencyAudio() {
    val silent = SnoozePolicy(enabled = true)
    val audio = silent.copy(emergencyEnabled = true, emergencyAfter = 3)
    check((0..100).none(silent::shouldSound))
    for (n in 1..10) {
        val p = audio.copy(emergencyAfter = n)
        for (count in 0..11) check(p.shouldSound(count) == (count >= n))
        check(!p.copy(emergencyEnabled = false).shouldSound(n))
    }
    for (n in listOf(-1, 0, 11)) {
        check(!audio.copy(emergencyAfter = n).normalized().shouldSound(99))
    }
    val earlyStop = audio.copy(maxAutomatic = 2)
    check(!earlyStop.canReachSoundAutomatically())
    check(earlyStop.allowEnoughAutoSnoozes() == audio)
    val manualOnly = audio.copy(enabled = false)
    check(!manualOnly.canReachSoundAutomatically() && manualOnly.shouldSound(3))
    check(manualOnly.allowEnoughAutoSnoozes() == audio)
    val unlimited = audio.copy(maxAutomatic = 0)
    check(unlimited.canReachSoundAutomatically() && unlimited.allowEnoughAutoSnoozes() == unlimited)
    check(audio.copy(maxAutomatic = 8).allowEnoughAutoSnoozes().maxAutomatic == 8)

    val original = AlarmEntry(4, 7, 30, "Weekday", false, true, due = 9000,
        notes = "Bag", repeatMask = 62, snoozeOverride = audio)
    val other = original.copy(id = 5, snoozeOverride = silent)
    var pending = original
    for ((i, automatic) in listOf(false, true, true, false, true).withIndex()) {
        val fired = AlertEvent(pending.id, pending.label, pending.notes, pending.autoCount,
            "test", snoozeCount = pending.snoozeCount)
        pending = pending.clearSnooze().withSnooze(fired, automatic, 300L, 200L)
        check(pending.snoozeCount == i + 1)
        check(pending.autoCount == listOf(0, 1, 2, 2, 3)[i])
        check(audio.shouldSound(pending.snoozeCount) == (i >= 2))
        check(audio.canAutoSnooze(pending.autoCount) == (i < 4))
        check(other.snoozeCount == 0 && !other.snoozeOverride!!.shouldSound(pending.snoozeCount))
        check(pending.clearSnooze() == original)
    }
    check(SignalEngine.armAlarm(pending).let { it.snoozeCount == 0 && !it.snoozing })
    check(pending.copy(snoozeDue = 2000L, snoozeElapsed = 1500L).snoozeCount == 5)
    val samples = AlarmBeep.samples
    check(samples.size == AlarmBeep.RATE && samples.first().toInt() == 0 && samples.last().toInt() == 0)
    check(samples.any { it > 18000 } && samples.any { it < -18000 })
    check(samples.count { it.toInt() == 0 } >= samples.size / 2)
}

internal fun checkSavedNotes() {
    val source = AlarmEntry(7, 7, 30, "Briefing", true, true, due = 98765,
        notes = "Morning\nthoughts ☀", noteRevision = "a", noteSavedAt = 1234,
        snoozeDue = 234, snoozeElapsed = 345, autoCount = 1, snoozeCount = 2,
        snoozeOverride = SnoozePolicy(enabled = true, emergencyEnabled = true))
    val blank = source.copy(id = 8, notes = "", noteSavedAt = 0)
    val entries = listOf(source, blank)
    check(replacedNotes(entries, entries.reversed()).isEmpty())
    check(replacedNotes(entries, listOf(source.clearSnooze().copy(label = "Later"))).isEmpty())
    val edited = withEditedNote(source, "Updated")
    check(replacedNotes(entries, listOf(edited)) == listOf(source))
    check(replacedNotes(entries, listOf(withEditedNote(source, ""))) == listOf(source))
    check(replacedNotes(entries, emptyList()) == listOf(source))
    check(replacedNotes(listOf(blank), listOf(blank.copy(notes = "First"))).isEmpty())
    check(withEditedNote(edited, source.notes) == source)
    check(noteTimestamp(source.clearSnooze(), source, 9999) == 1234L)
    check(noteTimestamp(edited, source, 9999) == 9999L)
    check(noteTimestamp(source, null, 9999) == 9999L)
    check(noteTimestamp(source, source.copy(noteSavedAt = 0), 9999) == 0L)
    check(noteTimestamp(source.copy(notes = ""), source, 9999) == 0L)
    check(!source.displayedNote().matches(edited.copy(noteRevision = "b")))
}
