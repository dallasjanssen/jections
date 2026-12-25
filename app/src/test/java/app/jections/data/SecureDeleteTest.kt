package app.jections.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.jections.data.db.DayRecordEntity
import app.jections.data.db.JectionsDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class SecureDeleteTest {
    @Test
    fun `database opens with secure_delete and compact reclaims deleted pages`() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase("secure-delete-test.db")
        val db = androidx.room.Room.databaseBuilder(context, JectionsDatabase::class.java, "secure-delete-test.db")
            .addCallback(JectionsDatabase.Companion.SecureDeleteCallback)
            .allowMainThreadQueries()
            .build()
        try {
            val sdb = db.openHelper.writableDatabase
            sdb.query("PRAGMA secure_delete").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }

            val marker = "SENSITIVE-MARKER-" + "x".repeat(200)
            repeat(200) { i ->
                db.dayDao().saveDay(DayRecordEntity(date = "2024-01-%03d".format(i), notes = marker, updatedAtEpochMs = 1L), emptyList())
            }
            db.wipeDao().wipeAll()
            db.compact()

            sdb.query("PRAGMA freelist_count").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
            val file: File = context.getDatabasePath("secure-delete-test.db")
            assertTrue(!String(file.readBytes(), Charsets.ISO_8859_1).contains("SENSITIVE-MARKER"))
        } finally {
            db.close()
            context.deleteDatabase("secure-delete-test.db")
        }
    }

    /**
     * Vials carry a label the user typed and a medication name, so "delete all my data" has to
     * take them with everything else. The table was added after wipeAll was written, and was
     * missed: a REPLACE import left the old vials sitting behind the restored ones.
     */
    @Test
    fun `wiping all data clears vials too`() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(context, JectionsDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            db.vialDao().insert(app.jections.data.db.VialEntity(
                label = "A vial the user named", medicationId = null, medicationName = "Zepbound",
                concentrationMgPerMl = 5.0, totalVolumeMl = 2.0, openedAtEpochMs = 1,
                createdAtEpochMs = 1, updatedAtEpochMs = 1,
            ))
            assertEquals(1, db.vialDao().all().size)

            db.wipeDao().wipeAll()

            assertTrue(db.vialDao().all().isEmpty())
        } finally {
            db.close()
        }
    }
}
