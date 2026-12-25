package app.jections.data

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import app.jections.data.db.JectionsDatabase
import app.jections.domain.pk.PkStructure
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Verifies the version 1 → 2 migration, which adds the population PK columns to `medication_type`.
 *
 * The version 1 database is built from the exported schema JSON, so this exercises the real upgrade
 * path a user's device takes: Room itself detects the old version, runs the migration and then
 * validates the result against the version 2 schema. A migration producing a database Room refuses
 * to open would destroy a user's history, so it is not left untested.
 */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val dbFile: File = File.createTempFile("migration", ".db").also { it.delete() }
    private var room: JectionsDatabase? = null

    @After
    fun tearDown() {
        room?.close()
        dbFile.delete()
        File("${dbFile.path}-shm").delete()
        File("${dbFile.path}-wal").delete()
        File("${dbFile.path}-journal").delete()
    }

    /** Creates an empty database at [version] exactly as Room would have left it. */
    private fun createVersion(version: Int, seed: (SupportSQLiteDatabase) -> Unit = {}) {
        val schema = javaClass.classLoader!!
            .getResourceAsStream("app.jections.data.db.JectionsDatabase/$version.json")
            .let { requireNotNull(it) { "exported schema $version.json is not on the test resource path" } }
            .bufferedReader().use { it.readText() }
        val database = Json.parseToJsonElement(schema).jsonObject.getValue("database").jsonObject
        val identityHash = database.getValue("identityHash").jsonPrimitive.content

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbFile.path)
                .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        for (entity in database.getValue("entities").jsonArray) {
                            val table = entity.jsonObject.getValue("tableName").jsonPrimitive.content
                            val create = entity.jsonObject.getValue("createSql").jsonPrimitive.content
                            db.execSQL(create.replace("\${TABLE_NAME}", table))
                            entity.jsonObject["indices"]?.jsonArray?.forEach { index ->
                                val sql = index.jsonObject.getValue("createSql").jsonPrimitive.content
                                db.execSQL(sql.replace("\${TABLE_NAME}", table))
                            }
                        }
                        // Room's own bookkeeping: without these it refuses to open the file.
                        db.execSQL(ROOM_MASTER_TABLE)
                        db.execSQL(
                            "INSERT OR REPLACE INTO room_master_table (id, identity_hash) " +
                                "VALUES(42, '$identityHash')",
                        )
                        seed(db)
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build(),
        )
        helper.writableDatabase.use { it.version = version }
        helper.close()
    }

    /** Opens the file with Room, which runs any pending migration and validates the schema. */
    private fun openWithRoom(): JectionsDatabase =
        Room.databaseBuilder(context, JectionsDatabase::class.java, dbFile.path)
            .addMigrations(JectionsDatabase.MIGRATION_1_2, JectionsDatabase.MIGRATION_2_3,
                JectionsDatabase.MIGRATION_3_4, JectionsDatabase.MIGRATION_4_5,
                JectionsDatabase.MIGRATION_5_6, JectionsDatabase.MIGRATION_6_7,
                JectionsDatabase.MIGRATION_7_8)
            .build()
            .also { room = it }

    @Test
    fun `upgrading from version 1 keeps existing rows and adds the new columns`() = runTest {
        createVersion(1) { db ->
            db.execSQL(
                """
                INSERT INTO medication_type
                  (id, name, bioavailability, tmaxHours, halfLifeHours, timePointsHours, note,
                   publicationTitle, publicationUrl, isBuiltIn)
                VALUES ('custom', 'My medication', 0.72, 30.0, 96.0, '0,24', 'a note',
                        'User defined', '', 0)
                """.trimIndent(),
            )
        }

        val db = openWithRoom()
        val row = db.catalogDao().types().first { it.id == "custom" }

        // Everything the user had is unchanged.
        assertEquals("My medication", row.name)
        assertEquals(0.72, row.bioavailability, 1e-12)
        assertEquals(30.0, row.tmaxHours, 1e-12)
        assertEquals(96.0, row.halfLifeHours, 1e-12)
        assertEquals("a note", row.note)

        // The new columns exist and default to the one-compartment model with no parameters.
        assertEquals(PkStructure.BATEMAN.name, row.pkStructure)
        assertNull(row.popKaPerH)
        assertNull(row.popClearanceLPerH)
        assertNull(row.popReferenceWeightKg)
        assertEquals(PkStructure.BATEMAN, row.toProfile().structure)
    }

    @Test
    fun `an upgraded database reseeds the built-in types with their published parameters`() = runTest {
        createVersion(1) { db ->
            db.execSQL(
                """
                INSERT INTO medication_type
                  (id, name, bioavailability, tmaxHours, halfLifeHours, timePointsHours, note,
                   publicationTitle, publicationUrl, isBuiltIn)
                VALUES ('tirzepatide', 'Tirzepatide', 0.80, 24.0, 120.0, '0,24', 'old note',
                        'old title', 'old url', 1)
                """.trimIndent(),
            )
        }

        val db = openWithRoom()
        val catalog = CatalogRepository(db)

        // Straight after the migration the row is still the old, parameterless one.
        val stale = catalog.types().first { it.id == Catalog.TIRZEPATIDE }
        assertEquals(PkStructure.BATEMAN.name, stale.pkStructure)
        assertNull(stale.popKaPerH)

        // The next launch seeds, which refreshes built-in types with the published model.
        catalog.ensureSeeded { _, key -> key }
        val fresh = catalog.types().first { it.id == Catalog.TIRZEPATIDE }
        assertEquals(PkStructure.TWO_COMPARTMENT.name, fresh.pkStructure)
        assertEquals(0.0373, fresh.popKaPerH!!, 1e-12)
        assertEquals(0.0329, fresh.popClearanceLPerH!!, 1e-12)
        assertEquals(70.0, fresh.popReferenceWeightKg!!, 1e-12)
        assertEquals(0.8, fresh.popClearanceWeightExponent!!, 1e-12)
        assertEquals("Schneck", fresh.publicationTitle.take(7))
        assertEquals(PkStructure.TWO_COMPARTMENT, fresh.toProfile().structure)
        assertNotNull(fresh.toProfile().popPk)

        // Semaglutide too, with its own reference weight.
        val sema = catalog.types().first { it.id == Catalog.SEMAGLUTIDE }
        assertEquals(0.0253, sema.popKaPerH!!, 1e-12)
        assertEquals(85.0, sema.popReferenceWeightKg!!, 1e-12)

        // Types with no published analysis stay on the one-compartment model.
        val reta = catalog.types().first { it.id == Catalog.RETATRUTIDE }
        assertEquals(PkStructure.BATEMAN.name, reta.pkStructure)
        assertNull(reta.popKaPerH)
        assertTrue(catalog.types().size >= 6)
    }

    @Test
    fun `upgrading from version 4 adds fat and keeps the day's other values`() = runTest {
        createVersion(4) { db ->
            db.execSQL(
                """
                INSERT INTO day_record
                  (date, notes, caloriesKcal, proteinG, carbsG, fiberG, waterMl, weightKg, updatedAtEpochMs)
                VALUES ('2026-12-01', 'steady', 1658.0, 108.0, 158.0, 22.0, 2000.0, 91.1, 11)
                """.trimIndent(),
            )
        }

        val db = openWithRoom()
        val row = db.dayDao().records().single()

        assertEquals("2026-12-01", row.date)
        assertEquals(1658.0, row.caloriesKcal!!, 1e-12)
        assertEquals(108.0, row.proteinG!!, 1e-12)
        assertEquals(158.0, row.carbsG!!, 1e-12)
        assertEquals(22.0, row.fiberG!!, 1e-12)
        assertEquals(91.1, row.weightKg!!, 1e-12)
        // Days recorded before the column existed have no fat, rather than a fabricated zero.
        assertNull(row.fatG)

        db.dayDao().saveDay(row.copy(fatG = 66.0), emptyList())
        assertEquals(66.0, db.dayDao().records().single().fatG!!, 1e-12)
    }

    @Test
    fun `upgrading from version 5 adds the urgent flag and keeps the symptom's other values`() = runTest {
        createVersion(5) { db ->
            db.execSQL(
                """
                INSERT INTO side_effect_definition (name, visible, isBuiltIn, sortOrder, isRedFlag)
                VALUES ('Severe abdominal pain', 1, 1, 7, 1)
                """.trimIndent(),
            )
        }

        val db = openWithRoom()
        val row = db.catalogDao().sideEffects().single { it.name == "Severe abdominal pain" }

        assertEquals(7, row.sortOrder)
        assertTrue(row.isRedFlag)
        // The column defaults to false on upgrade; raising it is the seeder's job, not the
        // migration's, so that a symptom the user renamed is never re-tiered behind their back.
        assertFalse(row.isUrgent)

        db.catalogDao().updateSideEffects(listOf(row.copy(isUrgent = true)))
        assertTrue(db.catalogDao().sideEffects().single { it.name == "Severe abdominal pain" }.isUrgent)
    }

    @Test
    fun `upgrading from version 6 adds the emergency flag and keeps the urgent one`() = runTest {
        createVersion(6) { db ->
            db.execSQL(
                """
                INSERT INTO side_effect_definition
                  (name, visible, isBuiltIn, sortOrder, isRedFlag, isUrgent)
                VALUES ('Allergic reaction', 1, 1, 9, 1, 1)
                """.trimIndent(),
            )
        }

        val db = openWithRoom()
        val row = db.catalogDao().sideEffects().single { it.name == "Allergic reaction" }

        assertTrue(row.isRedFlag)
        assertTrue("the urgent flag set before the upgrade must survive it", row.isUrgent)
        assertFalse(row.isEmergency)
    }

    @Test
    fun `upgrading from version 2 adds carbs and fibre and keeps the day's other values`() = runTest {
        createVersion(2) { db ->
            db.execSQL(
                """
                INSERT INTO day_record
                  (date, notes, caloriesKcal, proteinG, waterMl, weightKg, updatedAtEpochMs)
                VALUES ('2025-06-01', 'a good day', 2100.0, 150.0, 2000.0, 92.5, 7)
                """.trimIndent(),
            )
        }

        val db = openWithRoom()
        val row = db.dayDao().records().single()

        assertEquals("2025-06-01", row.date)
        assertEquals("a good day", row.notes)
        assertEquals(2100.0, row.caloriesKcal!!, 1e-12)
        assertEquals(150.0, row.proteinG!!, 1e-12)
        assertEquals(2000.0, row.waterMl!!, 1e-12)
        assertEquals(92.5, row.weightKg!!, 1e-12)
        assertEquals(7L, row.updatedAtEpochMs)
        // The new columns exist and are empty for days recorded before they did.
        assertNull(row.carbsG)
        assertNull(row.fiberG)

        // And they are writable straight away.
        db.dayDao().saveDay(row.copy(carbsG = 210.0, fiberG = 18.0), emptyList())
        val updated = db.dayDao().records().single()
        assertEquals(210.0, updated.carbsG!!, 1e-12)
        assertEquals(18.0, updated.fiberG!!, 1e-12)
    }

    @Test
    fun `upgrading all the way from version 1 applies both migrations`() = runTest {
        createVersion(1) { db ->
            db.execSQL(
                """
                INSERT INTO day_record
                  (date, notes, caloriesKcal, proteinG, waterMl, weightKg, updatedAtEpochMs)
                VALUES ('2025-01-02', '', 1800.0, 120.0, null, 100.0, 3)
                """.trimIndent(),
            )
        }
        val db = openWithRoom()
        val row = db.dayDao().records().single()
        assertEquals(1800.0, row.caloriesKcal!!, 1e-12)
        assertEquals(100.0, row.weightKg!!, 1e-12)
        assertNull(row.carbsG)
        // The population PK columns from 1 -> 2 are there too.
        db.catalogDao().types().firstOrNull()?.let { assertEquals("BATEMAN", it.pkStructure) }
    }

    @Test
    fun `upgrading from version 7 adds vials and leaves existing shots untouched`() = runTest {
        createVersion(7) { db ->
            db.execSQL(
                """
                INSERT INTO shot
                  (id, occurredAtEpochMs, zoneId, wasTaken, medicationId, medicationName, typeId,
                   dosageStrengthMg, dosageColorHex, injectionSiteId, siteName, painLevel, notes,
                   createdAtEpochMs, updatedAtEpochMs)
                VALUES (1, 1764000000000, 'America/Chicago', 1, null, 'Zepbound', 'tirzepatide',
                        10.0, '#8E52C9', null, 'Stomach left', 3, 'easy one', 5, 6)
                """.trimIndent(),
            )
        }

        val db = openWithRoom()
        val shot = db.shotDao().all().single()

        // Everything the user had is unchanged.
        assertEquals(1764000000000L, shot.occurredAtEpochMs)
        assertEquals("Zepbound", shot.medicationName)
        assertEquals(10.0, shot.dosageStrengthMg, 1e-12)
        assertEquals("Stomach left", shot.siteName)
        assertEquals(3, shot.painLevel)
        assertEquals("easy one", shot.notes)

        // A shot taken before vials existed records no vial and no concentration. Null rather
        // than zero: it is not known what strength it was drawn from, and a zero would read as a
        // concentration and divide into an infinite volume.
        assertNull(shot.vialId)
        assertNull(shot.concentrationMgPerMl)

        // The new table is there and usable straight away.
        assertTrue(db.vialDao().all().isEmpty())
        val id = db.vialDao().insert(
            app.jections.data.db.VialEntity(
                label = "Tirzepatide 10 mg", medicationId = null, medicationName = "Zepbound",
                concentrationMgPerMl = 5.0, powderMg = 10.0, diluentMl = 2.0, totalVolumeMl = 2.0,
                openedAtEpochMs = 1764000000000L, discardAfterDays = 28,
                createdAtEpochMs = 7, updatedAtEpochMs = 7,
            ),
        )
        val vial = db.vialDao().all().single()
        assertEquals("Tirzepatide 10 mg", vial.label)
        assertEquals(5.0, vial.concentrationMgPerMl, 1e-12)
        assertEquals(28, vial.discardAfterDays)
        assertFalse(vial.archived)

        // And a shot can be attached to it, with the strength snapshotted alongside.
        db.shotDao().update(shot.copy(vialId = id, concentrationMgPerMl = 5.0))
        val linked = db.shotDao().all().single()
        assertEquals(id, linked.vialId)
        assertEquals(5.0, linked.concentrationMgPerMl!!, 1e-12)
    }

    private companion object {
        const val ROOM_MASTER_TABLE =
            "CREATE TABLE IF NOT EXISTS room_master_table " +
                "(id INTEGER PRIMARY KEY, identity_hash TEXT)"
    }
}
