package app.jections.report

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.graphics.withTranslation
import app.jections.R
import app.jections.core.LevelCharts
import app.jections.core.TrackerData
import app.jections.domain.Results
import app.jections.domain.Units
import app.jections.ui.Fmt
import app.jections.ui.chart.ChartPoint
import app.jections.ui.chart.ChartRenderer
import app.jections.ui.chart.ChartSeries
import app.jections.ui.chart.ChartSpec
import app.jections.ui.chart.ChartStyle
import java.io.OutputStream
import java.time.LocalDate
import java.time.ZoneId

data class ReportOptions(
    val from: LocalDate,
    val to: LocalDate,
    /** Shown in the header only; never stored. */
    val personName: String = "",
    val dateOfBirth: String = "",
    val notes: String = "",
    val includeWeight: Boolean = true,
    val includeLevels: Boolean = true,
    val includeNutrition: Boolean = true,
    val includeSideEffects: Boolean = true,
    val includeShots: Boolean = true,
    val includeNotes: Boolean = true,
)

/** Minimal page sink over [PdfDocument] so pagination and footers can be verified in JVM tests. */
internal interface PdfSink : AutoCloseable {
    fun startPage(width: Int, height: Int, pageNumber: Int): Canvas
    fun finishPage()
    fun writeTo(out: OutputStream)
}

private class AndroidPdfSink : PdfSink {
    private val doc = PdfDocument()
    private var current: PdfDocument.Page? = null

    override fun startPage(width: Int, height: Int, pageNumber: Int): Canvas {
        val page = doc.startPage(PdfDocument.PageInfo.Builder(width, height, pageNumber).create())
        current = page
        return page.canvas
    }

    override fun finishPage() {
        current?.let { doc.finishPage(it) }
        current = null
    }

    override fun writeTo(out: OutputStream) = doc.writeTo(out)
    override fun close() = doc.close()
}

/**
 * A4 PDF summary for appointments. Pure drawing: it receives a snapshot and writes to a stream,
 * so it can be unit tested and shared through FileProvider without touching the database.
 */
