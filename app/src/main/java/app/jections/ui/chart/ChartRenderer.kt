package app.jections.ui.chart

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.withClip
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

data class ChartPoint(val x: Long, val y: Double)

data class ChartSeries(
    val points: List<ChartPoint>,
    val color: Int,
    val fill: Boolean = false,
    val dashed: Boolean = false,
    val strokeWidth: Float = 2.5f,
    /** Draw a dot at every point (for sparse data such as weigh-ins). */
    val dots: Boolean = false,
)

/** A vertical marker, e.g. a shot, drawn as a small tick in the gutter below the x axis. */
data class ChartMarker(val x: Long, val color: Int)

data class ChartBand(val yLow: Double, val yHigh: Double, val color: Int)

data class ChartStyle(
    val axisText: Int,
    val grid: Int,
    val highlight: Int,
    val density: Float,
    val textSizeSp: Float = 13f,
)

data class ChartSpec(
    val series: List<ChartSeries>,
    val xStart: Long,
    val xEnd: Long,
    val markers: List<ChartMarker> = emptyList(),
    val band: ChartBand? = null,
    val yMinFloor: Double? = 0.0,
    val formatY: (Double) -> String = { "%.1f".format(it) },
    val formatX: (Long) -> String = { "" },
    val xTickCount: Int = 4,
    val showAxes: Boolean = true,
    /** Vertical "now" line. */
    val nowX: Long? = null,
    /**
     * What the y numbers are in, drawn once at the top of the axis. The charts read "0 / 5 / 10",
     * "200 / 210 / 220" and "0 / 1,000 / 2,000" with the unit stated only in the prose around
     * them, so a chart read on its own -- or by a screen reader moving between the axis labels --
     * carried no unit at all.
     */
    val yUnit: String? = null,
)

/**
 * Draws line charts onto a plain [android.graphics.Canvas], so the same code renders the in-app
 * charts (via Compose's native canvas), PDF report pages and widget bitmaps.
 */
object ChartRenderer {

    data class Layout(val plot: RectF, val yMin: Double, val yMax: Double, val xStart: Long, val xEnd: Long) {
        fun px(x: Long): Float = plot.left + (x - xStart).toFloat() / max(1, xEnd - xStart) * plot.width()
        fun py(y: Double): Float = if (yMax <= yMin) plot.bottom else plot.bottom - ((y - yMin) / (yMax - yMin)).toFloat() * plot.height()
        fun xAt(px: Float): Long = if (plot.width() <= 0f) xStart else xStart + ((px - plot.left) / plot.width() * (xEnd - xStart)).toLong()
    }

    /** Closest point to [x] across all series, paired with its series color. */
    fun nearestPoint(spec: ChartSpec, x: Long): Pair<ChartPoint, Int>? =
        spec.series
            .asSequence()
            .flatMap { s -> s.points.asSequence().map { pt -> pt to s.color } }
            .minByOrNull { (pt, _) -> abs(pt.x - x) }

