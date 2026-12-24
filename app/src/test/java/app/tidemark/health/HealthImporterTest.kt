package app.tidemark.health

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tidemark.data.Catalog
import app.tidemark.data.DayRepository
import app.tidemark.data.SettingsRepository
import app.tidemark.data.ShotRepository
import app.tidemark.data.db.ShotEntity
import app.tidemark.data.db.TidemarkDatabase
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class HealthImporterTest {

    private lateinit var db: TidemarkDatabase
    private lateinit var storeFile: File
    private lateinit var shots: ShotRepository
    private lateinit var importer: HealthImporter
    private val zone: ZoneId = ZoneId.of("UTC")

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, TidemarkDatabase::class.java)
            .allowMainThreadQueries().build()
        storeFile = File.createTempFile("health_settings", ".preferences_pb").also { it.delete() }
        val settings = SettingsRepository(PreferenceDataStoreFactory.create { storeFile })
        shots = ShotRepository(db)
        importer = HealthImporter(context, DayRepository(db), shots, settings)
    }

    @After
    fun tearDown() {
        db.close()
        storeFile.delete()
    }

    @Test
    fun `defaultStart with no shots falls back to 6 months before today`() = runTest {
        val today = LocalDate.of(2026, 6, 15)
        assertEquals(today.minusMonths(6), importer.defaultStart(today, zone))
    }

    @Test
    fun `defaultStart ignores future planned shots and falls back to 6 months`() = runTest {
        val today = LocalDate.of(2026, 6, 15)
        val futureMs = today.plusDays(7).atStartOfDay(zone).toInstant().toEpochMilli()
        shots.save(shot(atMs = futureMs, wasTaken = false))

        assertEquals(today.minusMonths(6), importer.defaultStart(today, zone))
    }

    @Test
    fun `defaultStart returns earliest taken shot date ignoring planned shots`() = runTest {
        val today = LocalDate.of(2026, 6, 15)
        val firstTaken = LocalDate.of(2026, 2, 10)
        val secondTaken = LocalDate.of(2026, 4, 1)
        val earlierPlanned = LocalDate.of(2026, 1, 1)
        val futurePlanned = LocalDate.of(2026, 7, 1)

        shots.save(shot(atMs = earlierPlanned.atStartOfDay(zone).toInstant().toEpochMilli(), wasTaken = false))
        shots.save(shot(atMs = secondTaken.atStartOfDay(zone).toInstant().toEpochMilli(), wasTaken = true))
        shots.save(shot(atMs = firstTaken.atStartOfDay(zone).toInstant().toEpochMilli(), wasTaken = true))
        shots.save(shot(atMs = futurePlanned.atStartOfDay(zone).toInstant().toEpochMilli(), wasTaken = false))

        assertEquals(firstTaken, importer.defaultStart(today, zone))
    }

    @Test
    fun `defaultStart clamps taken shot dated after today to today`() = runTest {
        val today = LocalDate.of(2026, 6, 15)
        val futureTakenMs = today.plusDays(3).atStartOfDay(zone).toInstant().toEpochMilli()
        shots.save(shot(atMs = futureTakenMs, wasTaken = true))

        assertEquals(today, importer.defaultStart(today, zone))
    }

    @Test
    fun `effectiveStart clamps to 30-day window when history permission is not granted`() {
        val to = LocalDate.of(2026, 6, 15)
        assertEquals(to.minusDays(29), HealthImporter.effectiveStart(LocalDate.of(2026, 1, 1), to, hasHistory = false))
        assertEquals(to.minusDays(10), HealthImporter.effectiveStart(to.minusDays(10), to, hasHistory = false))
        assertEquals(to, HealthImporter.effectiveStart(to.plusDays(5), to, hasHistory = false))
    }

    @Test
    fun `effectiveStart preserves older start date when history permission is granted`() {
        val to = LocalDate.of(2026, 6, 15)
        val older = LocalDate.of(2025, 11, 1)
        assertEquals(older, HealthImporter.effectiveStart(older, to, hasHistory = true))
        assertEquals(to, HealthImporter.effectiveStart(to.plusDays(5), to, hasHistory = true))
    }

    private fun shot(atMs: Long, wasTaken: Boolean) = ShotEntity(
        occurredAtEpochMs = atMs,
        zoneId = zone.id,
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
}