class PdfReport internal constructor(
    private val context: Context,
    private val fmt: Fmt,
    private val sinkFactory: () -> PdfSink,
) {
    constructor(context: Context, fmt: Fmt) : this(context, fmt, ::AndroidPdfSink)

    private val pageWidth = 595
    private val pageHeight = 842
    private val margin = 40f

    fun write(data: TrackerData, options: ReportOptions, out: OutputStream, nowMs: Long = System.currentTimeMillis()) {
        val doc = sinkFactory()
        try {
            val zone = ZoneId.systemDefault()
            var pageNo = 1
            var canvas = doc.startPage(pageWidth, pageHeight, pageNo)
            var y = margin

            val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
            val heading = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
            val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10.5f }
            val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 8.5f; color = 0xFF555555.toInt() }
            val footer = context.getString(R.string.report_footer, fmt.dateTime(nowMs), context.getString(R.string.app_name))
            val contentWidth = pageWidth - 2 * margin

            fun drawFooter() {
                canvas.drawText(footer, margin, pageHeight - margin / 2, small)
            }
            fun newPage() {
                drawFooter()
                doc.finishPage()
                pageNo++
                canvas = doc.startPage(pageWidth, pageHeight, pageNo)
                y = margin
            }
            fun space(h: Float) { if (y + h > pageHeight - margin - 24) newPage() else y += h }
            fun text(s: String, p: Paint = body, indent: Float = 0f) {
                if (y + p.textSize + 4 > pageHeight - margin - 24) newPage()
                canvas.drawText(s, margin + indent, y + p.textSize, p)
                y += p.textSize + 4
            }
            fun ellipsize(s: String, p: Paint, maxWidth: Float): String {
                if (p.measureText(s) <= maxWidth) return s
                val ellipsis = "…"
                val target = (maxWidth - p.measureText(ellipsis)).coerceAtLeast(0f)
                var lo = 0
                var hi = s.length
                while (lo < hi) {
                    val mid = (lo + hi + 1) ushr 1
                    if (p.measureText(s, 0, mid) <= target) lo = mid else hi = mid - 1
                }
                return s.substring(0, lo).trimEnd() + ellipsis
            }
            /** Wraps a paragraph to the page width, preserving explicit line breaks and breaking overlong words. */
            fun paragraph(s: String, p: Paint = body) {
                val max = contentWidth
                s.split('\n').forEach { rawLine ->
                    val trimmed = rawLine.trim()
                    if (trimmed.isEmpty()) {
                        space(p.textSize + 4)
                        return@forEach
                    }
                    var line = StringBuilder()
                    trimmed.split(Regex("\\s+")).forEach { word ->
                        if (word.isEmpty()) return@forEach
                        if (p.measureText(word) > max) {
                            if (line.isNotEmpty()) {
                                text(line.toString(), p)
                                line = StringBuilder()
                            }
                            var chunk = StringBuilder()
                            for (ch in word) {
                                val next = chunk.toString() + ch
                                if (chunk.isNotEmpty() && p.measureText(next) > max) {
                                    text(chunk.toString(), p)
                                    chunk = StringBuilder().append(ch)
                                } else {
                                    chunk.append(ch)
                                }
                            }
                            if (chunk.isNotEmpty()) line = chunk
                        } else {
                            val candidate = if (line.isEmpty()) word else "$line $word"
                            if (line.isNotEmpty() && p.measureText(candidate) > max) {
                                text(line.toString(), p)
                                line = StringBuilder(word)
                            } else {
                                line = StringBuilder(candidate)
                            }
                        }
                    }
                    if (line.isNotEmpty()) text(line.toString(), p)
                }
            }

            text(context.getString(R.string.report_title), title)
            space(2f)
            text(context.getString(R.string.report_range, fmt.date(options.from), fmt.date(options.to)), body)
            if (options.personName.isNotBlank()) text(context.getString(R.string.report_person, options.personName), body)
            if (options.dateOfBirth.isNotBlank()) text(context.getString(R.string.report_dob, options.dateOfBirth), body)
            space(6f)
            paragraph(context.getString(R.string.disclaimer_long), small)
            space(10f)

            val style = ChartStyle(axisText = 0xFF444444.toInt(), grid = 0xFFDDDDDD.toInt(), highlight = 0xFF888888.toInt(), density = 1.6f, textSizeSp = 7f)
            val chartHeight = 150f
            val chartWidth = contentWidth
            val startMs = options.from.atStartOfDay(zone).toInstant().toEpochMilli()
            val endMs = maxOf(
                options.to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli().coerceAtMost(nowMs),
                startMs,
            )
            val unit = data.settings.weightUnit

            if (options.includeWeight) {
                val weights = data.weights.filter { it.date >= options.from && it.date <= options.to }
                text(context.getString(R.string.report_weight), heading)
                if (weights.isEmpty()) {
                    text(context.getString(R.string.report_no_data), body)
                } else {
                    val configuredStart = data.settings.weightStartKg?.let { kg ->
                        data.settings.weightStartDate?.let { raw ->
                            runCatching { LocalDate.parse(raw) }.getOrNull()?.let { app.jections.domain.WeightPoint(it, kg) }
                        }
                    }
                    val m = Results.weightMetrics(weights, configuredStart, data.settings.goalWeightKg, data.settings.heightInches)
                    if (m != null) {
                        text(context.getString(R.string.report_weight_start, fmt.weight(m.startKg, unit), fmt.date(m.startDate)))
                        text(context.getString(R.string.report_weight_current, fmt.weight(m.currentKg, unit), fmt.date(m.currentDate)))
                        text(context.getString(R.string.report_weight_change, fmt.weightChange(m.changeKg, unit), fmt.percent(m.percentChange)))
                        m.avgChangePerWeekKg?.let { text(context.getString(R.string.report_weight_per_week, fmt.weightChange(it, unit))) }
                        m.bmi?.let { text(context.getString(R.string.report_bmi, fmt.number(it, 1))) }
                    }
                    space(6f)
                    if (y + chartHeight > pageHeight - margin - 24) newPage()
                    canvas.withTranslation(margin, y) {
                        ChartRenderer.draw(this, ChartSpec(
                            series = listOf(ChartSeries(weights.map { ChartPoint(Results.noonMs(it.date, zone), Units.kgTo(unit, it.kg)) },
                                0xFF17847A.toInt(), dots = weights.size < 40)),
                            xStart = startMs, xEnd = endMs, yMinFloor = null,
                            formatX = { fmt.shortDate(fmt.localDate(it)) }, formatY = { fmt.number(it, 1) },
                        ), chartWidth, chartHeight, style)
                    }
                    y += chartHeight
                    space(8f)
                }
                space(8f)
            }

            if (options.includeLevels && data.taken.isNotEmpty()) {
                val typeId = data.defaultTypeId
                text(context.getString(R.string.report_levels), heading)
                val type = data.typesById[typeId]
                val summary = data.engine.summary(data.events(typeId), nowMs)
                text(context.getString(R.string.report_levels_current,
                    fmt.levelShare(summary.currentMg, data.steadyStateMgFor(typeId)) ?: fmt.levelApprox(summary.currentMg),
                    data.displayNameFor(typeId)))
                if (y + chartHeight > pageHeight - margin - 24) newPage()
                canvas.withTranslation(margin, y) {
                    ChartRenderer.draw(this, LevelCharts.spec(data, typeId, startMs, endMs, nowMs, 0xFF2B66B8.toInt(),
                        formatX = { fmt.shortDate(fmt.localDate(it)) }, formatY = { fmt.number(it, 1) },
                        yUnit = context.getString(R.string.unit_mg)), chartWidth, chartHeight, style)
                }
                y += chartHeight
                space(6f)
                type?.let { paragraph(context.getString(R.string.report_levels_source, it.publicationTitle), small) }
                space(10f)
            }

            if (options.includeNutrition) {
                val recs = data.records.filter {
                    runCatching { LocalDate.parse(it.date) }.getOrNull()?.let { d -> d in options.from..options.to } == true
                }
                text(context.getString(R.string.report_nutrition), heading)
                val cal = recs.mapNotNull { it.caloriesKcal }
                val pro = recs.mapNotNull { it.proteinG }
                val carb = recs.mapNotNull { it.carbsG }
                val fatG = recs.mapNotNull { it.fatG }
                val fib = recs.mapNotNull { it.fiberG }
                val wat = recs.mapNotNull { it.waterMl }
                if (cal.isEmpty() && pro.isEmpty() && carb.isEmpty() && fatG.isEmpty() && fib.isEmpty() && wat.isEmpty()) {
                    text(context.getString(R.string.report_no_data))
                }
                if (cal.isNotEmpty()) text(context.resources.getQuantityString(R.plurals.report_calories, cal.size, fmt.kcal(cal.average()), cal.size))
                if (pro.isNotEmpty()) text(context.resources.getQuantityString(R.plurals.report_protein, pro.size, fmt.grams(pro.average()), pro.size))
                if (carb.isNotEmpty()) text(context.resources.getQuantityString(R.plurals.report_carbs, carb.size, fmt.grams(carb.average()), carb.size))
                if (fatG.isNotEmpty()) text(context.resources.getQuantityString(R.plurals.report_fat, fatG.size, fmt.grams(fatG.average()), fatG.size))
                if (fib.isNotEmpty()) text(context.resources.getQuantityString(R.plurals.report_fiber, fib.size, fmt.grams(fib.average()), fib.size))
                if (wat.isNotEmpty()) text(context.resources.getQuantityString(R.plurals.report_water, wat.size, fmt.fluid(wat.average(), data.settings.fluidUnit), wat.size))
                space(10f)
            }

            if (options.includeSideEffects) {
                text(context.getString(R.string.report_side_effects), heading)
                val days = data.dayEffects.filter { it.date in options.from..options.to }
                val ranked = ReportSelection.rankSideEffects(days)
                val top = ranked.take(ReportSelection.MAX_SIDE_EFFECTS)
                if (top.isEmpty()) text(context.getString(R.string.report_no_data)) else {
                    top.forEach { r ->
                        text("• " + context.resources.getQuantityString(R.plurals.report_side_effect_line, r.daysLogged, r.name, fmt.number(r.avgSeverity, 1), r.daysLogged))
                    }
                    if (ranked.size > top.size) text(context.getString(R.string.report_and_n_more, ranked.size - top.size), small)
                }
                space(10f)
            }

            if (options.includeShots) {
                text(context.getString(R.string.report_shots), heading)
                val shots = data.taken.filter { fmt.localDate(it.occurredAtEpochMs) in options.from..options.to }
                if (shots.isEmpty()) text(context.getString(R.string.report_no_data)) else {
                    text(context.resources.getQuantityString(R.plurals.report_shot_count, shots.size, shots.size), body)
                    text(context.getString(R.string.report_shots_header), small)
                    shots.forEach { s ->
                        val row = listOf(
                            fmt.date(fmt.localDate(s.occurredAtEpochMs)),
                            s.medicationName,
                            fmt.dose(s.dosageStrengthMg),
                            s.injectionSiteId?.let { data.sitesById[it]?.name } ?: s.siteName ?: "—",
                            s.painLevel?.toString() ?: "—",
                        ).joinToString("   ")
                        text(ellipsize(row, body, contentWidth))
                    }
                }
                space(10f)
            }

            if (options.includeNotes && options.notes.isNotBlank()) {
                text(context.getString(R.string.report_notes), heading)
                paragraph(options.notes)
                space(10f)
            }

            // Footer on every page.
            drawFooter()
            doc.finishPage()
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }
}