    fun layout(spec: ChartSpec, width: Float, height: Float, style: ChartStyle): Layout {
        val d = style.density
        val values = spec.series.flatMap { s -> s.points.filter { it.x in spec.xStart..spec.xEnd }.map { it.y } } +
            listOfNotNull(spec.band?.yLow?.takeIf { it.isFinite() }, spec.band?.yHigh?.takeIf { it.isFinite() })
        var lo = values.minOrNull() ?: 0.0
        var hi = values.maxOrNull() ?: 1.0
        spec.yMinFloor?.let { lo = minOf(lo, it) }
        if (abs(hi - lo) < 1e-9) { hi += 1.0; lo -= if (spec.yMinFloor != null && lo <= spec.yMinFloor) 0.0 else 1.0 }
        val step = niceStep((hi - lo) / 4)
        // The bounds frame the data; the gridlines are what land on round numbers. Snapping the
        // bounds themselves did both jobs badly. A weight series running 200.9 to 225 floored to
        // exactly 200 and drew the line along the bottom rule, reading as a value that had hit
        // the bottom of its range; dropping it a whole step to 190 cleared the rule but left the
        // series in the top two thirds of the plot, because a 24 lb spread takes a 10 lb step and
        // there is nothing between. Pad by a fraction of the range instead, and let the gridlines
        // fall on the multiples of the step that happen to lie inside. A floor the caller set is
        // still honoured, so a level chart asked to start at zero gets no negative headroom.
        val pad = (hi - lo) * 0.08
        val yMin = if (spec.yMinFloor != null) max(spec.yMinFloor, lo - pad) else lo - pad
        val yMax = hi + pad
        val textPaint = Paint().apply { textSize = style.textSizeSp * d }
        val labelWidth = if (spec.showAxes) {
            maxOf(textPaint.measureText(spec.formatY(yMin)), textPaint.measureText(spec.formatY(yMax))) + 8 * d
        } else 2 * d
        val bottom = if (spec.showAxes) height - (style.textSizeSp + 10) * d else height - 4 * d
        // Room above the top gridline for the y-axis unit, when there is one.
        //
        // The unit is drawn in the gutter at a baseline one text-height from the top of the
        // canvas, while the topmost tick label sits at the top gridline. At a fixed 8dp inset the
        // two were superimposed -- "mg" printed over "15" on the Summary chart, both unreadable,
        // at the default font size and worse at every step up from it.
        val top = if (spec.showAxes && spec.yUnit != null) textPaint.textSize + 6 * d else 8 * d
        return Layout(RectF(labelWidth, top, width - 6 * d, bottom), yMin, yMax, spec.xStart, spec.xEnd)
    }

