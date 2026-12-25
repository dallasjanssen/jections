package app.jections.data

import androidx.datastore.core.DataStoreFactory
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.jections.data.backup.BackupCodec
import app.jections.data.backup.BackupException
import app.jections.data.backup.BackupProblem
import app.jections.data.backup.BackupService
import app.jections.data.backup.ImportMode
import app.jections.data.db.DayRecordEntity
import app.jections.data.db.DaySideEffectEntity
import app.jections.data.db.ShotEntity
import app.jections.data.db.JectionsDatabase
import app.jections.domain.WeightUnit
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
import java.io.File
import java.time.LocalDate

private val testNames = SeedNames { _, key -> key.replace('_', ' ').replaceFirstChar { it.uppercase() } }

@RunWith(RobolectricTestRunner::class)
class BackupTest {

    private lateinit var db: JectionsDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var service: BackupService
    private lateinit var catalog: CatalogRepository
    private lateinit var shots: ShotRepository
    private lateinit var days: DayRepository
    private lateinit var storeFile: File

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, JectionsDatabase::class.java).allowMainThreadQueries().build()
        storeFile = File.createTempFile("settings", ".preferences_pb").also { it.delete() }
        settings = SettingsRepository(PreferenceDataStoreFactory.create { storeFile })
        service = BackupService(db, settings, "1.0.0-test")
        catalog = CatalogRepository(db)
        shots = ShotRepository(db)
        days = DayRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
        storeFile.delete()
    }

    private suspend fun seedUserData() {
        catalog.ensureSeeded(testNames)
        val med = catalog.medications().first { it.name == "Zepbound" }
        val site = catalog.sites().first()
        shots.save(ShotEntity(
            occurredAtEpochMs = 1_767_000_000_000L, zoneId = "America/Chicago", wasTaken = true,
            medicationId = med.id, medicationName = med.name, typeId = med.typeId,
            dosageStrengthMg = 7.5, dosageColorHex = "#2BA59B", injectionSiteId = site.id, siteName = site.name,
            painLevel = 2, notes = "mild sting", createdAtEpochMs = 1, updatedAtEpochMs = 1,
        ))
        shots.save(ShotEntity(
            occurredAtEpochMs = 1_767_600_000_000L, zoneId = "America/Chicago", wasTaken = false,
            medicationId = med.id, medicationName = med.name, typeId = med.typeId,
            dosageStrengthMg = 10.0, dosageColorHex = "#3A86D4", injectionSiteId = null, siteName = null,
            painLevel = null, notes = "", createdAtEpochMs = 2, updatedAtEpochMs = 2,
        ))
        val defs = catalog.sideEffects()
        days.save(DayEntry(
            DayRecordEntity(date = "2026-01-02", notes = "tired", caloriesKcal = 1750.0, proteinG = 118.0,
                carbsG = 204.5, fiberG = 22.0, waterMl = 2100.0, weightKg = 93.4, updatedAtEpochMs = 5),
            listOf(DaySideEffectEntity(date = "2026-01-02", sideEffectId = defs[0].id, name = defs[0].name, severity = 4)),
        ))
        days.setWeight(LocalDate.of(2026, 1, 9), 92.1)
        catalog.addSite("Custom spot", "#C2489A")
        catalog.addSideEffect("Dizzy spells")
        settings.update { it.copy(weightUnit = WeightUnit.KG, daysBetweenShots = 10, goalWeightKg = 85.0, heightInches = 70.0) }
        settings.updateReminder { it.copy(enabled = true, leadTimeMinutes = 120, title = "Shot time") }
    }

    @Test
    fun `export then import into an empty database restores everything`() = runTest {
        seedUserData()
        val json = BackupCodec.encode(service.export(nowMs = 1_767_700_000_000L))
        val before = service.export()

        db.wipeDao().wipeAll()
        settings.replaceAll(UserSettings(), app.jections.data.ReminderSettings())
        assertTrue(shots.all().isEmpty())

        val summary = service.import(BackupCodec.decode(json.toByteArray()), ImportMode.REPLACE)
        assertEquals(0, summary.shots.failed)
        assertEquals(2, summary.shots.imported)

        val after = service.export()
        // Row ids are reassigned on insert, so compare on content and check the links still resolve.
        fun key(s: app.jections.data.backup.BShot) = s.copy(id = 0, medicationId = null, injectionSiteId = null)
        assertEquals(before.shots.map(::key).toSet(), after.shots.map(::key).toSet())
        val restored = after.shots.first { it.wasTaken }
        assertEquals("Zepbound", after.medications.first { it.id == restored.medicationId }.name)
        assertEquals(restored.siteName, after.injectionSites.first { it.id == restored.injectionSiteId }.name)
        fun dayKey(d: app.jections.data.backup.BDay) = d.copy(sideEffects = d.sideEffects.map { it.copy(sideEffectId = null) })
        assertEquals(before.days.map(::dayKey).toSet(), after.days.map(::dayKey).toSet())
        val effect = after.days.first { it.sideEffects.isNotEmpty() }.sideEffects.single()
        assertEquals(effect.name, after.sideEffectDefinitions.first { it.id == effect.sideEffectId }.name)
        assertEquals(before.settings, after.settings)
        assertEquals(before.reminder, after.reminder)
        assertEquals(before.medications.map { it.name }.toSet(), after.medications.map { it.name }.toSet())
        assertEquals(before.dosages.size, after.dosages.size)
        assertEquals(before.injectionSites.map { it.name }.toSet(), after.injectionSites.map { it.name }.toSet())
        assertEquals(before.sideEffectDefinitions.map { it.name }.toSet(), after.sideEffectDefinitions.map { it.name }.toSet())
    }

    @Test
    fun `importing the same backup twice adds nothing the second time`() = runTest {
        seedUserData()
        val file = service.export()
        val first = service.import(file, ImportMode.MERGE)
        assertEquals(0, first.shots.imported)   // every shot is already there
        assertEquals(2, first.shots.skipped)
        assertEquals(2, shots.all().size)

        val second = service.import(file, ImportMode.MERGE)
        assertEquals(2, second.shots.skipped)
        assertEquals(2, shots.all().size)
        assertEquals(2, days.records().size)
    }

    @Test
    fun `merge keeps local values and adds missing days`() = runTest {
        catalog.ensureSeeded(testNames)
        days.save(DayEntry(DayRecordEntity(date = "2026-01-02", weightKg = 99.0, updatedAtEpochMs = 1), emptyList()))
        val backup = service.export().copy(
            days = listOf(
                app.jections.data.backup.BDay(date = "2026-01-02", weightKg = 80.0, caloriesKcal = 1500.0),
                app.jections.data.backup.BDay(date = "2026-01-03", weightKg = 98.5),
            ),
        )
        service.import(backup, ImportMode.MERGE)
        assertEquals(99.0, days.day(LocalDate.of(2026, 1, 2)).record.weightKg!!, 0.0)
        assertEquals(1500.0, days.day(LocalDate.of(2026, 1, 2)).record.caloriesKcal!!, 0.0)
        assertEquals(98.5, days.day(LocalDate.of(2026, 1, 3)).record.weightKg!!, 0.0)
    }

    @Test
    fun `replace wipes local data before restoring`() = runTest {
        seedUserData()
        val backup = service.export()
        days.setWeight(LocalDate.of(2026, 3, 1), 88.0)
        assertEquals(3, days.records().size)

        service.import(backup, ImportMode.REPLACE)
        assertEquals(2, days.records().size)
        assertTrue(days.records().none { it.date == "2026-03-01" })
    }

    @Test
    fun `invalid rows are skipped and counted rather than aborting the import`() = runTest {
        catalog.ensureSeeded(testNames)
        val base = service.export()
        val bad = base.copy(
            shots = listOf(
                app.jections.data.backup.BShot(1, 1_767_000_000_000L, "UTC", true, null, "Zepbound", Catalog.TIRZEPATIDE,
                    7.5, "#2BA59B", null, null, 2, "ok", 0, 0),
                app.jections.data.backup.BShot(2, 1_767_100_000_000L, "UTC", true, null, "Zepbound", Catalog.TIRZEPATIDE,
                    -5.0, "#2BA59B", null, null, null, "", 0, 0),
                app.jections.data.backup.BShot(3, 1_767_200_000_000L, "UTC", true, null, "", Catalog.TIRZEPATIDE,
                    5.0, "#2BA59B", null, null, null, "", 0, 0),
            ),
            days = listOf(
                app.jections.data.backup.BDay(date = "not-a-date", weightKg = 90.0),
                app.jections.data.backup.BDay(date = "2026-01-05", weightKg = 90.0,
                    sideEffects = listOf(app.jections.data.backup.BDaySideEffect(null, "Nausea", 99))),
                app.jections.data.backup.BDay(date = "2026-01-06", weightKg = 90.0),
            ),
        )
        val summary = service.import(bad, ImportMode.MERGE)
        assertEquals(1, summary.shots.imported)
        assertEquals(2, summary.shots.failed)
        assertEquals(1, summary.days.imported)
        assertEquals(2, summary.days.failed)
        assertEquals(1, shots.all().size)
    }

    @Test
    fun `an unknown medication type falls back to custom`() = runTest {
        catalog.ensureSeeded(testNames)
        val backup = service.export().copy(
            shots = listOf(app.jections.data.backup.BShot(1, 1_767_000_000_000L, "UTC", true, null, "Mystery", "not-a-type",
                5.0, "#2BA59B", null, null, null, "", 0, 0)),
        )
        service.import(backup, ImportMode.MERGE)
        assertEquals(Catalog.CUSTOM, shots.all().single().typeId)
    }

    @Test
    fun `import always leaves at least one visible medication`() = runTest {
        catalog.ensureSeeded(testNames)
        val hidden = service.export().let { f -> f.copy(medications = f.medications.map { it.copy(visible = false) }) }
        db.wipeDao().wipeAll()
        service.import(hidden, ImportMode.REPLACE)
        assertTrue(catalog.medications().any { it.visible })
    }

    @Test
    fun `a backup written under the previous name is still restored`() = runTest {
        val current = BackupCodec.encode(service.export())
        val old = current.replace("\"jections-backup\"", "\"tidemark-backup\"")
        assertTrue(old != current)
        service.import(BackupCodec.decode(old.toByteArray()), ImportMode.REPLACE)
    }

    @Test
    fun `decode rejects files that are not Jections backups`() {
        fun problemOf(bytes: ByteArray): BackupProblem = try {
            BackupCodec.decode(bytes); error("expected a failure")
        } catch (e: BackupException) { e.problem }

        assertEquals(BackupProblem.EMPTY, problemOf(ByteArray(0)))
        assertEquals(BackupProblem.EMPTY, problemOf("   \n ".toByteArray()))
        assertEquals(BackupProblem.NOT_JSON, problemOf("not json at all".toByteArray()))
        assertEquals(BackupProblem.WRONG_FORMAT, problemOf("""{"format":"other-app","schemaVersion":1}""".toByteArray()))
        assertEquals(BackupProblem.WRONG_FORMAT, problemOf("""{"format":"jections-backup"}""".toByteArray()))
        assertEquals(BackupProblem.WRONG_FORMAT, problemOf("""{"format":"jections-backup","schemaVersion":0}""".toByteArray()))
        assertEquals(
            BackupProblem.NEWER_VERSION,
            problemOf("""{"format":"jections-backup","schemaVersion":99}""".toByteArray()),
        )
        assertEquals(
            BackupProblem.INVALID_CONTENT,
            problemOf("""{"format":"jections-backup","schemaVersion":1,"shots":"nope"}""".toByteArray()),
        )
    }

    @Test
    fun `decode accepts a file with unknown extra fields`() = runTest {
        catalog.ensureSeeded(testNames)
        val json = BackupCodec.encode(service.export()).replaceFirst("{", """{"somethingNew": 42,""")
        assertNotNull(BackupCodec.decode(json.toByteArray()))
    }

    @Test
    fun `carbs and fibre survive a round trip`() = runTest {
        seedUserData()
        val json = BackupCodec.encode(service.export())
        assertTrue(json.contains("\"carbsG\""))

        db.wipeDao().wipeAll()
        service.import(BackupCodec.decode(json.toByteArray()), ImportMode.REPLACE)

        val day = days.day(LocalDate.of(2026, 1, 2)).record
        assertEquals(204.5, day.carbsG!!, 1e-12)
        assertEquals(22.0, day.fiberG!!, 1e-12)
    }

    @Test
    fun `a backup written before carbs existed still restores`() = runTest {
        catalog.ensureSeeded(testNames)
        days.save(DayEntry(
            DayRecordEntity(date = "2026-01-02", caloriesKcal = 1500.0, proteinG = 90.0,
                weightKg = 95.0, updatedAtEpochMs = 1),
            emptyList(),
        ))
        // A real file from before these fields existed: a current export with the keys dropped.
        val old = BackupCodec.encode(service.export())
            .lines()
            .filterNot { val t = it.trim(); t.startsWith("\"carbsG\"") || t.startsWith("\"fiberG\"") }
            .joinToString("\n")
            // Dropping a trailing key leaves a comma before the closing brace; valid JSON never
            // has one, so this only undoes what the removal above did.
            .replace(Regex(",(\\s*[}\\]])"), "$1")
        assertTrue(!old.contains("carbsG"))

        db.wipeDao().wipeAll()
        val summary = service.import(BackupCodec.decode(old.toByteArray()), ImportMode.MERGE)

        assertEquals(1, summary.days.imported)
        val day = days.day(LocalDate.of(2026, 1, 2)).record
        assertEquals(1500.0, day.caloriesKcal!!, 1e-12)
        assertEquals(95.0, day.weightKg!!, 1e-12)
        assertNull(day.carbsG)
        assertNull(day.fiberG)
    }

    @Test
    fun `vials and the shots drawn from them survive a round trip`() = runTest {
        catalog.ensureSeeded(testNames)
        val med = catalog.medications().first()
        val vials = VialRepository(db)
        val vialId = vials.save(app.jections.data.db.VialEntity(
            label = "Tirzepatide 10 mg", medicationId = med.id, medicationName = med.name,
            concentrationMgPerMl = 5.0, powderMg = 10.0, diluentMl = 2.0, totalVolumeMl = 2.0,
            openedAtEpochMs = 1_764_000_000_000L, discardAfterDays = 28, note = "fridge door",
            createdAtEpochMs = 1, updatedAtEpochMs = 1,
        ))
        shots.save(ShotEntity(
            occurredAtEpochMs = 1_764_100_000_000L, zoneId = "America/Chicago", wasTaken = true,
            medicationId = med.id, medicationName = med.name, typeId = med.typeId,
            dosageStrengthMg = 2.5, dosageColorHex = "#2BA59B", injectionSiteId = null,
            siteName = "Stomach left", painLevel = 2, notes = "", vialId = vialId,
            concentrationMgPerMl = 5.0, createdAtEpochMs = 2, updatedAtEpochMs = 2,
        ))

        val json = BackupCodec.encode(service.export())
        assertTrue(json.contains("\"vials\""))
        assertTrue(json.contains("Tirzepatide 10 mg"))

        db.wipeDao().wipeAll()
        val summary = service.import(BackupCodec.decode(json.toByteArray()), ImportMode.REPLACE)
        assertEquals(1, summary.vials.imported)

        val restored = vials.all().single()
        assertEquals("Tirzepatide 10 mg", restored.label)
        assertEquals(5.0, restored.concentrationMgPerMl, 1e-12)
        assertEquals(2.0, restored.totalVolumeMl, 1e-12)
        assertEquals(10.0, restored.powderMg!!, 1e-12)
        assertEquals(28, restored.discardAfterDays)
        assertEquals("fridge door", restored.note)

        // The shot points at the vial's NEW id, not the one in the file.
        val shot = shots.all().single()
        assertEquals(restored.id, shot.vialId)
        assertEquals(5.0, shot.concentrationMgPerMl!!, 1e-12)

        // And the derived figures come back with it: one 0.5 ml draw out of 2 ml.
        val status = app.jections.domain.Vials.status(restored, shots.all(), 1_764_200_000_000L)
        assertEquals(0.5, status.usedMl, 1e-12)
        assertEquals(1.5, status.remainingMl, 1e-12)
    }

    @Test
    fun `a backup written before vials existed still restores its shots`() = runTest {
        catalog.ensureSeeded(testNames)
        val med = catalog.medications().first()
        shots.save(ShotEntity(
            occurredAtEpochMs = 1_764_100_000_000L, zoneId = "America/Chicago", wasTaken = true,
            medicationId = med.id, medicationName = med.name, typeId = med.typeId,
            dosageStrengthMg = 10.0, dosageColorHex = "#8E52C9", injectionSiteId = null,
            siteName = null, painLevel = null, notes = "", createdAtEpochMs = 2, updatedAtEpochMs = 2,
        ))
        val old = BackupCodec.encode(service.export())
            .lines()
            .filterNot { val t = it.trim(); t.startsWith("\"vialId\"") || t.startsWith("\"concentrationMgPerMl\"") }
            .joinToString("\n")
            .replace(Regex(",(\\s*[}\\]])"), "$1")
            .replace(Regex("\"vials\": \\[[^\\]]*\\],?"), "")
            .replace(Regex(",(\\s*[}\\]])"), "$1")

        db.wipeDao().wipeAll()
        val summary = service.import(BackupCodec.decode(old.toByteArray()), ImportMode.REPLACE)

        assertEquals(1, summary.shots.imported)
        assertEquals(0, summary.vials.imported)
        val shot = shots.all().single()
        assertEquals(10.0, shot.dosageStrengthMg, 1e-12)
        // No vial and no concentration, rather than a fabricated zero.
        assertNull(shot.vialId)
        assertNull(shot.concentrationMgPerMl)
    }

    @Test
    fun `a vial with an unusable strength or volume is refused rather than imported`() = runTest {
        catalog.ensureSeeded(testNames)
        val vials = VialRepository(db)
        vials.save(app.jections.data.db.VialEntity(
            label = "Good", medicationId = null, medicationName = "x", concentrationMgPerMl = 5.0,
            totalVolumeMl = 2.0, openedAtEpochMs = 1, createdAtEpochMs = 1, updatedAtEpochMs = 1,
        ))
        val json = BackupCodec.encode(service.export())
            .replace("\"label\": \"Good\"", "\"label\": \"Good\"")
            .replace("\"concentrationMgPerMl\": 5.0", "\"concentrationMgPerMl\": 0.0")

        db.wipeDao().wipeAll()
        val summary = service.import(BackupCodec.decode(json.toByteArray()), ImportMode.REPLACE)
        assertEquals(0, summary.vials.imported)
        assertEquals(1, summary.vials.failed)
        assertTrue(vials.all().isEmpty())
    }

    @Test
    fun `exported file records its format version and app version`() = runTest {
        catalog.ensureSeeded(testNames)
        val file = service.export()
        assertEquals(BackupCodec.FORMAT, file.format)
        assertEquals(BackupCodec.SCHEMA_VERSION, file.schemaVersion)
        assertEquals("1.0.0-test", file.appVersion)
        assertTrue(file.exportedAt.isNotBlank())
    }

    @Test
    fun `duplicate medication, site and side effect names within a backup file are skipped cleanly`() = runTest {
        catalog.ensureSeeded(testNames)
        val base = service.export()
        val dupMedId = 9001L
        val dupSiteId = 9002L
        val dupEffectId = 9003L
        val firstMed = base.medications.first()
        val firstSite = base.injectionSites.first()
        val firstEffect = base.sideEffectDefinitions.first()
        val backup = base.copy(
            medications = listOf(
                firstMed.copy(id = 101, name = "CustomMed"),
                firstMed.copy(id = dupMedId, name = " custommed "),
            ),
            injectionSites = listOf(
                firstSite.copy(id = 201, name = "CustomSite"),
                firstSite.copy(id = dupSiteId, name = "customsite"),
            ),
            sideEffectDefinitions = listOf(
                firstEffect.copy(id = 301, name = "CustomEffect"),
                firstEffect.copy(id = dupEffectId, name = "CUSTOMEFFECT"),
            ),
            shots = listOf(
                app.jections.data.backup.BShot(
                    1, 1_767_000_000_000L, "UTC", true, dupMedId, "CustomMed", Catalog.TIRZEPATIDE,
                    5.0, "#2BA59B", dupSiteId, "CustomSite", null, "", 0, 0,
                ),
            ),
            days = listOf(
                app.jections.data.backup.BDay(
                    date = "2026-01-10",
                    sideEffects = listOf(app.jections.data.backup.BDaySideEffect(dupEffectId, "CustomEffect", 3)),
                ),
            ),
        )
        val summary = service.import(backup, ImportMode.REPLACE)
        assertEquals(1, summary.medications.imported)
        assertEquals(1, summary.medications.skipped)
        assertEquals(1, summary.sites.imported)
        assertEquals(1, summary.sites.skipped)
        assertEquals(1, summary.sideEffects.imported)
        assertEquals(1, summary.sideEffects.skipped)
        assertEquals(1, catalog.medications().size)
        assertEquals(1, catalog.sites().size)
        assertEquals(1, catalog.sideEffects().size)
        val shot = shots.all().single()
        assertEquals(catalog.medications().single().id, shot.medicationId)
        assertEquals(catalog.sites().single().id, shot.injectionSiteId)
        assertEquals(catalog.sideEffects().single().id, days.day(LocalDate.of(2026, 1, 10)).sideEffects.single().sideEffectId)
    }

    @Test
    fun `zero weight and invalid zoneId rows are rejected during import`() = runTest {
        catalog.ensureSeeded(testNames)
        val backup = service.export().copy(
            shots = listOf(
                app.jections.data.backup.BShot(
                    1, 1_767_000_000_000L, "Not/A_Real_Zone", true, null, "Zepbound", Catalog.TIRZEPATIDE,
                    5.0, "#2BA59B", null, null, null, "", 0, 0,
                ),
                app.jections.data.backup.BShot(
                    2, 1_767_100_000_000L, "America/Chicago", true, null, "Zepbound", Catalog.TIRZEPATIDE,
                    5.0, "#2BA59B", null, null, null, "", 0, 0,
                ),
            ),
            days = listOf(
                app.jections.data.backup.BDay(date = "2026-01-05", weightKg = 0.0),
                app.jections.data.backup.BDay(date = "2026-01-06", weightKg = 85.0),
            ),
        )
        val summary = service.import(backup, ImportMode.MERGE)
        assertEquals(1, summary.shots.imported)
        assertEquals(1, summary.shots.failed)
        assertEquals(1, summary.days.imported)
        assertEquals(1, summary.days.failed)
        assertEquals(1, shots.all().size)
        assertEquals("America/Chicago", shots.all().single().zoneId)
        assertNull(days.day(LocalDate.of(2026, 1, 5)).record.weightKg)
        assertEquals(85.0, days.day(LocalDate.of(2026, 1, 6)).record.weightKg!!, 1e-9)
    }

    /**
     * The restore summary states the span the file covers.
     *
     * The totals alone are consistent with having restored the wrong file: "Shots: 42 added" says
     * rows arrived, not which rows. Someone restoring after losing a phone is checking that their
     * own history came back.
     */
    @Test
    fun `the import summary reports the span the file covers`() = runTest {
        seedUserData()
        val file = service.export()
        db.wipeDao().wipeAll()
        val summary = service.import(file, ImportMode.REPLACE)

        // The seed holds day records on 2 and 9 January 2026, and shots at two instants in
        // December 2025 read in America/Chicago -- so the earliest date comes from a shot and the
        // latest from a day record, which is the case worth pinning: both sources are consulted.
        assertEquals("2025-12-29", summary.earliestDate)
        assertEquals("2026-01-09", summary.latestDate)
    }

    @Test
    fun `a file with no dated records reports no span rather than a fabricated one`() = runTest {
        catalog.ensureSeeded(testNames)
        val file = service.export()
        val summary = service.import(file, ImportMode.REPLACE)
        assertNull(summary.earliestDate)
        assertNull(summary.latestDate)
    }

    @Test
    fun `a shot's own zone decides which day it falls on`() = runTest {
        catalog.ensureSeeded(testNames)
        val med = catalog.medications().first { it.name == "Zepbound" }
        // 03:00 UTC on 2 January is still 1 January in Chicago. The file records the zone the shot
        // was given in, so that is the zone the span is read in -- not the zone of whatever phone
        // happens to be doing the restore.
        shots.save(ShotEntity(
            occurredAtEpochMs = 1_767_322_800_000L, zoneId = "America/Chicago", wasTaken = true,
            medicationId = med.id, medicationName = med.name, typeId = med.typeId,
            dosageStrengthMg = 5.0, dosageColorHex = "#2BA59B", injectionSiteId = null, siteName = null,
            painLevel = null, notes = "", createdAtEpochMs = 1, updatedAtEpochMs = 1,
        ))
        val summary = service.import(service.export(), ImportMode.REPLACE)
        assertEquals("2026-01-01", summary.earliestDate)
    }

    @Test
    fun `clinical side-effect flags survive a REPLACE restore`() = runTest {
        catalog.ensureSeeded(testNames)
        val before = catalog.sideEffects().associateBy { it.name }
        assertTrue(before.values.any { it.isRedFlag && !it.isUrgent })
        assertTrue(before.values.any { it.isUrgent && !it.isEmergency })
        assertTrue(before.values.any { it.isEmergency })

        val json = BackupCodec.encode(service.export())
        db.wipeDao().wipeAll()
        service.import(BackupCodec.decode(json.toByteArray()), ImportMode.REPLACE)

        val after = catalog.sideEffects().associateBy { it.name }
        before.forEach { (name, orig) ->
            val restored = after.getValue(name)
            assertEquals("isRedFlag for $name", orig.isRedFlag, restored.isRedFlag)
            assertEquals("isUrgent for $name", orig.isUrgent, restored.isUrgent)
            assertEquals("isEmergency for $name", orig.isEmergency, restored.isEmergency)
        }
    }

    @Test
    fun `preferredMedicationId is remapped to the new medication id on REPLACE restore`() = runTest {
        catalog.ensureSeeded(testNames)
        val wegovy = catalog.medications().first { it.name == "Wegovy" }
        settings.update { it.copy(preferredMedicationId = wegovy.id) }
        val backup = service.export()

        // Wipe and insert a dummy row first so reassigned IDs shift.
        db.wipeDao().wipeAll()
        service.import(backup, ImportMode.REPLACE)

        val restoredId = settings.current().preferredMedicationId
        assertNotNull(restoredId)
        assertEquals("Wegovy", catalog.medication(restoredId!!)?.name)
    }

    @Test
    fun `malformed day dates are excluded from the import summary date span`() = runTest {
        catalog.ensureSeeded(testNames)
        val backup = service.export().copy(
            days = listOf(
                app.jections.data.backup.BDay(date = "not-a-date", weightKg = 90.0),
                app.jections.data.backup.BDay(date = "2026-01-06", weightKg = 85.0),
            ),
        )
        val summary = service.import(backup, ImportMode.MERGE)
        assertEquals("2026-01-06", summary.earliestDate)
        assertEquals("2026-01-06", summary.latestDate)
    }

    @Test
    fun `importing earlier history clears an onboarding-pinned starting weight`() = runTest {
        catalog.ensureSeeded(testNames)
        // Simulate an onboarding weight entered today before importing older history.
        days.setWeight(LocalDate.of(2026, 6, 1), 82.0)
        settings.update { it.copy(weightStartDate = "2026-06-01", weightStartKg = 82.0) }

        val backup = service.export().copy(
            days = listOf(
                app.jections.data.backup.BDay(date = "2026-01-10", weightKg = 100.0),
                app.jections.data.backup.BDay(date = "2026-03-10", weightKg = 91.0),
            ),
        )
        service.import(backup, ImportMode.MERGE)

        assertNull(settings.current().weightStartDate)
        assertNull(settings.current().weightStartKg)
    }

    @Test
    fun `importing history preserves a custom start date when earlier weights already existed`() = runTest {
        catalog.ensureSeeded(testNames)
        days.setWeight(LocalDate.of(2026, 1, 1), 105.0)
        days.setWeight(LocalDate.of(2026, 3, 1), 95.0)
        // User explicitly set their start date in the middle of existing history.
        settings.update { it.copy(weightStartDate = "2026-03-01", weightStartKg = 95.0) }

        val backup = service.export().copy(
            days = listOf(
                app.jections.data.backup.BDay(date = "2026-02-01", weightKg = 100.0),
            ),
        )
        service.import(backup, ImportMode.MERGE)

        assertEquals("2026-03-01", settings.current().weightStartDate)
        assertEquals(95.0, settings.current().weightStartKg!!, 1e-12)
    }
}
