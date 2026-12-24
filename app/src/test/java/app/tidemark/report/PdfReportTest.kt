package app.tidemark.report

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import app.tidemark.core.TrackerData
import app.tidemark.data.Catalog
import app.tidemark.data.ReminderSettings
import app.tidemark.data.UserSettings
import app.tidemark.data.db.DayRecordEntity
import app.tidemark.data.db.DaySideEffectEntity
import app.tidemark.data.db.InjectionSiteEntity
import app.tidemark.data.db.ShotEntity
import app.tidemark.ui.Fmt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class PdfReportTest {

    private lateinit var context: Context
    private lateinit var fmt: Fmt

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        fmt = Fmt(context)
    }

    /** Recording canvas that captures drawn strings per page while rendering onto a real bitmap. */
    private class RecordingCanvas(bitmap: Bitmap, val texts: MutableList<String>) : Canvas(bitmap) {
        override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
            texts += text
            super.drawText(text, x, y, paint)
        }
    }

    private class FakePdfSink(private val failOnWrite: Boolean = false) : PdfSink {
        val pageTexts = mutableListOf<List<String>>()
        private var currentTexts: MutableList<String>? = null
        var finishedPages = 0
        var written = false
        var closed = false

        override fun startPage(width: Int, height: Int, pageNumber: Int): Canvas {
            val texts = mutableListOf<String>()
            currentTexts = texts
            pageTexts += texts
            return RecordingCanvas(createBitmap(width, height), texts)
        }

        override fun finishPage() {
            finishedPages++
            currentTexts = null
        }

        override fun writeTo(out: OutputStream) {
            if (failOnWrite) throw IOException("simulated write failure")
            written = true
            out.write("%PDF-1.4\n%%EOF\n".toByteArray(Charsets.US_ASCII))
        }

        override fun close() {
            closed = true
        }
    }

    @Test
    fun `draws footer on every page of a multi-page report and wraps long content`() {
        val zone = ZoneId.systemDefault()
        val from = LocalDate.of(2025, 1, 1)
        val to = LocalDate.of(2026, 6, 1)
        val nowMs = to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val site = InjectionSiteEntity(
            id = 1L,
            name = "Abdomen — " + "Upper Left Quadrant ".repeat(12),
            region = "stomach",
        )
        val shots = (0 until 60).map { i ->
            val atMs = from.plusDays(i * 7L).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
            ShotEntity(
                id = i + 1L,
                occurredAtEpochMs = atMs,
                zoneId = zone.id,
                wasTaken = true,
                medicationId = null,
                medicationName = if (i % 5 == 0) "Very Long Compounded Medication Name For Truncation Check" else "Zepbound",
                typeId = Catalog.TIRZEPATIDE,
                dosageStrengthMg = 2.5 + (i % 4) * 2.5,
                dosageColorHex = "#2BA59B",
                injectionSiteId = site.id,
                siteName = site.name,
                painLevel = i % 5,
                notes = "",
                createdAtEpochMs = atMs,
                updatedAtEpochMs = atMs,
            )
        }
        val records = (0 until 20).map { i ->
            val d = from.plusDays(i * 14L)
            DayRecordEntity(
                date = d.toString(),
                notes = "Day $i note",
                caloriesKcal = 1700.0 + i * 10,
                proteinG = 110.0 + i,
                carbsG = 180.0,
                fiberG = 28.0,
                waterMl = 2200.0,
                weightKg = 98.0 - i * 0.6,
                updatedAtEpochMs = nowMs,
            )
        }
        val sideEffects = listOf(
            DaySideEffectEntity(id = 1, date = from.plusDays(7).toString(), sideEffectId = null, name = "Nausea", severity = 4),
            DaySideEffectEntity(id = 2, date = from.plusDays(14).toString(), sideEffectId = null, name = "Nausea", severity = 2),
            DaySideEffectEntity(id = 3, date = from.plusDays(14).toString(), sideEffectId = null, name = "Fatigue", severity = 5),
        )
        val data = TrackerData(
            shots = shots,
            types = Catalog.types,
            medications = emptyList(),
            dosages = emptyList(),
            sites = listOf(site),
            sideEffectDefs = emptyList(),
            records = records,
            daySideEffects = sideEffects,
            settings = UserSettings(
                weightStartDate = from.toString(),
                weightStartKg = 99.0,
                goalWeightKg = 80.0,
                heightInches = 70.0,
            ),
            reminder = ReminderSettings(),
        )
        val options = ReportOptions(
            from = from,
            to = to,
            personName = "Alex Example",
            dateOfBirth = "1985-04-12",
            notes = "First paragraph line.\nSecond line after explicit newline.\n\nhttps://example.com/" + "a".repeat(120),
        )

        val sink = FakePdfSink()
        val report = PdfReport(context, fmt) { sink }
        val out = ByteArrayOutputStream()
        report.write(data, options, out, nowMs = nowMs)

        assertTrue("Expected multi-page report, got ${sink.pageTexts.size}", sink.pageTexts.size >= 2)
        assertEquals(sink.pageTexts.size, sink.finishedPages)
        assertTrue(sink.written)
        assertTrue(sink.closed)
        // Every page must contain the generated footer, not only the last page.
        sink.pageTexts.forEachIndexed { idx, texts ->
            assertTrue("Page ${idx + 1} missing footer", texts.any { it.startsWith("Generated ") })
        }
        val allText = sink.pageTexts.flatten()
        assertTrue("Expected explicit line break preserved", allText.any { it == "First paragraph line." })
        assertTrue("Expected second paragraph line", allText.any { it == "Second line after explicit newline." })
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10.5f }
        val shotRows = allText.filter { it.contains("Zepbound") || it.contains("Very Long Compounded") }
        assertTrue("Expected shot rows drawn", shotRows.isNotEmpty())
        val contentWidth = 595f - 2 * 40f
        assertTrue(
            "Expected all shot rows to fit within $contentWidth px; max=${shotRows.maxOf { bodyPaint.measureText(it) }}",
            shotRows.all { bodyPaint.measureText(it) <= contentWidth + 0.5f },
        )
        if (bodyPaint.measureText(site.name) > contentWidth) {
            assertTrue("Expected truncated shot row with ellipsis, got sample=${shotRows.first()}", shotRows.any { it.endsWith("…") })
        }
    }

    @Test
    fun `writes single page on empty data without crashing`() {
        val data = TrackerData(
            shots = emptyList(),
            types = Catalog.types,
            medications = emptyList(),
            dosages = emptyList(),
            sites = emptyList(),
            sideEffectDefs = emptyList(),
            records = emptyList(),
            daySideEffects = emptyList(),
            settings = UserSettings(),
            reminder = ReminderSettings(),
        )
        val options = ReportOptions(
            from = LocalDate.of(2026, 1, 1),
            to = LocalDate.of(2026, 3, 1),
        )

        val sink = FakePdfSink()
        val report = PdfReport(context, fmt) { sink }
        report.write(data, options, ByteArrayOutputStream())

        assertEquals(1, sink.pageTexts.size)
        assertEquals(1, sink.finishedPages)
        assertTrue(sink.written)
        assertTrue(sink.closed)
    }

    @Test
    fun `handles malformed weightStartDate and future range without crashing`() {
        val from = LocalDate.of(2026, 6, 1)
        val to = LocalDate.of(2026, 7, 1)
        val nowMs = LocalDate.of(2026, 5, 1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val data = TrackerData(
            shots = emptyList(),
            types = Catalog.types,
            medications = emptyList(),
            dosages = emptyList(),
            sites = emptyList(),
            sideEffectDefs = emptyList(),
            records = listOf(
                DayRecordEntity(date = "2026-06-10", weightKg = 88.5, updatedAtEpochMs = nowMs),
            ),
            daySideEffects = emptyList(),
            settings = UserSettings(
                weightStartDate = "not-a-valid-date",
                weightStartKg = 92.0,
            ),
            reminder = ReminderSettings(),
        )
        val options = ReportOptions(from = from, to = to)

        val sink = FakePdfSink()
        val report = PdfReport(context, fmt) { sink }
        report.write(data, options, ByteArrayOutputStream(), nowMs = nowMs)

        assertTrue(sink.pageTexts.isNotEmpty())
        assertTrue(sink.written)
        assertTrue(sink.closed)
    }

    @Test
    fun `closes document even when writeTo throws`() {
        val data = TrackerData(
            shots = emptyList(),
            types = Catalog.types,
            medications = emptyList(),
            dosages = emptyList(),
            sites = emptyList(),
            sideEffectDefs = emptyList(),
            records = emptyList(),
            daySideEffects = emptyList(),
            settings = UserSettings(),
            reminder = ReminderSettings(),
        )
        val sink = FakePdfSink(failOnWrite = true)
        val report = PdfReport(context, fmt) { sink }

        val thrown = runCatching {
            report.write(data, ReportOptions(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 1)), ByteArrayOutputStream())
        }.exceptionOrNull()

        assertTrue(thrown is IOException)
        assertTrue("PdfSink must be closed in finally", sink.closed)
    }
}
