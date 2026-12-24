package app.tidemark.domain.pk

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

/**
 * Published pharmacokinetic inputs for one medication type.
 *
 * @property bioavailability fraction (0..1] of a subcutaneous dose that reaches circulation.
 * @property tmaxHours time from injection to peak concentration (published median/typical).
 * @property halfLifeHours terminal elimination half-life (published typical value).
 */
data class PkProfile(
    val typeId: String,
    val bioavailability: Double,
    val tmaxHours: Double,
    val halfLifeHours: Double,
) {
    init {
        require(bioavailability > 0 && bioavailability <= 1.0) { "bioavailability must be in (0, 1]" }
        require(tmaxHours > 0) { "tmax must be positive" }
        require(halfLifeHours > 0) { "half-life must be positive" }
    }
}

/**
 * One-compartment model with first-order absorption and elimination (the Bateman function).
 *
 * The amount of drug in the body after a single dose D at t = 0 is
 *
 *     A(t) = D · F · ka / (ka − ke) · (e^(−ke·t) − e^(−ka·t))      for t ≥ 0
 *
 * where `ke = ln 2 / t½` and `ka` is solved numerically so the curve peaks at the published tmax:
 *
 *     tmax = ln(ka / ke) / (ka − ke)
 *
 * Values are therefore an *estimated amount in mg*, not a blood concentration. See docs/PK_MODEL.md.
 */
class BatemanCurve(val profile: PkProfile) {
    /** Elimination rate constant, 1/h. */
    val ke: Double = LN2 / profile.halfLifeHours

    /** Absorption rate constant, 1/h, fitted to tmax. */
    val ka: Double = solveKa(profile.tmaxHours, ke)

    /** Tmax actually produced by the fitted constants (equals the published tmax unless clamped). */
    val fittedTmaxHours: Double = ln(ka / ke) / (ka - ke)

    private val scale = profile.bioavailability * ka / (ka - ke)

    /**
     * Hours after which a dose contributes less than [NEGLIGIBLE_FRACTION] of its size.
     * Shots older than this are skipped for speed; the error introduced is below 0.001 %.
     */
    val cutoffHours: Double = ln(1.0 / NEGLIGIBLE_FRACTION) / minOf(ke, ka)

    /** Estimated mg in the body per 1 mg injected, [hours] after the injection. Zero before it. */
    fun amountPerMg(hours: Double): Double {
        if (hours <= 0.0 || hours > cutoffHours) return 0.0
        return scale * (exp(-ke * hours) - exp(-ka * hours))
    }

    /** Peak amount per 1 mg injected for an isolated dose. */
    val peakPerMg: Double get() = amountPerMg(fittedTmaxHours)

    companion object {
        val LN2: Double = ln(2.0)
        const val NEGLIGIBLE_FRACTION = 1e-5

        /**
         * Solves tmax = ln(ka/ke)/(ka − ke) for ka > ke by bisection on ln(ka).
         * The right-hand side falls monotonically from 1/ke (as ka → ke) to 0 (as ka → ∞), so a
         * solution exists only when tmax < 1/ke. Longer tmax values are clamped to 0.95/ke and the
         * curve then peaks slightly earlier than published; this never happens for the seeded types.
         */
        fun solveKa(tmaxHours: Double, ke: Double): Double {
            val target = minOf(tmaxHours, 0.95 / ke)
            fun tmaxFor(ka: Double): Double =
                if (abs(ka - ke) < 1e-12) 1.0 / ke else ln(ka / ke) / (ka - ke)
            var lo = ln(ke * (1 + 1e-9))
            var hi = ln(ke * 1e6)
            repeat(200) {
                val mid = (lo + hi) / 2
                if (tmaxFor(exp(mid)) > target) lo = mid else hi = mid
            }
            return exp((lo + hi) / 2)
        }
    }
}

/** One injection fed to the engine. Only taken shots should be passed for "actual" levels. */
data class DoseEvent(val atEpochMs: Long, val doseMg: Double, val typeId: String)

data class LevelPoint(val atEpochMs: Long, val mg: Double)

data class LevelSummary(
    val currentMg: Double,
    /** Highest level in the window following the latest dose, or null without doses. */
    val peakMg: Double?,
    val peakAtEpochMs: Long?,
)

/**
 * Sums Bateman contributions of every dose (superposition). Doses of different types use their
 * own curves; summing mg across different molecules is only meaningful as a rough total, so the UI
 * charts one type at a time.
 */
class LevelEngine(profiles: Collection<PkProfile>) {
    private val curves: Map<String, BatemanCurve> = profiles.associate { it.typeId to BatemanCurve(it) }

    fun curveFor(typeId: String): BatemanCurve? = curves[typeId]

    /** Estimated total mg at [atEpochMs]. Doses after that instant contribute nothing. */
    fun levelAt(events: List<DoseEvent>, atEpochMs: Long): Double {
        var sum = 0.0
        for (e in events) {
            val curve = curves[e.typeId] ?: continue
            sum += e.doseMg * curve.amountPerMg((atEpochMs - e.atEpochMs) / MS_PER_HOUR)
        }
        return sum
    }

    /**
     * Samples the level every [stepMs] from [startMs] to [endMs] inclusive. Events are sorted once and
     * each sample only visits doses inside the contribution window, so two years of weekly doses
     * sampled hourly stays well under the 200 ms budget.
     */
    fun sample(events: List<DoseEvent>, startMs: Long, endMs: Long, stepMs: Long): List<LevelPoint> {
        require(stepMs > 0) { "stepMs must be positive" }
        if (endMs < startMs) return emptyList()
        val sorted = events.filter { curves.containsKey(it.typeId) }.sortedBy { it.atEpochMs }
        val maxCutoffMs = (sorted.maxOfOrNull { curves.getValue(it.typeId).cutoffHours } ?: 0.0) * MS_PER_HOUR
        val out = ArrayList<LevelPoint>(((endMs - startMs) / stepMs + 1).toInt())
        var first = 0
        var t = startMs
        while (t <= endMs) {
            while (first < sorted.size && t - sorted[first].atEpochMs > maxCutoffMs) first++
            var sum = 0.0
            var i = first
            while (i < sorted.size && sorted[i].atEpochMs <= t) {
                val e = sorted[i]
                sum += e.doseMg * curves.getValue(e.typeId).amountPerMg((t - e.atEpochMs) / MS_PER_HOUR)
                i++
            }
            out += LevelPoint(t, sum)
            t += stepMs
        }
        return out
    }

    /**
     * Current level plus the peak reached after the most recent dose (searched at 15-minute
     * resolution up to three tmax values after it, or until now if that is earlier).
     */
    fun summary(events: List<DoseEvent>, nowMs: Long): LevelSummary {
        val past = events.filter { it.atEpochMs <= nowMs && curves.containsKey(it.typeId) }
        val latest = past.maxByOrNull { it.atEpochMs } ?: return LevelSummary(0.0, null, null)
        val curve = curves.getValue(latest.typeId)
        val windowEnd = latest.atEpochMs + (curve.fittedTmaxHours * 3 * MS_PER_HOUR).toLong()
        val points = sample(past, latest.atEpochMs, windowEnd, 15 * 60_000L)
        val peak = points.maxByOrNull { it.mg }
        return LevelSummary(levelAt(past, nowMs), peak?.mg, peak?.atEpochMs)
    }

    companion object {
        const val MS_PER_HOUR = 3_600_000.0
    }
}
