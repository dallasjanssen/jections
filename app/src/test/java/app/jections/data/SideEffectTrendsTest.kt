package app.jections.data

import app.jections.domain.DaySideEffects
import app.jections.domain.TakenShot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

class SideEffectTrendsTest {
    private fun shot(date: String, mg: Double) = TakenShot(
        LocalDate.parse(date).atTime(9, 0).toInstant(ZoneOffset.UTC).toEpochMilli(), mg, "Med", null, null, null,
    )
    private fun day(date: String, vararg e: Pair<String, Int>) = DaySideEffects(LocalDate.parse(date), e.toList())

    @Test
    fun ranksByDaysThenSeverityAndSplitsMonthsAndDoses() {
        val days = listOf(
            day("2025-01-10", "Nausea" to 6, "Fatigue" to 9),
            day("2025-01-20", "Nausea" to 4),
            day("2025-02-12", "Nausea" to 2),
        )
        val shots = listOf(shot("2025-01-01", 2.5), shot("2025-02-01", 5.0))
        val t = SideEffectTrends.compute(days, shots, ZoneOffset.UTC)
        assertEquals(listOf("Nausea", "Fatigue"), t.map { it.name })
        val n = t[0]
        assertEquals(3, n.daysLogged)
        assertEquals(listOf(YearMonth.of(2025, 1), YearMonth.of(2025, 2)), n.months.map { it.month })
        assertEquals(5.0, n.months[0].avgSeverity, 1e-9)
        // January holds two logged days and February one, which is not enough to compare:
        // the months are still reported, the difference between them is not.
        assertNull(n.change)
        assertEquals(listOf(2.5, 5.0), n.byDose.map { it.doseMg })
        assertEquals(2, n.byDose[0].days)
        assertNull(t[1].change)
    }

    @Test
    fun `a month with enough logged days is compared`() {
        val days = listOf(
            day("2025-01-05", "Nausea" to 8), day("2025-01-12", "Nausea" to 8), day("2025-01-20", "Nausea" to 8),
            day("2025-03-05", "Nausea" to 2), day("2025-03-12", "Nausea" to 2), day("2025-03-20", "Nausea" to 2),
        )
        val t = SideEffectTrends.compute(days, listOf(shot("2025-01-01", 2.5)), ZoneOffset.UTC)
        assertEquals(-6.0, t[0].change!!, 1e-9)
    }

    @Test
    fun `one thin month at either end withholds the comparison`() {
        val thinLast = listOf(
            day("2025-01-05", "Nausea" to 8), day("2025-01-12", "Nausea" to 8), day("2025-01-20", "Nausea" to 8),
            day("2025-03-05", "Nausea" to 2),
        )
        assertNull(SideEffectTrends.compute(thinLast, listOf(shot("2025-01-01", 2.5)), ZoneOffset.UTC)[0].change)

        val thinFirst = listOf(
            day("2025-01-05", "Nausea" to 8),
            day("2025-03-05", "Nausea" to 2), day("2025-03-12", "Nausea" to 2), day("2025-03-20", "Nausea" to 2),
        )
        assertNull(SideEffectTrends.compute(thinFirst, listOf(shot("2025-01-01", 2.5)), ZoneOffset.UTC)[0].change)
    }

    @Test
    fun daysBeforeAnyShotAreExcludedFromDoseSplit() {
        val t = SideEffectTrends.compute(listOf(day("2025-01-01", "Nausea" to 3)), listOf(shot("2025-01-05", 2.5)), ZoneOffset.UTC)
        assertEquals(emptyList<DoseSeverity>(), t[0].byDose)
    }
}
