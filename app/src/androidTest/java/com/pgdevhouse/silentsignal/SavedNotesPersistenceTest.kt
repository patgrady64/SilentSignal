package com.pgdevhouse.silentsignal

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import java.util.UUID

class SavedNotesPersistenceTest {
    @Test fun legacyNotesEditsClearsAndStandalonesSurviveReopening() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "history-test-" + UUID.randomUUID()
        val isolated = object : ContextWrapper(app) {
            override fun getSharedPreferences(n: String?, mode: Int) = super.getSharedPreferences(name, mode)
        }
        val store = SignalStore(isolated)
        try {
            store.prefs.edit().putString("alarms",
                """[{"id":1,"hour":7,"minute":0,"label":"First","daily":true,"enabled":false,"notes":"Old"}]""")
                .putString("snooze", """{"enabled":true,"max":2}""").commit()
            check(!store.snooze.emergencyEnabled)
            check(store.savedNotes().single().text == "Old")
            val original = store.alarms().single()
            val policy = SnoozePolicy(true, 30, 3, 2, true, 2)
            store.snooze = policy
            store.replace(original.copy(snoozeOverride = policy, autoCount = 1, snoozeCount = 2, snoozeDue = 345))
            store.updateNote(1, "Changed")
            store.updateNote(1, "Changed")
            store.saveQuickNote("Midnight\nIdea")
            val reopened = SignalStore(isolated)
            check(reopened.savedNotes().size == 3 && reopened.snooze == policy)
            val active = reopened.alarms().single()
            check(active.snoozeOverride == policy && active.snoozeCount == 2 && active.autoCount == 1)
            check(active.snoozeDue == 345L && active.noteSavedAt > 0L)
            reopened.deleteNote(active.displayedNote())
            val archived = reopened.savedNotes().first { it.text == "Old" }
            check(reopened.savedNotes().count { it.history } == 2)
            reopened.updateNote(archived.id, archived.text)
            check(reopened.alarms().single().snoozeCount == 2)
            reopened.removeSavedNote(archived)
            check(reopened.alarms().single().notes == "Old")
            reopened.saveAlarms(emptyList())
            check(reopened.savedNotes().count { it.history } == 2)
            check(reopened.savedNotes().single { !it.history }.text == "Midnight\nIdea")
        } finally { app.deleteSharedPreferences(name) }
    }
}
