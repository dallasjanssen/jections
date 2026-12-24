package app.jections.reminders

import android.app.AlarmManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.jections.data.Catalog
import app.jections.data.SettingsRepository
import app.jections.data.ShotRepository
import app.jections.data.db.ShotEntity
import app.jections.data.db.JectionsDatabase
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import java.io.File

@RunWith(RobolectricTestRunner::class)
class ReminderSchedulerTest {

    private lateinit var context: Context
    private lateinit var db: JectionsDatabase
    private lateinit var storeFile: File
    private lateinit var shots: ShotRepository
    private lateinit var settings: SettingsRepository
    private lateinit var scheduler: ReminderScheduler
    private lateinit var shadowAlarms: ShadowAlarmManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, JectionsDatabase::class.java)
            .allowMainThreadQueries().build()
        storeFile = File.createTempFile("reminder_settings", ".preferences_pb").also { it.delete() }
        settings = SettingsRepository(PreferenceDataStoreFactory.create { storeFile })
        shots = ShotRepository(db)
        scheduler = ReminderScheduler(context, shots, settings)
        shadowAlarms = shadowOf(context.getSystemService(AlarmManager::class.java))
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    @After
    fun tearDown() {
        db.close()
        storeFile.delete()
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    @Test
    fun `nextReminderAt returns null when reminders are disabled`() = runTest {
        val now = 1_800_000_000_000L
        shots.save(shot(atMs = now + 2 * DAY_MS, wasTaken = false))
        settings.updateReminder { it.copy(enabled = false, leadTimeMinutes = 60) }

        assertNull(scheduler.nextReminderAt(now))
    }

    @Test
    fun `nextReminderAt returns null when there are no shots`() = runTest {
        settings.updateReminder { it.copy(enabled = true, leadTimeMinutes = 60) }

        assertNull(scheduler.nextReminderAt(1_800_000_000_000L))
    }

    @Test
    fun `nextReminderAt returns null when next shot is past due or within lead time`() = runTest {
        val now = 1_800_000_000_000L
        settings.updateReminder { it.copy(enabled = true, leadTimeMinutes = 60) }

        // Past due planned shot
        val pastId = shots.save(shot(atMs = now - 30 * MIN_MS, wasTaken = false))
        assertNull(scheduler.nextReminderAt(now))

        // Due within lead time (30 min away, lead time 60 min -> reminder time is in the past)
        shots.delete(listOf(pastId))
        shots.save(shot(atMs = now + 30 * MIN_MS, wasTaken = false))
        assertNull(scheduler.nextReminderAt(now))
    }

    @Test
    fun `nextReminderAt subtracts lead time for upcoming planned shot`() = runTest {
        val now = 1_800_000_000_000L
        val dueAt = now + 2 * DAY_MS
        shots.save(shot(atMs = dueAt, wasTaken = false))
        settings.updateReminder { it.copy(enabled = true, leadTimeMinutes = 90) }

        assertEquals(dueAt - 90 * MIN_MS, scheduler.nextReminderAt(now))
    }

    @Test
    fun `reschedule schedules exact and inexact alarms and cancels when disabled`() = runTest {
        val dueAt = System.currentTimeMillis() + 3 * DAY_MS
        val leadMin = 45
        shots.save(shot(atMs = dueAt, wasTaken = false))
        settings.updateReminder { it.copy(enabled = true, leadTimeMinutes = leadMin) }

        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        scheduler.reschedule()
        val exact = shadowAlarms.scheduledAlarms.singleOrNull()
        assertNotNull(exact)
        assertEquals(dueAt - leadMin * MIN_MS, exact!!.triggerAtTime)
        assertTrue(exact.allowWhileIdle)

        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        scheduler.reschedule()
        val inexact = shadowAlarms.scheduledAlarms.singleOrNull()
        assertNotNull(inexact)
        assertEquals(dueAt - leadMin * MIN_MS, inexact!!.triggerAtTime)
        assertTrue(inexact.allowWhileIdle)

        settings.updateReminder { it.copy(enabled = false) }
        scheduler.reschedule()
        assertTrue(shadowAlarms.scheduledAlarms.isEmpty())
    }

    @Test
    fun `RescheduleReceiver ignores unknown and null actions`() {
        // Non-JectionsApp context ensures that if the receiver did not return early,
        // casting context.applicationContext to JectionsApp would throw immediately.
        val nonAppContext = object : ContextWrapper(context) {
            override fun getApplicationContext(): Context = this
        }
        val receiver = RescheduleReceiver()

        receiver.onReceive(nonAppContext, Intent("com.example.SPOOFED_ACTION"))
        receiver.onReceive(nonAppContext, Intent())
        assertTrue(shadowAlarms.scheduledAlarms.isEmpty())
    }

    private fun shot(atMs: Long, wasTaken: Boolean) = ShotEntity(
        occurredAtEpochMs = atMs,
        zoneId = "UTC",
        wasTaken = wasTaken,
        medicationId = null,
        medicationName = "Zepbound",
        typeId = Catalog.TIRZEPATIDE,
        dosageStrengthMg = 5.0,
        dosageColorHex = "#2BA59B",
        injectionSiteId = null,
        siteName = null,
        painLevel = null,
        notes = "",
        createdAtEpochMs = atMs,
        updatedAtEpochMs = atMs,
    )

    companion object {
        private const val MIN_MS = 60_000L
        private const val DAY_MS = 86_400_000L
    }
}
