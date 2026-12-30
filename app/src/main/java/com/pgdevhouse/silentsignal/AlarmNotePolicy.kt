package com.pgdevhouse.silentsignal

/** Each saved slot has one note. A notification refers to its next scheduled occurrence. */
internal const val MAX_NOTE_LENGTH = 4000
internal data class ScheduledNote(val id: Int, val due: Long, val snoozed: Boolean)

internal fun scheduledNoteFor(entry: AlarmEntry): ScheduledNote? {
    val normal = entry.due.takeIf { entry.enabled && it > 0L }
    val snooze = entry.snoozeDue.takeIf { it > 0L }
    return when {
        snooze != null && (normal == null || snooze <= normal) -> ScheduledNote(entry.id, snooze, true)
        normal != null -> ScheduledNote(entry.id, normal, false)
        else -> null
    }
}

/** Prompt only when a future scheduled alert is being deliberately switched off. */
internal fun earlyNotePrompt(entry: AlarmEntry, now: Long): ScheduledNote? =
    scheduledNoteFor(entry)?.takeIf { entry.notes.isNotBlank() && it.due > now }

/** Keep a useful, prominent note at the top of Home without changing custom order. */
internal fun featuredNote(entries: List<AlarmEntry>): AlarmEntry? {
    val upcoming = entries.filter { it.notes.isNotBlank() && scheduledNoteFor(it) != null }
        .minByOrNull { scheduledNoteFor(it)!!.due }
    return upcoming ?: entries.firstOrNull { it.notes.isNotBlank() }
        ?: entries.filter { scheduledNoteFor(it) != null }.minByOrNull { scheduledNoteFor(it)!!.due }
        ?: entries.firstOrNull()
}

/** Notes-only edits must not modify deadlines, recurrence, timer state or other settings. */
internal fun withEditedNote(entry: AlarmEntry, note: String): AlarmEntry =
    entry.copy(notes = note.take(MAX_NOTE_LENGTH))

internal fun AlarmEntry.noteLabel(): String = label.ifBlank { if (isTimer) "Timer" else "Alarm" }

/** A dismissed note belongs to the specific saved note version it showed. */
internal data class DisplayedNote(val id: Int, val text: String, val revision: String) {
    fun matches(entry: AlarmEntry) = entry.id == id && entry.notes == text && entry.noteRevision == revision
    fun matches(event: AlertEvent) = event.id == id && event.notes == text && event.noteRevision == revision
}

internal fun AlarmEntry.displayedNote() = DisplayedNote(id, notes, noteRevision)
internal fun AlertEvent.displayedNote() = DisplayedNote(id, notes, noteRevision)

/** Keep revisions through scheduling changes; give changed, nonblank notes a fresh identity. */
internal fun retainNoteRevision(entry: AlarmEntry, previous: AlarmEntry?, newRevision: () -> String): AlarmEntry =
    entry.copy(noteRevision = when {
        entry.notes.isBlank() -> ""
        previous != null && previous.notes == entry.notes -> previous.noteRevision
        else -> newRevision()
    })

/** Clear only the saved note that was actually displayed, never a newly edited note. */
internal fun clearDisplayedNote(entry: AlarmEntry, shown: DisplayedNote): AlarmEntry =
    if (shown.matches(entry)) entry.copy(notes = "", noteRevision = "") else entry

/** Unknown times on older notes stay unknown until edited, even across a reboot. */
internal fun noteTimestamp(entry: AlarmEntry, previous: AlarmEntry?, now: Long): Long = when {
    entry.notes.isBlank() -> 0L
    entry.notes == previous?.notes -> previous.noteSavedAt
    else -> now
}

/** Ignore rescheduling, renaming, snoozes, reordering and unchanged saves. */
internal fun replacedNotes(previous: Collection<AlarmEntry>, saved: List<AlarmEntry>): List<AlarmEntry> {
    val latest = saved.associateBy { it.id }
    return previous.filter { it.notes.isNotBlank() && latest[it.id]?.notes != it.notes }
}
