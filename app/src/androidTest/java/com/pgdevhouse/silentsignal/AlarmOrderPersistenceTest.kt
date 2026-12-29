package com.pgdevhouse.silentsignal

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class AlarmOrderPersistenceTest {
    @Test fun displayOrderPersistsWithoutMutatingAlarmRecords() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val testName = "order_test_" + java.util.UUID.randomUUID()
        val isolated = object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String?, mode: Int) =
                super.getSharedPreferences(testName, mode)
        }
        val store = SignalStore(isolated)
        val alarm = """{"id":5,"hour":7,"minute":30,"label":"Wake","daily":false,"enabled":true,"due":987654,"repeatMask":62,"notes":"Test"}"""
        val timer = """{"id":6,"hour":0,"minute":0,"label":"Timer","daily":false,"enabled":true,"due":777777,"durationMs":300000,"remainingMs":300000,"endElapsed":555555}"""
        try {
            val original = "[$alarm,$timer]"
            store.prefs.edit().putBoolean("savedSlotsV2", true).putString("alarms", original).commit()
            assertEquals(listOf(5, 6), store.displayOrder())
            store.saveDisplayOrder(listOf(6, 5))
            val reopened = SignalStore(isolated)
            assertEquals(listOf(6, 5), reopened.displayOrder())
            assertEquals(original, reopened.prefs.getString("alarms", null))
            assertEquals(987654L, reopened.alarms().first { it.id == 5 }.due)
            assertEquals(62, reopened.alarms().first { it.id == 5 }.repeatMask)
            assertEquals(555555L, reopened.alarms().first { it.id == 6 }.endElapsed)

            // Simulate editing/firing (existing store replacement may reorder the JSON array).
            val edited = alarm.replace("Wake", "Edited")
            reopened.prefs.edit().putString("alarms", "[$timer,$edited]").commit()
            assertEquals(listOf(6, 5), reopened.displayOrder())
            // Delete the timer and append a new alarm.
            val newAlarm = alarm.replace("\"id\":5", "\"id\":9")
            reopened.prefs.edit().putString("alarms", "[$edited,$newAlarm]").commit()
            assertEquals(listOf(5, 9), reopened.displayOrder())
        } finally {
            store.prefs.edit().clear().commit()
        }
    }
}
