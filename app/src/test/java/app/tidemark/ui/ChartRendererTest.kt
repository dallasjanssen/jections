package app.tidemark.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import app.tidemark.ui.chart.ChartBand
import app.tidemark.ui.chart.ChartMarker
import app.tidemark.ui.chart.ChartPoint
import app.tidemark.ui.chart.ChartRenderer
import app.tidemark.ui.chart.ChartSeries
import app.tidemark.ui.chart.ChartSpec
import app.tidemark.ui.chart.ChartStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ChartRendererTest {

    private val style = ChartStyle(
        axisText = 0xFF333333.toInt(),
        grid = 0xFFCCCCCC.toInt(),
        highlight = 0xFF000000.toInt(),
        density = 2f,
    )

    @Test
    fun `niceStep produces readable ticks and handles edge inputs`() {
        assertEquals(1.0, ChartRenderer.niceStep(0.0), 1e-9)
        assertEquals(1.0, ChartRenderer.niceStep(-3.5), 1e-9)
        assertEquals(1.0, ChartRenderer.niceStep(Double.NaN), 1e-9)
        assertEquals(1.0, ChartRenderer.niceStep(Double.POSITIVE_INFINITY), 1e-9)

        assertEquals(0.1, ChartRenderer.niceStep(0.08), 1e-9)
        assertEquals(0.2, ChartRenderer.niceStep(0.15), 1e-9)
        assertEquals(0.25, ChartRenderer.niceStep(0.23), 1e-9)
        assertEquals(0.5, ChartRenderer.niceStep(0.4), 1e-9)
        assertEquals(1.0, ChartRenderer.niceStep(0.8), 1e-9)
        assertEquals(20.0, ChartRenderer.niceStep(12.0), 1e-9)
        assertEquals(25.0, ChartRenderer.niceStep(24.0), 1e-9)
        assertEquals(50.0, ChartRenderer.niceStep(45.0), 1e-9)
    }

    @Test
    fun `layout computes bounds, handles flat series, and accounts for wider yMin label`() {
        val flatSpec = ChartSpec(
            series = listOf(ChartSeries(listOf(ChartPoint(0, 5.0), ChartPoint(100, 5.0)), color = 0xFF2BA59B.toInt())),
            xStart = 0,
            xEnd = 100,
        )
        val flatLayout = ChartRenderer.layout(flatSpec, 400f, 200f, style)
        assertTrue(flatLayout.yMax > flatLayout.yMin)
        assertTrue(flatLayout.plot.width() > 0f)
        assertTrue(flatLayout.plot.height() > 0f)

        val noAxesLayout = ChartRenderer.layout(flatSpec.copy(showAxes = false), 400f, 200f, style)
        assertEquals(2f * style.density, noAxesLayout.plot.left, 1e-3f)

        val wideMinSpec = ChartSpec(
            series = listOf(ChartSeries(listOf(ChartPoint(0, -1000.0), ChartPoint(100, 1.0)), color = 0xFF2BA59B.toInt())),
            xStart = 0,
            xEnd = 100,
            yMinFloor = null,
            formatY = { "%.0f".format(it) },
        )
        val narrowMinSpec = wideMinSpec.copy(
            series = listOf(ChartSeries(listOf(ChartPoint(0, 0.0), ChartPoint(100, 1.0)), color = 0xFF2BA59B.toInt())),
        )
        val wideLayout = ChartRenderer.layout(wideMinSpec, 400f, 200f, style)
        val narrowLayout = ChartRenderer.layout(narrowMinSpec, 400f, 200f, style)
        assertTrue(wideLayout.plot.left >= narrowLayout.plot.left)
    }

    @Test
    fun `layout xAt guards zero width and py guards degenerate y range`() {
        val zeroWidth = ChartRenderer.Layout(RectF(50f, 10f, 50f, 100f), 0.0, 10.0, 1_000L, 2_000L)
        assertEquals(1_000L, zeroWidth.xAt(75f))

        val negativeWidth = ChartRenderer.Layout(RectF(50f, 10f, 40f, 100f), 0.0, 10.0, 1_000L, 2_000L)
        assertEquals(1_000L, negativeWidth.xAt(75f))

        val flatY = ChartRenderer.Layout(RectF(10f, 10f, 210f, 110f), 5.0, 5.0, 1_000L, 2_000L)
        assertEquals(110f, flatY.py(5.0), 1e-3f)
        assertEquals(1_500L, flatY.xAt(110f))
    }

    @Test
    fun `nearestPoint searches across all series including projected points`() {
        val actualColor = 0xFF2BA59B.toInt()
        val projectedColor = 0xFF3A86D4.toInt()
        val spec = ChartSpec(
            series = listOf(
                ChartSeries(
                    points = listOf(ChartPoint(0, 1.0), ChartPoint(500, 2.0), ChartPoint(1000, 3.0)),
                    color = actualColor,
                    fill = true,
                ),
                ChartSeries(
                    points = listOf(ChartPoint(1000, 3.0), ChartPoint(1500, 2.5), ChartPoint(2000, 1.5)),
                    color = projectedColor,
                    dashed = true,
                ),
            ),
            xStart = 0,
            xEnd = 2000,
        )

        val actualHit = ChartRenderer.nearestPoint(spec, 480)
        assertNotNull(actualHit)
        assertEquals(ChartPoint(500, 2.0), actualHit!!.first)
        assertEquals(actualColor, actualHit.second)

        val projectedHit = ChartRenderer.nearestPoint(spec, 1600)
        assertNotNull(projectedHit)
        assertEquals(ChartPoint(1500, 2.5), projectedHit!!.first)
        assertEquals(projectedColor, projectedHit.second)

        val emptySpec = ChartSpec(series = emptyList(), xStart = 0, xEnd = 1000)
        assertNull(ChartRenderer.nearestPoint(emptySpec, 500))
    }

    @Test
    fun `draw renders empty, single-point, and multi-series specs on canvas`() {
        val bitmap = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val emptySpec = ChartSpec(series = emptyList(), xStart = 0, xEnd = 1000)
        val emptyLayout = ChartRenderer.draw(canvas, emptySpec, 400f, 200f, style, highlightX = 500)
        assertTrue(emptyLayout.plot.width() > 0f)

        val singleSpec = ChartSpec(
            series = listOf(ChartSeries(listOf(ChartPoint(500, 4.2)), color = 0xFF2BA59B.toInt(), fill = true, dots = true)),
            xStart = 0,
            xEnd = 1000,
        )
        val singleLayout = ChartRenderer.draw(canvas, singleSpec, 400f, 200f, style, highlightX = 500)
        assertTrue(singleLayout.yMax > singleLayout.yMin)

        val multiSpec = ChartSpec(
            series = listOf(
                ChartSeries(
                    points = listOf(ChartPoint(0, 1.0), ChartPoint(500, 3.0), ChartPoint(1000, 2.5)),
                    color = 0xFF2BA59B.toInt(),
                    fill = true,
                    dots = true,
                ),
                ChartSeries(
                    points = listOf(ChartPoint(1000, 2.5), ChartPoint(1500, 4.0), ChartPoint(2000, 2.0)),
                    color = 0xFF3A86D4.toInt(),
                    dashed = true,
                ),
            ),
            xStart = 0,
            xEnd = 2000,
            markers = listOf(ChartMarker(500, 0xFFE0604A.toInt())),
            band = ChartBand(1.5, 3.5, 0x226E9F2E),
            nowX = 1000,
            formatX = { "${it}ms" },
        )
        val multiLayout = ChartRenderer.draw(canvas, multiSpec, 400f, 200f, style, highlightX = 1520)
        assertTrue(multiLayout.plot.width() > 0f)
        assertTrue(multiLayout.yMax >= 4.0)
        bitmap.recycle()
    }
}