    fun draw(canvas: Canvas, spec: ChartSpec, width: Float, height: Float, style: ChartStyle, highlightX: Long? = null): Layout {
        val l = layout(spec, width, height, style)
        val d = style.density
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = style.axisText; textSize = style.textSizeSp * d }
        val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = style.grid; strokeWidth = 1 * d }

        spec.band?.let { b ->
            val p = Paint().apply { color = b.color }
            val top = if (b.yHigh.isFinite()) l.py(b.yHigh.coerceAtMost(l.yMax)) else l.plot.top
            val bot = if (b.yLow.isFinite()) l.py(b.yLow.coerceAtLeast(l.yMin)) else l.plot.bottom
            canvas.drawRect(l.plot.left, top, l.plot.right, bot, p)
        }

        if (spec.showAxes) {
            val step = niceStep((l.yMax - l.yMin) / 4)
            // From the first multiple of the step inside the plot, not from the plot's floor:
            // the floor is wherever the data put it, and labelling it gave readings like "198.97".
            var y = ceil(l.yMin / step) * step
            var count = 0
            while (y <= l.yMax + 1e-9 && count++ < 30) {
                val py = l.py(y)
                canvas.drawLine(l.plot.left, py, l.plot.right, py, grid)
                val label = spec.formatY(y)
                canvas.drawText(label, l.plot.left - 6 * d - text.measureText(label), py + text.textSize / 3, text)
                y += step
            }
            // In the axis gutter, above the highest number, not inside the plot: drawn inside it
            // the label sat underneath the series whenever the data ran near the top of the
            // chart, which on a levels chart at steady state is most of the time.
            spec.yUnit?.let { canvas.drawText(it, l.plot.left - 6 * d - text.measureText(it), text.textSize, text) }
            val n = spec.xTickCount.coerceAtLeast(2)
            for (i in 0 until n) {
                val x = spec.xStart + (spec.xEnd - spec.xStart) * i / (n - 1)
                val label = spec.formatX(x)
                val w = text.measureText(label)
                val minX = l.plot.left + w / 2
                val maxX = max(minX, l.plot.right - w / 2)
                val px = l.px(x).coerceIn(minX, maxX)
                canvas.drawText(label, px - w / 2, height - 2 * d, text)
            }
        }

        spec.nowX?.takeIf { it in spec.xStart..spec.xEnd }?.let { nx ->
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = style.axisText; alpha = 110; strokeWidth = 1 * d
                pathEffect = DashPathEffect(floatArrayOf(3 * d, 3 * d), 0f)
            }
            canvas.drawLine(l.px(nx), l.plot.top, l.px(nx), l.plot.bottom, p)
        }

        canvas.withClip(l.plot.left, l.plot.top - 4 * d, l.plot.right + 4 * d, l.plot.bottom + 1) {
            spec.series.forEach { s -> drawSeries(this, l, s, d) }
        }

        // Ticks in the gutter under the axis, not dots on the plot floor. Drawn on the floor they
        // sat exactly on the lowest gridline -- on a weight chart that is a plausible weight, and
        // reviewers read a row of them as a flat series of weigh-ins rather than as injections.
        val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        spec.markers.filter { it.x in spec.xStart..spec.xEnd }.forEach { m ->
            markerPaint.color = m.color
            val px = l.px(m.x)
            canvas.drawRect(px - 1.25f * d, l.plot.bottom + 2 * d, px + 1.25f * d, l.plot.bottom + 7 * d, markerPaint)
        }

        if (highlightX != null) {
            nearestPoint(spec, highlightX)?.let { (pt, color) ->
                val px = l.px(pt.x); val py = l.py(pt.y)
                val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = style.highlight; strokeWidth = 1.5f * d }
                canvas.drawLine(px, l.plot.top, px, l.plot.bottom, line)
                canvas.drawCircle(px, py, 5 * d, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
                canvas.drawCircle(px, py, 2.5f * d, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = 0xFFFFFFFF.toInt() })
            }
        }
        return l
    }

    private fun drawSeries(canvas: Canvas, l: Layout, s: ChartSeries, d: Float) {
        val pts = s.points.sortedBy { it.x }
        if (pts.isEmpty()) return
        val path = Path()
        pts.forEachIndexed { i, p ->
            val x = l.px(p.x); val y = l.py(p.y)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        if (s.fill && pts.size > 1) {
            val fillPath = Path(path).apply {
                lineTo(l.px(pts.last().x), l.plot.bottom); lineTo(l.px(pts.first().x), l.plot.bottom); close()
            }
            val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, l.plot.top, 0f, l.plot.bottom,
                    (s.color and 0x00FFFFFF) or (0x55 shl 24), (s.color and 0x00FFFFFF) or (0x05 shl 24), Shader.TileMode.CLAMP)
            }
            canvas.drawPath(fillPath, fp)
        }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = s.color; style = Paint.Style.STROKE; strokeWidth = s.strokeWidth * d
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            if (s.dashed) pathEffect = DashPathEffect(floatArrayOf(6 * d, 5 * d), 0f)
        }
        if (pts.size == 1) {
            canvas.drawCircle(l.px(pts[0].x), l.py(pts[0].y), 3.5f * d, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = s.color })
        } else {
            canvas.drawPath(path, stroke)
        }
        if (s.dots) {
            val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = s.color }
            pts.forEach { canvas.drawCircle(l.px(it.x), l.py(it.y), 3f * d, dot) }
        }
    }

    /** 1, 2, 2.5 or 5 × 10ⁿ: readable gridline spacing. */
    fun niceStep(raw: Double): Double {
        if (raw <= 0 || !raw.isFinite()) return 1.0
        val exp = floor(log10(raw))
        val f = raw / 10.0.pow(exp)
        val nice = when {
            f <= 1 -> 1.0
            f <= 2 -> 2.0
            f <= 2.5 -> 2.5
            f <= 5 -> 5.0
            else -> 10.0
        }
        return nice * 10.0.pow(exp)
    }
}
