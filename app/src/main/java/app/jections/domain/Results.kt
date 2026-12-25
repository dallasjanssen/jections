package app.jections.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A weigh-in. Day records are stored per local date; they are placed at local noon for math. */
data class WeightPoint(val date: LocalDate, val kg: Double)

data class TakenShot(
    val atEpochMs: Long,
    val doseMg: Double,
    val medicationName: String,
    /** The dose's colour, as the dose list and the calendar use it. */
    val colorHex: String?,
    val siteId: Long?,
    val siteName: String?,
    /** The injection site's own colour, so a group of sites is not coloured by dose. */
    val siteColorHex: String? = null,
    /** Pain recorded at the needle, 0-10, if any. */
    val painLevel: Int? = null,
)

data class DaySideEffects(val date: LocalDate, val effects: List<Pair<String, Int>>)

data class WeightMetrics(
    val startKg: Double,
    val startDate: LocalDate,
    val currentKg: Double,
    val currentDate: LocalDate,
    val changeKg: Double,
    val percentChange: Double,
    /** Null until at least 7 days separate start and current weigh-ins. */
    val avgChangePerWeekKg: Double?,
    val bmi: Double?,
    val goalKg: Double?,
    val remainingKg: Double?,
    /** 0..1 progress from start toward goal, null without a goal below/above start. */
    val goalProgress: Double?,
)

data class GroupStats(
    val key: String,
    val label: String,
    val colorHex: String?,
    val shots: Int,
    val daysActive: Double,
    /** Weight change measured inside this group's active periods, null if not enough weigh-ins. */
    val totalChangeKg: Double?,
    val percentChange: Double?,
    val avgChangePerWeekKg: Double?,
    val avgSideEffectSeverity: Double?,
    val sideEffectCounts: Map<String, Int>,
    /**
     * Mean injection pain recorded for this group, 0-10, null if none was recorded.
     *
     * This is the only symptom figure a per-injection-site grouping may honestly carry. Systemic
     * side effects were grouped by site too, until a specialist nurse pointed out that the
     * implied claim -- that which abdominal quadrant the needle enters changes how nauseated you
     * are -- is not a mechanism that exists, and that acting on it means abandoning sites one at
     * a time until the rotation collapses, which is the one injection-technique mistake with a
     * real consequence (lipohypertrophy). Pain at the needle is genuinely a property of where it
     * went in, so it stays.
     */
    val avgPain: Double?,
)

data class MaintenanceStats(
    val startDate: LocalDate,
    val durationDays: Long,
    val weighInDays: Int,
    val daysInRange: Int,
    val daysAtOrBelowGoal: Int,
    val percentInRange: Double,
    val lowKg: Double,
    val highKg: Double,
)

enum class MaintenanceMode { PLUS_MINUS, AT_OR_BELOW }

/** Pure analytics over shots, weights and side effects. All inputs may be sparse or empty. */
object Results {

    fun weightMetrics(
        weights: List<WeightPoint>,
        configuredStart: WeightPoint?,
        goalKg: Double?,
        heightInches: Double?,
    ): WeightMetrics? {
        val sorted = weights.sortedBy { it.date }
        val current = sorted.lastOrNull() ?: return null
        val start = configuredStart ?: sorted.first()
        val change = current.kg - start.kg
        val days = Duration.between(start.date.atStartOfDay(), current.date.atStartOfDay()).toDays()
        val perWeek = if (days >= 7) change / (days / 7.0) else null
        val remaining = goalKg?.let { current.kg - it }
        val progress = goalKg?.let { goal ->
            val total = start.kg - goal
            if (kotlin.math.abs(total) < 1e-9) null else ((start.kg - current.kg) / total).coerceIn(0.0, 1.0)
        }
        return WeightMetrics(
            startKg = start.kg, startDate = start.date,
            currentKg = current.kg, currentDate = current.date,
            changeKg = change, percentChange = if (start.kg > 0) change / start.kg * 100 else 0.0,
            avgChangePerWeekKg = perWeek,
            bmi = Units.bmi(current.kg, heightInches),
            goalKg = goalKg, remainingKg = remaining, goalProgress = progress,
        )
    }

    /** Linear interpolation of weight at [atMs]; null outside the span of weigh-ins. */
    fun weightAt(sortedPoints: List<Pair<Long, Double>>, atMs: Long): Double? {
        if (sortedPoints.isEmpty()) return null
        if (atMs < sortedPoints.first().first || atMs > sortedPoints.last().first) return null
        val idx = sortedPoints.indexOfFirst { it.first >= atMs }
        val b = sortedPoints[idx]
        if (b.first == atMs || idx == 0) return b.second
        val a = sortedPoints[idx - 1]
        val f = (atMs - a.first).toDouble() / (b.first - a.first)
        return a.second + (b.second - a.second) * f
    }

