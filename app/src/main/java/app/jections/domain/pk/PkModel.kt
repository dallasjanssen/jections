package app.jections.domain.pk

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/** Which mathematical model backs a medication type's estimate. */
enum class PkStructure {
    /**
     * One-compartment model with first-order absorption, parameterised from a label's published
     * tmax, half-life and bioavailability. Used where no population PK model is available.
     */
    BATEMAN,

    /**
     * Two-compartment model with first-order absorption, using parameters estimated in a published
     * population pharmacokinetic analysis. Preferred: the absorption rate is fitted to measured
     * concentrations rather than inferred, and exposure scales with the user's body weight.
     */
    TWO_COMPARTMENT,
}

/**
 * Parameters of a published population pharmacokinetic model.
 *
 * Clearances and volumes are the typical values at [referenceWeightKg] and are scaled
 * allometrically to the individual. All rates are per hour and all volumes litres.
 *
 * @property absorptionRatePerH ka, estimated in the analysis (not inferred from tmax).
 * @property clearanceLPerH CL at the reference weight.
 * @property interCompartmentalLPerH Q at the reference weight.
 * @property centralVolumeL Vc at the reference weight.
 * @property peripheralVolumeL Vp at the reference weight.
 * @property clearanceWeightExponent allometric exponent applied to CL and Q.
 * @property volumeWeightExponent allometric exponent applied to Vc and Vp.
 */
data class PopPkParameters(
    val absorptionRatePerH: Double,
    val clearanceLPerH: Double,
    val interCompartmentalLPerH: Double,
    val centralVolumeL: Double,
    val peripheralVolumeL: Double,
    val referenceWeightKg: Double,
    val clearanceWeightExponent: Double,
    val volumeWeightExponent: Double,
) {
    init {
        require(absorptionRatePerH > 0) { "ka must be positive" }
        require(clearanceLPerH > 0) { "CL must be positive" }
        require(interCompartmentalLPerH > 0) { "Q must be positive" }
        require(centralVolumeL > 0) { "Vc must be positive" }
        require(peripheralVolumeL > 0) { "Vp must be positive" }
        require(referenceWeightKg > 0) { "reference weight must be positive" }
    }
}

/**
 * Pharmacokinetic inputs for one medication type.
 *
 * [bioavailability], [tmaxHours] and [halfLifeHours] are always present: they drive the
 * [PkStructure.BATEMAN] model and are what the app shows the user as published facts. When
 * [structure] is [PkStructure.TWO_COMPARTMENT], [popPk] additionally carries the estimated
 * parameters of a population PK analysis, and those drive the curve.
 *
 * @property bioavailability fraction (0..1] of a subcutaneous dose that reaches circulation.
 * @property tmaxHours published time from injection to peak *concentration*. Note this is not the
 *   time of peak amount in the body, which is later whenever distribution is multi-compartment.
 * @property halfLifeHours published terminal elimination half-life.
 */
data class PkProfile(
    val typeId: String,
    val bioavailability: Double,
    val tmaxHours: Double,
    val halfLifeHours: Double,
    val structure: PkStructure = PkStructure.BATEMAN,
    val popPk: PopPkParameters? = null,
) {
    init {
        require(bioavailability > 0 && bioavailability <= 1.0) { "bioavailability must be in (0, 1]" }
        require(tmaxHours > 0) { "tmax must be positive" }
        require(halfLifeHours > 0) { "half-life must be positive" }
        require(structure != PkStructure.TWO_COMPARTMENT || popPk != null) {
            "a two-compartment type needs population PK parameters"
        }
    }
}

/**
 * The amount of drug a single 1 mg dose leaves in the body over time.
 *
 * Implementations model *amount in the body* in milligrams — drug absorbed and not yet eliminated —
 * so values are on the same scale as the injected dose. They are not blood concentrations.
 * See docs/PK_MODEL.md.
 */
interface DoseCurve {
    /** Estimated mg in the body per 1 mg injected, [hours] after the injection. Zero before it. */
    fun amountPerMg(hours: Double): Double

    /** Hours after which a dose's contribution is negligible and may be skipped. */
    val cutoffHours: Double

    /** Hours from injection to the peak *amount in the body*. */
    val peakTimeHours: Double

    /** Peak amount per 1 mg injected for an isolated dose. */
    val peakPerMg: Double get() = amountPerMg(peakTimeHours)
}

