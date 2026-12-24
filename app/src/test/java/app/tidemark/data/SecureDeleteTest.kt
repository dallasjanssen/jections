package app.tidemark.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.tidemark.data.db.DayRecordEntity
import app.tidemark.data.db.TidemarkDatabase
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
        val db = androidx.room.Room.databaseBuilder(context, TidemarkDatabase::class.java, "secure-delete-test.db")
            .addCallback(TidemarkDatabase.Companion.SecureDeleteCallback)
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
}
