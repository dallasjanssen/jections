package app.jections.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class NextShotLayoutTest {
    private val today = LocalDate.of(2026, 3, 20)
    private fun w(daysAgo: Long, kg: Double) = WeightPoint(today.minusDays(daysAgo), kg)

    @Test fun `tier grows with the widget`() {
        assertEquals(WidgetTier.SMALL, WidgetTier.forSize(130f, 50f))
        assertEquals(WidgetTier.MEDIUM, WidgetTier.forSize(130f, 130f))
        assertEquals(WidgetTier.MEDIUM, WidgetTier.forSize(300f, 130f))
        assertEquals(WidgetTier.MEDIUM, WidgetTier.forSize(130f, 320f))
        assertEquals(WidgetTier.LARGE, WidgetTier.forSize(300f, 320f))
    }

    @Test fun `weekly change uses the closest weigh-in at least a week old`() {
        val change = WeightTrend.weeklyChangeKg(listOf(w(12, 100.0), w(8, 99.0), w(3, 98.5), w(0, 98.0)))
        assertEquals(-1.0, change!!, 1e-9)
    }

    @Test fun `no weekly change without a comparable weigh-in`() {
        assertNull(WeightTrend.weeklyChangeKg(emptyList()))
        assertNull(WeightTrend.weeklyChangeKg(listOf(w(0, 98.0))))
        assertNull(WeightTrend.weeklyChangeKg(listOf(w(3, 99.0), w(0, 98.0))))
        assertNull(WeightTrend.weeklyChangeKg(listOf(w(30, 105.0), w(0, 98.0))))
    }
}