/** A dose contributes nothing measurable once it falls below this fraction of its size. */
private const val NEGLIGIBLE_FRACTION = 1e-5

private val LN2: Double = ln(2.0)

/**
 * One-compartment model with first-order absorption and elimination (the Bateman function).
 *
 *     A(t) = D · F · ka / (ka − ke) · (e^(−ke·t) − e^(−ka·t))      for t ≥ 0
 *
 * `ke = ln 2 / t½`, and `ka` is solved numerically so the curve peaks at the published tmax:
 *
 *     tmax = ln(ka / ke) / (ka − ke)
 *
 * This is the fallback for types with no published population PK analysis. It treats the published
 * tmax as the time of peak *amount*, which is only strictly true for one-compartment disposition;
 * where a population model exists, [TwoCompartmentCurve] is used instead.
 */
class BatemanCurve(val profile: PkProfile) : DoseCurve {
    /** Elimination rate constant, 1/h. */
    val ke: Double = LN2 / profile.halfLifeHours

    /** Absorption rate constant, 1/h, inferred from tmax. */
    val ka: Double = solveKa(profile.tmaxHours, ke)

    /** Tmax actually produced by the fitted constants (equals the published tmax unless clamped). */
    val fittedTmaxHours: Double = ln(ka / ke) / (ka - ke)

    private val scale = profile.bioavailability * ka / (ka - ke)

    override val cutoffHours: Double = ln(1.0 / NEGLIGIBLE_FRACTION) / minOf(ke, ka)

    override val peakTimeHours: Double get() = fittedTmaxHours

    override fun amountPerMg(hours: Double): Double {
        if (hours <= 0.0 || hours > cutoffHours) return 0.0
        return scale * (exp(-ke * hours) - exp(-ka * hours))
    }

