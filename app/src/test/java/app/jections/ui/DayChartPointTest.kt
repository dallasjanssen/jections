package app.jections.ui

import app.jections.domain.Results
import app.jections.ui.chart.ChartPoint
import app.jections.ui.chart.ChartRenderer
import app.jections.ui.chart.ChartSeries
import app.jections.ui.chart.ChartSpec
import app.jections.ui.chart.ChartStyle
import app.jections.ui.screens.results.dayX
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class DayChartPointTest {
    private val today = LocalDate.of(2026, 12, 24)
    private val zone = ZoneOffset.UTC
    private val noon = Results.noonMs(today, zone)
    private val style = ChartStyle(axisText = 0, grid = 0, highlight = 0, density = 1f)

    private fun layoutFor(startMs: Long, endMs: Long) = ChartRenderer.layout(
        ChartSpec(
            series = listOf(ChartSeries(listOf(ChartPoint(dayX(today, zone, startMs, endMs), 231.0)), 0)),
            xStart = startMs, xEnd = endMs, yMinFloor = null,
        ),
        400f, 200f, style,
    )

    private fun assertAxisAround231(l: ChartRenderer.Layout) =
        assertTrue("axis ${l.yMin}..${l.yMax}", l.yMin in 225.0..231.0 && l.yMax in 231.0..237.0)

    @Test
    fun `a lone weigh-in logged before noon still scales the axis`() =
        assertAxisAround231(layoutFor(noon - 30 * 86_400_000L, noon - 3 * 3_600_000L))

    @Test
    fun `a lone weigh-in on the first day of the window still scales the axis`() =
        assertAxisAround231(layoutFor(noon + 3_600_000L, noon + 30 * 86_400_000L))
}
