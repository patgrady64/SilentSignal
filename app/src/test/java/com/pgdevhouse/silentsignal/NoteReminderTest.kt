package com.pgdevhouse.silentsignal

import org.junit.Test

class NoteReminderTest {
    @Test fun dateSelectionRevisionIdentityAndDelivery() = checkNoteReminders()
    @Test fun simultaneousRemindersAndStaleVibrationControls() = checkReminderVibration()
}
