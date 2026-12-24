package app.tidemark.data

import app.tidemark.domain.DaySideEffects
import app.tidemark.domain.TakenShot
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Severity for one side effect in one calendar month. */
data class MonthSeverity(val month: YearMonth, val days: Int, val avgSeverity: Double, val maxSeverity: Int)

/** Severity for one side effect while a particular medication dose was the most recent one taken. */
data class DoseSeverity(val medicationName: String, val doseMg: Double, val days: Int, val avgSeverity: Double)

/** How one side effect has behaved over time. [change] is last month's average minus the first's. */
data class SideEffectTrend(
    val name: String,
    val daysLogged: Int,
    val avgSeverity: Double,
    val months: List<MonthSeverity>,
    val byDose: List<DoseSeverity>,
) {
    val change: Double? get() = if (months.size < 2) null else months.last().avgSeverity - months.first().avgSeverity
}

object SideEffectTrends {
    /**
     * One trend per side effect, most frequently logged first (ties: higher average severity).
     * Each logged day is attributed to the latest taken shot on or before it, so the by-dose split
     * shows what was being taken when the effect was felt; days before any shot are left out of it.
     */
    fun compute(
        days: List<DaySideEffects>,
        taken: List<TakenShot>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<SideEffectTrend> {
        val shotsByDate = taken.map { Instant.ofEpochMilli(it.atEpochMs).atZone(zone).toLocalDate() to it }
            .sortedBy { it.first }
        fun doseOn(date: LocalDate): TakenShot? = shotsByDate.lastOrNull { !it.first.isAfter(date) }?.second

        data class Row(val date: LocalDate, val severity: Int)
        val byName = LinkedHashMap<String, MutableList<Row>>()
        for (d in days) for ((name, sev) in d.effects) byName.getOrPut(name) { mutableListOf() } += Row(d.date, sev)

        return byName.map { (name, rows) ->
            val months = rows.groupBy { YearMonth.from(it.date) }.toSortedMap().map { (m, r) ->
                MonthSeverity(m, r.size, r.map { it.severity }.average(), r.maxOf { it.severity })
            }
            val byDose = rows.mapNotNull { r -> doseOn(r.date)?.let { it to r.severity } }
                .groupBy { (s, _) -> s.medicationName to s.doseMg }
                .map { (k, v) -> DoseSeverity(k.first, k.second, v.size, v.map { it.second }.average()) }
                .sortedWith(compareBy({ it.medicationName }, { it.doseMg }))
            SideEffectTrend(name, rows.size, rows.map { it.severity }.average(), months, byDose)
        }.sortedWith(compareByDescending<SideEffectTrend> { it.daysLogged }.thenByDescending { it.avgSeverity }.thenBy { it.name })
    }
}