    companion object {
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

/**
 * Two-compartment model with first-order absorption, driven by published population PK estimates.
 *
 * Depot → central ⇄ peripheral, with elimination from the central compartment:
 *
 *     dAd/dt = −ka·Ad
 *     dAc/dt =  ka·Ad − (k10 + k12)·Ac + k21·Ap
 *     dAp/dt =  k12·Ac − k21·Ap
 *
 * where `k10 = CL/Vc`, `k12 = Q/Vc` and `k21 = Q/Vp`. The amount in the body is `Ac + Ap`, which
 * has the closed form used below: a sum of three exponentials in `ka` and the hybrid rate constants
 * λ1, λ2 (the roots of `λ² − (k10 + k12 + k21)·λ + k10·k21 = 0`). The closed form agrees with
 * fourth-order Runge-Kutta integration of the system above to twelve significant figures, which the
 * test suite asserts.
 *
 * Clearances and volumes are scaled allometrically from the analysis's reference weight to
 * [weightKg]. Passing a null weight uses the reference weight, which reproduces the published
 * typical individual.
 */
class TwoCompartmentCurve(
    val profile: PkProfile,
    weightKg: Double? = null,
) : DoseCurve {
    private val pop: PopPkParameters = requireNotNull(profile.popPk) {
        "TwoCompartmentCurve needs population PK parameters"
    }

    /** Body weight the parameters were scaled to. */
    val scaledToWeightKg: Double = weightKg?.takeIf { it > 0 } ?: pop.referenceWeightKg

    private val weightRatio = scaledToWeightKg / pop.referenceWeightKg
    private val clearanceFactor = weightRatio.pow(pop.clearanceWeightExponent)
    private val volumeFactor = weightRatio.pow(pop.volumeWeightExponent)

    /** Clearance for this individual, L/h. */
    val clearanceLPerH: Double = pop.clearanceLPerH * clearanceFactor

    /** Central volume for this individual, L. */
    val centralVolumeL: Double = pop.centralVolumeL * volumeFactor

    /** Peripheral volume for this individual, L. */
    val peripheralVolumeL: Double = pop.peripheralVolumeL * volumeFactor

    private val q = pop.interCompartmentalLPerH * clearanceFactor

    private val k10 = clearanceLPerH / centralVolumeL
    private val k12 = q / centralVolumeL
    private val k21 = q / peripheralVolumeL

    /** The faster hybrid rate constant (α), 1/h. */
    val lambda1: Double

    /** The slower hybrid rate constant (β) — the terminal phase, 1/h. */
    val lambda2: Double

    /**
     * Absorption rate constant, 1/h. Nudged by a relative 10⁻⁶ if it coincides with a hybrid rate
     * constant, which would make the closed form divide by zero. The displacement is far below the
     * precision of any published estimate.
     */
    val ka: Double

    init {
        val b = k10 + k12 + k21
        val root = sqrt(b * b - 4.0 * k10 * k21)
        lambda1 = (b + root) / 2.0
        lambda2 = (b - root) / 2.0
        var k = pop.absorptionRatePerH
        if (abs(k - lambda1) < lambda1 * 1e-6) k = lambda1 * (1 + 1e-6)
        if (abs(k - lambda2) < lambda2 * 1e-6) k = lambda2 * (1 + 1e-6)
        ka = k
    }

    /** Terminal elimination half-life implied by the model, hours. */
    val terminalHalfLifeHours: Double = LN2 / lambda2

    private val f = profile.bioavailability
    private val cA = (k21 - ka) / ((lambda1 - ka) * (lambda2 - ka))
    private val c1 = (k21 - lambda1) / ((ka - lambda1) * (lambda2 - lambda1))
    private val c2 = (k21 - lambda2) / ((ka - lambda2) * (lambda1 - lambda2))
    private val pA = 1.0 / ((lambda1 - ka) * (lambda2 - ka))
    private val p1 = 1.0 / ((ka - lambda1) * (lambda2 - lambda1))
    private val p2 = 1.0 / ((ka - lambda2) * (lambda1 - lambda2))

    override val cutoffHours: Double = ln(1.0 / NEGLIGIBLE_FRACTION) / minOf(ka, lambda2)

    override fun amountPerMg(hours: Double): Double {
        if (hours <= 0.0 || hours > cutoffHours) return 0.0
        val ea = exp(-ka * hours)
        val e1 = exp(-lambda1 * hours)
        val e2 = exp(-lambda2 * hours)
        val central = ka * (cA * ea + c1 * e1 + c2 * e2)
        val peripheral = ka * k12 * (pA * ea + p1 * e1 + p2 * e2)
        return (f * (central + peripheral)).coerceAtLeast(0.0)
    }

    /**
     * Hours to the peak amount in the body, found by ternary search. The curve rises from zero and
     * falls back to zero with a single maximum, so the search converges; 200 iterations put it well
     * inside a second.
     */
    override val peakTimeHours: Double = run {
        var lo = 0.0
        var hi = cutoffHours
        repeat(200) {
            val a = lo + (hi - lo) / 3.0
            val b = hi - (hi - lo) / 3.0
            if (amountPerMg(a) < amountPerMg(b)) lo = a else hi = b
        }
        (lo + hi) / 2.0
    }

    /** Concentration in the central compartment, mg/L, per 1 mg injected. */
    fun centralConcentrationPerMg(hours: Double): Double {
        if (hours <= 0.0) return 0.0
        val central = ka * (cA * exp(-ka * hours) + c1 * exp(-lambda1 * hours) + c2 * exp(-lambda2 * hours))
        return (f * central / centralVolumeL).coerceAtLeast(0.0)
    }

    /**
     * Hours to peak concentration. This is the quantity published labels report as tmax, and it is
     * earlier than [peakTimeHours] because the drug keeps distributing into the peripheral
     * compartment after the central compartment has peaked.
     */
    val concentrationTmaxHours: Double = run {
        var lo = 0.0
        var hi = cutoffHours
        repeat(200) {
            val a = lo + (hi - lo) / 3.0
            val b = hi - (hi - lo) / 3.0
            if (centralConcentrationPerMg(a) < centralConcentrationPerMg(b)) lo = a else hi = b
        }
        (lo + hi) / 2.0
    }
}

/** Builds the curve a profile asks for, scaled to [weightKg] where the model supports it. */
fun PkProfile.toCurve(weightKg: Double? = null): DoseCurve = when (structure) {
    PkStructure.BATEMAN -> BatemanCurve(this)
    PkStructure.TWO_COMPARTMENT -> TwoCompartmentCurve(this, weightKg)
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
 * Sums the contributions of every dose (superposition, which is exact for first-order kinetics).
 * Doses of different types use their own curves; summing mg across different molecules is only
 * meaningful as a rough total, so the UI charts one type at a time.
 *
 * @param bodyWeightKg the user's most recent weight, used to scale population PK models to them.
 *   Null uses each analysis's reference individual.
 */
class LevelEngine(profiles: Collection<PkProfile>, val bodyWeightKg: Double? = null) {
    private val curves: Map<String, DoseCurve> =
        profiles.associate { it.typeId to it.toCurve(bodyWeightKg) }

    fun curveFor(typeId: String): DoseCurve? = curves[typeId]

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
     * Current level plus the peak reached (or expected) after the most recent dose, searched at
     * 15-minute resolution up to three peak times after that dose.
     */
    fun summary(events: List<DoseEvent>, nowMs: Long): LevelSummary {
        val past = events.filter { it.atEpochMs <= nowMs && curves.containsKey(it.typeId) }
        val latest = past.maxByOrNull { it.atEpochMs } ?: return LevelSummary(0.0, null, null)
        val curve = curves.getValue(latest.typeId)
        val windowEnd = latest.atEpochMs + (curve.peakTimeHours * 3 * MS_PER_HOUR).toLong()
        val points = sample(past, latest.atEpochMs, windowEnd, 15 * 60_000L)
        val peak = points.maxByOrNull { it.mg }
        return LevelSummary(levelAt(past, nowMs), peak?.mg, peak?.atEpochMs)
    }

    /**
     * Mean amount in the body per 1 mg of dose, once a fixed [intervalHours] schedule has settled.
     *
     * This is the reference the UI expresses levels against. The amount itself is in milligrams,
     * the same unit as the dose, and a clinician reading the app worked through the consequence:
     * "my level is 11 mg and my dose is 10 mg, so I already have more than a dose in me, I will
     * skip this week." An amount in the body and a dose are not addable quantities, and 11 mg on
     * board at steady state on 10 mg weekly is the intended state, not an overdose. Expressed
     * against this reference the figure cannot collide with the dose, because it is not in
     * milligrams at all.
     *
     * Computed rather than derived in closed form so that it works for both curve shapes: enough
     * past doses to reach steady state are superposed and averaged across one interval.
     */
    fun steadyStateMeanPerMg(typeId: String, intervalHours: Double): Double? {
        if (intervalHours <= 0.0) return null
        val curve = curves[typeId] ?: return null
        val doses = ceil(curve.cutoffHours / intervalHours).toInt().coerceIn(1, 500)
        val samples = 96
        var total = 0.0
        for (i in 0 until samples) {
            val t = intervalHours * i / samples
            var sum = 0.0
            for (n in 0..doses) sum += curve.amountPerMg(t + n * intervalHours)
            total += sum
        }
        val mean = total / samples
        return mean.takeIf { it > 0.0 }
    }

    /**
     * The lowest and highest share of [steadyStateMeanPerMg] a settled schedule actually reaches,
     * as fractions of that mean. On a weekly drug this is roughly 0.8 to 1.2, and the level is
     * above the mean for about half of every interval.
     *
     * This exists so the app can say whether a reading is ordinary. Stating a level as a
     * percentage puts an implicit threshold at 100%, and a number above it reads as "too high" to
     * anyone who is not a pharmacologist -- which, by construction, is what the headline shows
     * half of every week, on exactly the days a user is deciding about the next dose. A reviewer
     * reading these screens as a patient said plainly that 107% would make her stretch her shot
     * out a few days. The band is what turns the number back into something that can be read as
     * normal rather than as a warning.
     */
    fun steadyStateBandPerMg(typeId: String, intervalHours: Double): ClosedFloatingPointRange<Double>? {
        if (intervalHours <= 0.0) return null
        val curve = curves[typeId] ?: return null
        val doses = ceil(curve.cutoffHours / intervalHours).toInt().coerceIn(1, 500)
        val samples = 96
        var total = 0.0
        var lo = Double.MAX_VALUE
        var hi = 0.0
        for (i in 0 until samples) {
            val t = intervalHours * i / samples
            var sum = 0.0
            for (n in 0..doses) sum += curve.amountPerMg(t + n * intervalHours)
            total += sum
            if (sum < lo) lo = sum
            if (sum > hi) hi = sum
        }
        val mean = total / samples
        if (mean <= 0.0 || hi <= 0.0 || lo > hi) return null
        return (lo / mean)..(hi / mean)
    }

    companion object {
        const val MS_PER_HOUR = 3_600_000.0
    }
}
