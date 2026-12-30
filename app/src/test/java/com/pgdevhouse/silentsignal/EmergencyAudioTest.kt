package com.pgdevhouse.silentsignal

import org.junit.Test

class EmergencyAudioTest {
    @Test fun backupSoundAndSnoozeSequences() = checkEmergencyAudio()
    @Test fun savedNoteHistoryAndTimestamps() = checkSavedNotes()
}