/** A side effect as ranked for the report. */
data class RankedSideEffect(val name: String, val daysLogged: Int, val avgSeverity: Double)

object ReportSelection {
    const val MAX_SIDE_EFFECTS = 5

    /** Most frequently logged first (by days logged), then by average severity, then name. */
    fun rankSideEffects(days: List<app.jections.domain.DaySideEffects>): List<RankedSideEffect> =
        days.flatMap { d -> d.effects.map { it.first to it.second } }
            .groupBy({ it.first }, { it.second })
            .map { (name, sev) -> RankedSideEffect(name, sev.size, sev.average()) }
            .sortedWith(compareByDescending<RankedSideEffect> { it.daysLogged }.thenByDescending { it.avgSeverity }.thenBy { it.name })

    /** First date with any record, for the "All history" preset; null when nothing is recorded. */
    fun firstRecordedDate(data: TrackerData, zone: ZoneId = ZoneId.systemDefault()): LocalDate? {
        val dates = buildList {
            data.shots.forEach { add(java.time.Instant.ofEpochMilli(it.occurredAtEpochMs).atZone(zone).toLocalDate()) }
            data.records.forEach { r -> runCatching { LocalDate.parse(r.date) }.getOrNull()?.let { add(it) } }
        }
        return dates.minOrNull()
    }
}