    /**
     * Groups taken shots by [keyOf] and measures each group over its *active periods*: from each
     * shot until the next taken shot (or [nowMs] for the latest one). Weight change in a period is
     * measured between interpolated weights at the period's ends, clipped to the span of weigh-ins,
     * so nothing is extrapolated.
     */
    fun groupStats(
        shots: List<TakenShot>,
        weights: List<WeightPoint>,
        sideEffects: List<DaySideEffects>,
        nowMs: Long,
        zone: ZoneId,
        keyOf: (TakenShot) -> String,
        labelOf: (TakenShot) -> String,
        /**
         * The swatch for a group. It defaults to the dose's colour, which is right for groups of
         * doses and wrong for groups of sites: those took the colour of whichever dose happened to
         * be the first shot in the group, so a screen of sites came out in one colour, and the
         * reader was shown the dose palette twice over with one of the two meaning nothing.
         *
         * It is the last parameter, so pass [labelOf] by name: a trailing lambda lands here.
         */
        colorOf: (TakenShot) -> String? = { it.colorHex },
    ): List<GroupStats> {
        val sorted = shots.sortedBy { it.atEpochMs }
        if (sorted.isEmpty()) return emptyList()
        val wp = weights.sortedBy { it.date }.map { noonMs(it.date, zone) to it.kg }
        val effectsByDate = sideEffects.associateBy { it.date }

        data class Acc(var shots: Int = 0, var ms: Long = 0, var change: Double? = null, var base: Double? = null,
                       var sevSum: Double = 0.0, var sevN: Int = 0,
                       var painSum: Double = 0.0, var painN: Int = 0,
                       val counts: MutableMap<String, Int> = mutableMapOf())
        val acc = linkedMapOf<String, Acc>()
        val first = mutableMapOf<String, TakenShot>()

        sorted.forEachIndexed { i, shot ->
            val key = keyOf(shot)
            val a = acc.getOrPut(key) { Acc() }
            first.putIfAbsent(key, shot)
            val end = if (i + 1 < sorted.size) sorted[i + 1].atEpochMs else maxOf(nowMs, shot.atEpochMs)
            a.shots++
            a.ms += end - shot.atEpochMs
            shot.painLevel?.let { a.painSum += it; a.painN++ }
            if (wp.isNotEmpty()) {
                val s = maxOf(shot.atEpochMs, wp.first().first)
                val e = minOf(end, wp.last().first)
                if (s < e) {
                    val ws = weightAt(wp, s)!!
                    val we = weightAt(wp, e)!!
                    a.change = (a.change ?: 0.0) + (we - ws)
                    if (a.base == null) a.base = ws
                }
            }
            var d = Instant.ofEpochMilli(shot.atEpochMs).atZone(zone).toLocalDate()
            val endDate = Instant.ofEpochMilli(end).atZone(zone).toLocalDate()
            while (d < endDate || (d == endDate && i + 1 >= sorted.size)) {
                effectsByDate[d]?.effects?.forEach { (name, sev) ->
                    a.sevSum += sev; a.sevN++
                    a.counts[name] = (a.counts[name] ?: 0) + 1
                }
                if (d == endDate) break
                d = d.plusDays(1)
            }
        }
        return acc.map { (key, a) ->
            val days = a.ms / 86_400_000.0
            GroupStats(
                key = key,
                label = labelOf(first.getValue(key)),
                colorHex = colorOf(first.getValue(key)),
                shots = a.shots,
                daysActive = days,
                totalChangeKg = a.change,
                percentChange = a.change?.let { c -> a.base?.let { c / it * 100 } },
                avgChangePerWeekKg = a.change?.takeIf { days >= 1 }?.let { it / (days / 7.0) },
                avgSideEffectSeverity = if (a.sevN > 0) a.sevSum / a.sevN else null,
                sideEffectCounts = a.counts.toMap(),
                avgPain = if (a.painN > 0) a.painSum / a.painN else null,
            )
        }
    }

    fun doseKey(s: TakenShot) = "${s.medicationName}|${"%.3f".format(java.util.Locale.ROOT, s.doseMg)}"

    /** Average severity per side-effect name, highest first. */
    /**
     * Mean severity per symptom, with the number of days each mean is taken over.
     *
     * The count is not decoration. This list is sorted, and the sort order is what a reader
     * takes away -- "my worst side effect is X". A mean over one day outranks a mean over
     * forty with nothing on screen to separate them, so the ranking can invert the actual
     * burden. Returning the count forces the caller to show it.
     */
    fun sideEffectAverages(days: List<DaySideEffects>): List<SideEffectAverage> =
        days.flatMap { it.effects }.groupBy({ it.first }, { it.second })
            .map { (name, sev) -> SideEffectAverage(name, sev.average(), sev.size) }
            .sortedByDescending { it.mean }

    /** A symptom's mean severity and the number of logged days behind it. */
    data class SideEffectAverage(val name: String, val mean: Double, val days: Int)

    fun maintenance(
        weights: List<WeightPoint>,
        startDate: LocalDate,
        goalKg: Double,
        mode: MaintenanceMode,
        deltaKg: Double,
        today: LocalDate,
    ): MaintenanceStats? {
        val after = weights.filter { it.date >= startDate }
        if (after.isEmpty()) return null
        val (low, high) = when (mode) {
            MaintenanceMode.PLUS_MINUS -> goalKg - deltaKg to goalKg + deltaKg
            // "At or below" ignores the range size: the goal itself is the ceiling.
            MaintenanceMode.AT_OR_BELOW -> Double.NEGATIVE_INFINITY to goalKg
        }
        val inRange = after.count { it.kg >= low - 1e-9 && it.kg <= high + 1e-9 }
        return MaintenanceStats(
            startDate = startDate,
            durationDays = Duration.between(startDate.atStartOfDay(), today.atStartOfDay()).toDays().coerceAtLeast(0),
            weighInDays = after.size,
            daysInRange = inRange,
            daysAtOrBelowGoal = after.count { it.kg <= goalKg + 1e-9 },
            percentInRange = inRange * 100.0 / after.size,
            lowKg = low, highKg = high,
        )
    }

    fun noonMs(date: LocalDate, zone: ZoneId): Long = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
}
