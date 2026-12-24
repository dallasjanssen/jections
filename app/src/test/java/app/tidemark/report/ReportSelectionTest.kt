package app.tidemark.report

import app.tidemark.domain.DaySideEffects
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ReportSelectionTest {
    private fun day(d: Int, vararg e: Pair<String, Int>) = DaySideEffects(LocalDate.of(2025, 1, d), e.toList())

    @Test
    fun ranksByDaysLoggedThenSeverity() {
        val days = listOf(
            day(1, "Rare" to 10, "Common" to 2, "Mid" to 5),
            day(2, "Common" to 3, "Mid" to 6),
            day(3, "Common" to 1),
        )
        val r = ReportSelection.rankSideEffects(days)
        assertEquals(listOf("Common", "Mid", "Rare"), r.map { it.name })
        assertEquals(3, r[0].daysLogged)
        assertEquals(2.0, r[0].avgSeverity, 1e-9)
    }

    @Test
    fun tiesBreakOnSeverity() {
        val r = ReportSelection.rankSideEffects(listOf(day(1, "A" to 2, "B" to 8)))
        assertEquals(listOf("B", "A"), r.map { it.name })
    }
}
