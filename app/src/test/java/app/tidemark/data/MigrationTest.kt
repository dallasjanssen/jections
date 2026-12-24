package app.tidemark.data

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import app.tidemark.data.db.TidemarkDatabase
import app.tidemark.domain.pk.PkStructure
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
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
    private var room: TidemarkDatabase? = null

    @After
    fun tearDown() {
        room?.close()
        dbFile.delete()
        File("${dbFile.path}-shm").delete()
        File("${dbFile.path}-wal").delete()
        File("${dbFile.path}-journal").delete()
    }

    /** Creates an empty version 1 database exactly as Room would have left it. */
    private fun createVersion1(seed: (SupportSQLiteDatabase) -> Unit = {}) {
        val schema = javaClass.classLoader!!
            .getResourceAsStream("app.tidemark.data.db.TidemarkDatabase/1.json")
            .let { requireNotNull(it) { "exported schema 1.json is not on the test resource path" } }
            .bufferedReader().use { it.readText() }
        val database = Json.parseToJsonElement(schema).jsonObject.getValue("database").jsonObject
        val identityHash = database.getValue("identityHash").jsonPrimitive.content

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbFile.path)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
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
        helper.writableDatabase.use { it.version = 1 }
        helper.close()
    }

    /** Opens the file with Room, which runs any pending migration and validates the schema. */
    private fun openWithRoom(): TidemarkDatabase =
        Room.databaseBuilder(context, TidemarkDatabase::class.java, dbFile.path)
            .addMigrations(TidemarkDatabase.MIGRATION_1_2)
            .build()
            .also { room = it }

    @Test
    fun `upgrading from version 1 keeps existing rows and adds the population PK columns`() = runTest {
        createVersion1 { db ->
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
        createVersion1 { db ->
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

    private companion object {
        const val ROOM_MASTER_TABLE =
            "CREATE TABLE IF NOT EXISTS room_master_table " +
                "(id INTEGER PRIMARY KEY, identity_hash TEXT)"
    }
}
