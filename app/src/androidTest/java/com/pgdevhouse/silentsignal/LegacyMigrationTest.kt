package com.pgdevhouse.silentsignal

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class LegacyMigrationTest {
    @Test fun migrationKeepsAlarmIdsAndRunningTimer() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val testName = "migration_test_" + java.util.UUID.randomUUID()
        val isolated = object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String?, mode: Int) =
                super.getSharedPreferences(testName, mode)
        }
        val store = SignalStore(isolated)
        try {
            store.prefs.edit().putString("alarms",
                """[{"id":5,"hour":7,"minute":30,"label":"Wake","daily":true,"enabled":true,"due":987654}]""")
                .putLong("duration", 300000L).putLong("remaining", 300000L)
                .putLong("endElapsed", 500000L).putLong("endWall", 700000L)
                .putInt("nextId", 2).commit()
            val entries = store.alarms()
            assertEquals(2, entries.size)
            assertEquals("Wake", entries.first { it.id == 5 }.label)
            assertEquals(987654L, entries.first { it.id == 5 }.due)
            val timer = entries.first { it.id == 0 }
            assertTrue(timer.isTimer)
            assertTrue(timer.enabled)
            assertEquals(500000L, timer.endElapsed)
            assertEquals(2, store.alarms().size)
            assertEquals(6, store.nextId())
        } finally { store.prefs.edit().clear().commit() }
    }
}
