package app.jections.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.jections.data.backup.BackupCodec
import app.jections.data.backup.BackupException
import app.jections.data.backup.BackupProblem
import app.jections.data.backup.ImportMode
import app.jections.data.db.JectionsDatabase
import app.jections.data.legacy.LegacyCodec
import app.jections.data.legacy.LegacyImportService
import app.jections.data.legacy.LegacyNames
import app.jections.data.legacy.LegacyUnits
import app.jections.data.legacy.LegacyMeasure
import app.jections.data.legacy.normaliseDose
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

private val testNames = SeedNames { _, key ->
    key.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

@RunWith(RobolectricTestRunner::class)
class LegacyImportTest {

    private lateinit var db: JectionsDatabase
    private lateinit var catalog: CatalogRepository
    private lateinit var shots: ShotRepository
    private lateinit var days: DayRepository
    private lateinit var service: LegacyImportService

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            JectionsDatabase::class.java,
        ).allowMainThreadQueries().build()
        catalog = CatalogRepository(db)
        shots = ShotRepository(db)
        days = DayRepository(db)
        service = LegacyImportService(db, catalog, shots, days)
    }

    @After
    fun tearDown() = db.close()

    // ---- units and name matching -------------------------------------------------------------

    @Test
    fun `SI units convert to Jections's storage units`() {
        // 10,907,688 J is 2607 kcal; 0.102 kg of protein is 102 g; 138.856 kg is the stored weight.
        assertEquals(2607.0, LegacyUnits.kilocalories(LegacyMeasure(value = 10_907_688.0, unit = "J"))!!, 0.5)
        assertEquals(102.0, LegacyUnits.grams(LegacyMeasure(value = 0.102, unit = "kg"))!!, 1e-9)
        assertEquals(138.856, LegacyUnits.kilograms(LegacyMeasure(value = 138.856, unit = "kg"))!!, 1e-9)
        assertEquals(2000.0, LegacyUnits.millilitres(LegacyMeasure(value = 2.0, unit = "L"))!!, 1e-9)
        // Pounds and kilojoules are handled too, in case another export uses them.
        assertEquals(90.718, LegacyUnits.kilograms(LegacyMeasure(value = 200.0, unit = "lb"))!!, 0.001)
        assertEquals(2607.0, LegacyUnits.kilocalories(LegacyMeasure(value = 10_907.688, unit = "kJ"))!!, 0.5)
    }

    @Test
    fun `an unknown or missing unit is refused rather than assumed`() {
        assertNull(LegacyUnits.kilograms(LegacyMeasure(value = 306.1, unit = null)))
        assertNull(LegacyUnits.kilograms(LegacyMeasure(value = 306.1, unit = "stones")))
        assertNull(LegacyUnits.kilograms(null))
        assertNull(LegacyUnits.kilocalories(LegacyMeasure(value = 1.0, unit = "")))
    }

    @Test
    fun `names match across punctuation, order and common synonyms`() {
        val sites = listOf("Stomach upper left", "Stomach upper middle", "Left thigh", "Right arm")
        fun match(n: String?) = LegacyNames.match(n, sites) { it }
        assertEquals("Stomach upper left", match("Stomach - Upper Left"))
        assertEquals("Stomach upper left", match("upper left stomach"))
        // "Mid" folds to "middle", which is what Jections calls it.
        assertEquals("Stomach upper middle", match("Stomach - Upper Mid"))
        assertEquals("Left thigh", match("Thigh - Left"))
        assertEquals("Left thigh", match("left leg"))
        assertEquals("Right arm", match("Arm - R"))
        assertEquals("Stomach upper left", match("Abdomen - Upper Left"))
        assertNull(match("Stomach lower left"))
        assertNull(match(""))
        assertNull(match(null))
    }

    @Test
    fun `dose strengths are rounded past 32-bit float noise`() {
        assertEquals(1.7, normaliseDose(1.7000000476837158), 0.0)
        assertEquals(2.5, normaliseDose(2.5), 0.0)
        assertEquals(0.25, normaliseDose(0.25), 0.0)
        assertEquals(12.5, normaliseDose(12.499999523162842), 0.0)
    }

    // ---- decoding ------------------------------------------------------------------------------

    @Test
    fun `decode rejects files that are not this format`() {
        fun problem(text: String): BackupProblem = try {
            LegacyCodec.decode(text.toByteArray()); error("expected a failure")
        } catch (e: BackupException) { e.problem }

        assertEquals(BackupProblem.EMPTY, problem("   "))
        assertEquals(BackupProblem.NOT_JSON, problem("just some text"))
        // A Jections backup has no "days" array of its own shape: say wrong format, not "0 imported".
        assertEquals(BackupProblem.WRONG_FORMAT, problem("""{"format":"jections-backup","schemaVersion":1}"""))
        assertEquals(BackupProblem.WRONG_FORMAT, problem("""{"days":[]}"""))
        assertEquals(BackupProblem.INVALID_CONTENT, problem("""{"days":"not an array"}"""))
    }

    @Test
    fun `a Jections backup is recognised as not being a legacy file`() {
        val jections = """{"format":"jections-backup","schemaVersion":1,"days":[]}"""
        assertTrue(!LegacyCodec.looksLikeLegacy(jections.toByteArray()))
        assertTrue(LegacyCodec.looksLikeLegacy(SYNTHETIC.toByteArray()))
    }

    // ---- importing -----------------------------------------------------------------------------

    @Test
    fun `a synthetic export imports onto the seeded catalog without creating duplicates`() = runTest {
        catalog.ensureSeeded(testNames)
        val before = catalog.sites().size

        val report = service.import(LegacyCodec.decode(SYNTHETIC.toByteArray()), ImportMode.MERGE)

        assertEquals(3, report.summary.shots.imported)
        assertEquals(0, report.summary.shots.failed)
        // Semaglutide and Tirzepatide already exist as seeded medications, so none is created.
        assertTrue("created meds: ${report.createdMedications}", report.createdMedications.isEmpty())
        // All sites in the file map onto seeded ones, including "Upper Mid" -> "upper middle".
        assertEquals(before, catalog.sites().size)
        assertTrue("created sites: ${report.createdSites}", report.createdSites.isEmpty())

        val saved = shots.all().sortedBy { it.occurredAtEpochMs }
        assertEquals("Semaglutide", saved[0].medicationName)
        assertEquals(Catalog.SEMAGLUTIDE, saved[0].typeId)
        assertEquals(0.25, saved[0].dosageStrengthMg, 0.0)
        assertEquals("Stomach lower left", saved[0].siteName)
        assertEquals(0, saved[0].painLevel)
        assertEquals("America/Chicago", saved[0].zoneId)
        // Float noise is gone.
        assertEquals(1.7, saved[1].dosageStrengthMg, 0.0)
        // This fixture seeds names from the raw keys, so the site reads "Stomach upper mid" here;
        // the mid -> middle alias against the real string resource is covered by the matching test.
        assertEquals("Stomach upper mid", saved[1].siteName)
        assertEquals("Tirzepatide", saved[2].medicationName)
        assertEquals(Catalog.TIRZEPATIDE, saved[2].typeId)

        // Days: SI measures converted, side effect matched to the seeded definition.
        val d1 = days.day(LocalDate.of(2025, 1, 15))
        // Stored exactly as the source gave it; no rounding is applied to measurements.
        assertEquals(138.856002808, d1.record.weightKg!!, 1e-9)
        assertEquals(2607.0, d1.record.caloriesKcal!!, 0.5)
        assertEquals(102.0, d1.record.proteinG!!, 0.5)
        val d2 = days.day(LocalDate.of(2025, 1, 16))
        assertEquals(1, d2.sideEffects.size)
        assertEquals("Belching", d2.sideEffects.single().name)
        assertEquals(3, d2.sideEffects.single().severity)
        assertNotNull(d2.sideEffects.single().sideEffectId)

        // Carbs and fibre now have fields of their own.
        assertEquals(276.32, d1.record.carbsG!!, 1e-9)
        assertEquals(15.2, d1.record.fiberG!!, 1e-9)
        // Exercise is the only thing left with nowhere to go, and it is reported rather than dropped.
        assertEquals(mapOf("Exercise" to 1), report.unmappedFields)
        // Every strength in this fixture is already a seeded preset, so none is added.
        assertTrue("added doses: ${report.addedDoses}", report.addedDoses.isEmpty())
    }

    @Test
    fun `importing the same file twice adds nothing the second time`() = runTest {
        catalog.ensureSeeded(testNames)
        val export = LegacyCodec.decode(SYNTHETIC.toByteArray())
        val first = service.import(export, ImportMode.MERGE)
        assertEquals(3, first.summary.shots.imported)

        val second = service.import(export, ImportMode.MERGE)
        assertEquals(0, second.summary.shots.imported)
        assertEquals(3, second.summary.shots.skipped)
        assertEquals(3, shots.all().size)
        assertEquals(0, second.summary.days.imported)
    }

    @Test
    fun `values already in Jections are never overwritten by the import`() = runTest {
        catalog.ensureSeeded(testNames)
        days.setWeight(LocalDate.of(2025, 1, 15), 99.9)

        service.import(LegacyCodec.decode(SYNTHETIC.toByteArray()), ImportMode.MERGE)

        val day = days.day(LocalDate.of(2025, 1, 15))
        assertEquals(99.9, day.record.weightKg!!, 1e-9)   // mine wins
        assertEquals(2607.0, day.record.caloriesKcal!!, 0.5) // the empty field is still filled
    }

    @Test
    fun `an unrecognised medication and site are created rather than dropped`() = runTest {
        catalog.ensureSeeded(testNames)
        val json = """
            {"_shotsyExportTimeZone":"UTC","days":[
              {"1736920800":{"_shotsyLocalDate":"2025-01-15","shots":[
                {"medicationName":"Some Peptide","dosageStrength":3.0,"injectionSite":"Back of knee",
                 "painLevel":4,"taken":true,"timestamp":1736985600,"notes":"first try"}]}}]}
        """.trimIndent()
        val report = service.import(LegacyCodec.decode(json.toByteArray()), ImportMode.MERGE)

        assertEquals(1, report.summary.shots.imported)
        assertEquals(listOf("Some Peptide"), report.createdMedications)
        assertEquals(listOf("Back of knee"), report.createdSites)
        val shot = shots.all().single()
        // An unknown molecule falls back to the Custom type so it still charts.
        assertEquals(Catalog.CUSTOM, shot.typeId)
        assertEquals("Back of knee", shot.siteName)
        assertEquals(4, shot.painLevel)
        assertEquals("first try", shot.notes)
    }

    @Test
    fun `a strength that is not yet a preset becomes one`() = runTest {
        catalog.ensureSeeded(testNames)
        val sema = catalog.medications().first { it.name == "Semaglutide" }
        val before = catalog.dosagesFor(sema.id).map { it.strengthMg }
        assertTrue("2.5 should not be a seeded semaglutide preset", 2.5 !in before)

        // Compounded semaglutide is commonly dosed at strengths no brand pen offers.
        val json = """
            {"_shotsyExportTimeZone":"UTC","days":[
              {"1":{"_shotsyLocalDate":"2025-03-01","shots":[
                {"medicationName":"Semaglutide","dosageStrength":2.5,"dosageColor":"#EF43EF",
                 "injectionSite":"Stomach - Lower Left","painLevel":0,"taken":true,
                 "timestamp":1740787200}]}}]}
        """.trimIndent()
        val report = service.import(LegacyCodec.decode(json.toByteArray()), ImportMode.MERGE)

        assertEquals(1, report.summary.shots.imported)
        assertTrue("added: ${report.addedDoses}", report.addedDoses.any { it.contains("2.5") })
        assertTrue(2.5 in catalog.dosagesFor(sema.id).map { it.strengthMg })
        // The colour from the source file is kept when it is a valid hex.
        assertEquals("#EF43EF", shots.all().single().dosageColorHex)
    }

    @Test
    fun `bad rows are counted and never abort the import`() = runTest {
        catalog.ensureSeeded(testNames)
        val json = """
            {"_shotsyExportTimeZone":"UTC","days":[
              {"1":{"_shotsyLocalDate":"2025-02-01","shots":[
                {"medicationName":"Semaglutide","dosageStrength":1.0,"taken":true,"timestamp":1738368000},
                {"medicationName":"Semaglutide","dosageStrength":-2.0,"taken":true,"timestamp":1738368001},
                {"medicationName":"","dosageStrength":1.0,"taken":true,"timestamp":1738368002},
                {"medicationName":"Semaglutide","dosageStrength":1.0,"taken":true}]}},
              {"2":{"_shotsyLocalDate":"not-a-date","shots":[]}}]}
        """.trimIndent()
        val report = service.import(LegacyCodec.decode(json.toByteArray()), ImportMode.MERGE)

        assertEquals(1, report.summary.shots.imported)
        assertEquals(3, report.summary.shots.failed)
        assertEquals(1, report.summary.days.failed)
        assertEquals(1, shots.all().size)
    }

    @Test
    fun `replace mode clears existing data first`() = runTest {
        catalog.ensureSeeded(testNames)
        days.setWeight(LocalDate.of(2024, 6, 1), 88.0)
        service.import(LegacyCodec.decode(SYNTHETIC.toByteArray()), ImportMode.REPLACE)
        assertTrue(days.records().none { it.date == "2024-06-01" })
        assertEquals(3, shots.all().size)
    }

    @Test
    fun `replace mode preserves built-in catalog and maps brand products to their PK types`() = runTest {
        catalog.ensureSeeded(testNames)
        val json = """
            {"_shotsyExportTimeZone":"UTC","days":[
              {"1":{"_shotsyLocalDate":"2025-04-01","shots":[
                {"medicationName":"Zepbound","dosageStrength":5.0,"injectionSite":"Stomach - Lower Left",
                 "painLevel":1,"taken":true,"timestamp":1743465600}]}}]}
        """.trimIndent()

        val report = service.import(LegacyCodec.decode(json.toByteArray()), ImportMode.REPLACE)

        assertEquals(1, report.summary.shots.imported)
        assertEquals(10, catalog.medications().size)
        assertEquals(15, catalog.sites().size)
        assertEquals(26, catalog.sideEffects().size)
        assertTrue("expected no created meds: ${report.createdMedications}", report.createdMedications.isEmpty())
        val shot = shots.all().single()
        assertEquals("Zepbound", shot.medicationName)
        assertEquals(Catalog.TIRZEPATIDE, shot.typeId)
        assertNotNull(shot.medicationId)
        assertNotNull(shot.injectionSiteId)
    }

    @Test
    fun `carbs-only day survives import and blank or duplicate side effects and negative weights are handled`() = runTest {
        catalog.ensureSeeded(testNames)
        val json = """
            {"_shotsyExportTimeZone":"UTC","days":[
              {"1":{"_shotsyLocalDate":"2025-04-10","Carbs":145.5}},
              {"2":{"_shotsyLocalDate":"2025-04-11",
                "Weight":{"date":"2025-04-11T06:00:00Z","value":-10.0,"unit":"kg"},
                "sideEffects":{"":3,"   ":4,"Diarrhea":5,"Diarrhoea":7}}}]}
        """.trimIndent()

        val report = service.import(LegacyCodec.decode(json.toByteArray()), ImportMode.MERGE)

        assertEquals(2, report.summary.days.imported)
        val carbsDay = days.day(LocalDate.of(2025, 4, 10))
        assertEquals(145.5, carbsDay.record.carbsG!!, 1e-9)

        val sanitizedDay = days.day(LocalDate.of(2025, 4, 11))
        assertNull(sanitizedDay.record.weightKg)
        assertEquals(1, sanitizedDay.sideEffects.size)
        assertEquals("Diarrhea", sanitizedDay.sideEffects.single().name)
        assertEquals(5, sanitizedDay.sideEffects.single().severity)
    }

    // ---- the real export, when one is present locally -------------------------------------------

    /**
     * Runs against a real export placed at `app/src/test/resources/legacy-sample.json`, which is
     * git-ignored because it is personal health data. The test is skipped when absent, so CI and
     * other developers are unaffected.
     */
    @Test
    fun `a real export imports completely and idempotently`() = runTest {
        val bytes = javaClass.classLoader!!.getResourceAsStream("legacy-sample.json")
            ?.use { it.readBytes() }
        assumeTrue("no local legacy-sample.json; skipping", bytes != null)

        catalog.ensureSeeded(testNames)
        val export = LegacyCodec.decode(bytes!!)
        val report = service.import(export, ImportMode.MERGE)

        val sourceShots = export.days.sumOf { e -> e.values.sumOf { it.shots.size } }
        assertEquals("every shot imported", sourceShots, report.summary.shots.imported)
        assertEquals("no shot failed", 0, report.summary.shots.failed)
        assertEquals(sourceShots, shots.all().size)

        // Every shot landed on a real medication, type and site.
        assertTrue(shots.all().all { it.medicationId != null })
        assertTrue(shots.all().all { it.typeId != Catalog.CUSTOM })
        assertTrue(shots.all().all { it.injectionSiteId != null })
        assertTrue(shots.all().all { it.dosageStrengthMg > 0 })

        // Every value the file holds is stored, field by field.
        fun sourceCount(f: (app.jections.data.legacy.LegacyDay) -> Boolean) =
            export.days.sumOf { e -> e.values.count(f) }
        assertEquals(
            "weights", sourceCount { LegacyUnits.kilograms(it.weight) != null },
            days.records().count { it.weightKg != null },
        )
        assertEquals(
            "calories", sourceCount { LegacyUnits.kilocalories(it.calories) != null },
            days.records().count { it.caloriesKcal != null },
        )
        assertEquals(
            "protein", sourceCount { LegacyUnits.grams(it.protein) != null },
            days.records().count { it.proteinG != null },
        )
        assertEquals(
            "carbs", sourceCount { it.carbs != null },
            days.records().count { it.carbsG != null },
        )
        assertEquals(
            "fibre", sourceCount { it.fiber != null },
            days.records().count { it.fiberG != null },
        )
        assertEquals(
            "side effects", sourceCount { it.sideEffects.isNotEmpty() },
            days.sideEffects().map { it.date }.distinct().size,
        )
        // Exercise is the one field deliberately left behind, and it is accounted for.
        assertEquals(
            sourceCount { it.exercise != null },
            report.unmappedFields["Exercise"] ?: 0,
        )
        assertEquals(setOf("Exercise"), report.unmappedFields.keys)

        // Re-importing changes nothing.
        val again = service.import(export, ImportMode.MERGE)
        assertEquals(0, again.summary.shots.imported)
        assertEquals(sourceShots, again.summary.shots.skipped)
        assertEquals(sourceShots, shots.all().size)

        // And the result survives a Jections backup round-trip.
        val settings = SettingsRepository(
            androidx.datastore.preferences.core.PreferenceDataStoreFactory.create {
                java.io.File.createTempFile("settings", ".preferences_pb").also { it.delete() }
            },
        )
        val backup = app.jections.data.backup.BackupService(db, settings, "test").export()
        val encoded = BackupCodec.encode(backup)
        assertEquals(sourceShots, BackupCodec.decode(encoded.toByteArray()).shots.size)
    }

    private companion object {
        /**
         * A hand-written fixture in the same shape as a real export, carrying each quirk the format
         * has: SI measures with explicit units plus display twins, 32-bit float noise in a dose,
         * a "Mid" site name, fields Jections has no home for, and a side effect map.
         */
        val SYNTHETIC = """
            {
              "exportDate": 1798079665,
              "_shotsyExportTimeZone": "America/Chicago",
              "schedules": [],
              "days": [
                {"1736920800": {
                  "_shotsyLocalDate": "2025-01-15",
                  "shots": [{"medicationName":"Semaglutide","dosageStrength":0.25,
                             "injectionSite":"Stomach - Lower Left","painLevel":0,"taken":true,
                             "timestamp":1736985600,"deliveryMethod":"injection","notes":""}],
                  "Weight": {"date":"2025-01-15T06:00:00Z","value":138.856002808,"unit":"kg"},
                  "Calories": {"date":"2025-01-15T06:00:00Z","value":10907688,"unit":"J"},
                  "Protein": {"date":"2025-01-15T06:00:00Z","value":0.102,"unit":"kg"},
                  "weight": 306.12508496916996,
                  "calories": 2607,
                  "protein": 102,
                  "Carbs": 276.32,
                  "Fiber": 15.2,
                  "Exercise": 16
                }},
                {"1737007200": {
                  "_shotsyLocalDate": "2025-01-16",
                  "shots": [{"medicationName":"Semaglutide","dosageStrength":1.7000000476837158,
                             "dosageColor":"#EF43EF","injectionSite":"Stomach - Upper Mid",
                             "painLevel":2,"taken":true,"timestamp":1737072000,
                             "deliveryMethod":"injection","notes":"sore"}],
                  "sideEffects": {"Belching": 3}
                }},
                {"1737093600": {
                  "_shotsyLocalDate": "2025-01-17",
                  "shots": [{"medicationName":"Tirzepatide","dosageStrength":2.5,
                             "injectionSite":"Stomach - Upper Right","painLevel":1,"taken":true,
                             "timestamp":1737158400,"deliveryMethod":"injection","notes":""}]
                }}
              ]
            }
        """.trimIndent()
    }
}
