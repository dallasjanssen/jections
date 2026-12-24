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
        assertEquals(-3.0, n.change!!, 1e-9)
        assertEquals(listOf(2.5, 5.0), n.byDose.map { it.doseMg })
        assertEquals(2, n.byDose[0].days)
        assertNull(t[1].change)
    }

    @Test
    fun daysBeforeAnyShotAreExcludedFromDoseSplit() {
        val t = SideEffectTrends.compute(listOf(day("2025-01-01", "Nausea" to 3)), listOf(shot("2025-01-05", 2.5)), ZoneOffset.UTC)
        assertEquals(emptyList<DoseSeverity>(), t[0].byDose)
    }
}
