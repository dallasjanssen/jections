package app.jections.domain

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Converting a prescribed dose in milligrams into what you actually read off a syringe barrel.
 *
 * Compounded GLP-1 medication is dispensed as a vial, not a pre-filled pen: the label states a
 * concentration, the prescription states a dose in milligrams, and the syringe is marked in
 * insulin units. Nothing in that chain is the same unit, and the conversion is done by hand at the
 * kitchen table, usually weekly.
 *
 * Everything here is arithmetic on numbers the user supplies. None of it decides a dose, checks a
 * dose against a schedule, or knows anything about what dose is appropriate for anyone.
 */
object Reconstitution {

    /**
     * Units per millilitre on a U-100 syringe.
     *
     * Insulin syringes sold for human use are U-100 worldwide: the "100" is the definition of the
     * unit marking, not a property of any particular syringe, so it is a constant rather than a
     * setting.
     *
     * U-40 syringes exist for veterinary insulin and are sold alongside these vials. The hazard
     * runs one way: a U-40 barrel's unit mark is 0.025 mL against U-100's 0.01, so someone told to
     * draw 25 units who reads a U-40 barrel delivers 0.625 mL where 0.25 was meant -- **2.5 times
     * the dose**. Draws over 40 units are self-limiting because the barrel ends, which puts the
     * danger squarely in the 10-40 unit range an ordinary weekly dose falls in.
     *
     * No selector is offered, because a barrel type is one more field to get wrong and the wrong
     * answer here is an overdose. The assumption is stated on screen with that consequence named,
     * where it can be checked against the barrel in hand.
     */
    const val UNITS_PER_ML = 100.0

    /** A standard insulin syringe holds 1 mL. Larger draws need a different syringe entirely. */
    const val MAX_SYRINGE_ML = 1.0

    /**
     * Below this the draw is a sliver against the barrel's markings and small absolute errors
     * become large relative ones. Two units is the smallest graduation on most 1 mL barrels.
     */
    const val SMALL_DRAW_UNITS = 2.0

    /** Plausible span for a reconstituted GLP-1 vial, used only to prompt a second look. */
    const val MIN_PLAUSIBLE_MG_PER_ML = 0.1
    const val MAX_PLAUSIBLE_MG_PER_ML = 100.0

    /**
     * How far the nearest whole unit may sit from the prescribed dose before it is worth raising.
     *
     * Every barrel is marked in whole units, so a draw that does not divide evenly has to be
     * rounded by somebody. Five per cent is well inside the tolerance a compounded preparation is
     * dispensed under and inside the reading error of the barrel itself, so below it the honest
     * answer is the rounded figure and the size of the difference, not an instruction to go and
     * ask. Raising it every week on a vial whose strength simply does not divide the dose teaches
     * people to swipe past the red box, and the red box is also where "under two units" lives.
     */
    const val WIDE_ROUNDING_FRACTION = 0.05

    /**
     * Concentration of a vial of [powderMg] milligrams reconstituted with [diluentMl] millilitres
     * of bacteriostatic water.
     *
     * This exists because the number on the vial is the *total* it contains, and the number the
     * syringe conversion needs is milligrams per millilitre. Entering the former where the latter
     * belongs is the single most common way this arithmetic goes wrong: a 10 mg vial made up to
     * 2 mL is 5 mg/mL, and treating it as 10 mg/mL halves every subsequent draw.
     *
     * Lyophilised powder adds a small volume of its own when it dissolves, which this ignores: the
     * displacement is well under a tenth of a millilitre for these quantities, and the labelled
     * convention everywhere is to treat the added water as the final volume.
     */
    fun concentrationMgPerMl(powderMg: Double?, diluentMl: Double?): Double? {
        if (powderMg == null || diluentMl == null) return null
        if (!powderMg.isFinite() || !diluentMl.isFinite()) return null
        if (powderMg <= 0.0 || diluentMl <= 0.0) return null
        return powderMg / diluentMl
    }

    /** Millilitres to draw for [doseMg] at [concentrationMgPerMl]. Null if either is unusable. */
    fun volumeMl(doseMg: Double?, concentrationMgPerMl: Double?): Double? {
        if (doseMg == null || concentrationMgPerMl == null) return null
        if (!doseMg.isFinite() || !concentrationMgPerMl.isFinite()) return null
        if (doseMg <= 0.0 || concentrationMgPerMl <= 0.0) return null
        return doseMg / concentrationMgPerMl
    }

    /** Insulin units for a volume, on a U-100 syringe. */
    fun unitsForVolumeMl(volumeMl: Double?): Double? {
        if (volumeMl == null || !volumeMl.isFinite() || volumeMl <= 0.0) return null
        return volumeMl * UNITS_PER_ML
    }

    /** Insulin units for a dose at a concentration, on a U-100 syringe. */
    fun units(doseMg: Double?, concentrationMgPerMl: Double?): Double? =
        unitsForVolumeMl(volumeMl(doseMg, concentrationMgPerMl))

    /** Milligrams contained in a volume, for working back from a draw. */
    fun doseMgForVolumeMl(volumeMl: Double?, concentrationMgPerMl: Double?): Double? {
        if (volumeMl == null || concentrationMgPerMl == null) return null
        if (!volumeMl.isFinite() || !concentrationMgPerMl.isFinite()) return null
        if (volumeMl <= 0.0 || concentrationMgPerMl <= 0.0) return null
        return volumeMl * concentrationMgPerMl
    }

    /**
     * Things worth a second look before drawing. These are not validation errors: every one of
     * them describes an arithmetically valid result that is nonetheless worth questioning, so the
     * figure is still shown alongside them.
     */
    enum class Advisory {
        /** The draw does not fit a 1 mL insulin syringe. */
        EXCEEDS_SYRINGE,

        /** Under about two units; hard to measure against the barrel's graduations. */
        VERY_SMALL_DRAW,

        /** Concentration outside the range these vials come in. Usually a mis-read label. */
        CONCENTRATION_IMPLAUSIBLE,

        /**
         * The draw does not land on a whole unit and the nearest one is more than
         * [WIDE_ROUNDING_FRACTION] away from the prescribed dose. A part-unit draw inside that
         * tolerance is reported as a [Rounding] instead, which is advice rather than a warning.
         */
        ROUNDING_IS_WIDE,
    }

    /**
     * What a part-unit draw turns into once it is rounded to something the barrel can show.
     *
     * The arithmetic is the user's either way -- a barrel has no part-unit mark, so the choice is
     * only ever which whole unit. Showing the consequence of each lets someone decide with the
     * number in front of them instead of guessing, which is what they will do regardless.
     */
    data class Rounding(
        /** Nearest whole unit on the barrel. */
        val units: Int,
        /** What drawing to [units] actually delivers. */
        val deliveredMg: Double,
        /** Signed share of the prescribed dose: positive is over, negative is under. */
        val deviationFraction: Double,
    ) {
        /** True when the nearest whole unit is far enough off to be worth asking about. */
        val isWide: Boolean get() = abs(deviationFraction) > WIDE_ROUNDING_FRACTION
    }

    /**
     * The nearest whole unit to [units] and what it delivers, or null when the draw already lands
     * on one or rounds away to nothing.
     */
    fun rounding(units: Double, doseMg: Double, concentrationMgPerMl: Double): Rounding? {
        if (!units.isFinite() || units > 1_000_000.0 || doseMg <= 0.0 || concentrationMgPerMl <= 0.0) return null
        if (abs(units - units.roundToInt()) <= WHOLE_UNIT_TOLERANCE) return null
        val whole = units.roundToInt()
        // Under half a unit there is no whole mark to round to; VERY_SMALL_DRAW covers that case
        // and suggesting a draw of zero would be worse than saying nothing.
        if (whole < 1) return null
        val delivered = whole / UNITS_PER_ML * concentrationMgPerMl
        return Rounding(whole, delivered, (delivered - doseMg) / doseMg)
    }

    /**
     * Slack allowed when asking whether a unit figure is whole. Compared against the rounded value
     * rather than by remainder, so that floating point does not report 0.3 mL (30 units) as
     * fractional.
     */
    private const val WHOLE_UNIT_TOLERANCE = 1e-6

    /**
     * A finished conversion: the figures to show, and anything about them worth flagging.
     *
     * [units] and [volumeMl] are the exact quotients, unrounded. Rounding happens at display, and
     * deliberately not here: a rounded number stored or passed on becomes a different dose than the
     * one that was prescribed, and the difference compounds every time it is re-used.
     */
    data class Draw(
        val doseMg: Double,
        val concentrationMgPerMl: Double,
        val volumeMl: Double,
        val units: Double,
        val advisories: List<Advisory>,
        /** Present only when the draw does not land on a whole unit. */
        val rounding: Rounding? = null,
    )

    /**
     * Converts a dose to a draw, with advisories. Returns null when the inputs cannot produce a
     * figure at all, which the caller should treat as "nothing to show yet" rather than an error --
     * a half-typed field is the normal case, not a mistake.
     */
    fun draw(doseMg: Double?, concentrationMgPerMl: Double?): Draw? {
        val ml = volumeMl(doseMg, concentrationMgPerMl) ?: return null
        // volumeMl returning non-null establishes that both arguments were usable, but it does so
        // inside another function, so the nullability has to be re-stated for the compiler.
        val mg = doseMg ?: return null
        val conc = concentrationMgPerMl ?: return null
        val u = ml * UNITS_PER_ML
        val round = rounding(u, mg, conc)
        val advisories = buildList {
            if (conc < MIN_PLAUSIBLE_MG_PER_ML || conc > MAX_PLAUSIBLE_MG_PER_ML) {
                add(Advisory.CONCENTRATION_IMPLAUSIBLE)
            }
            if (ml > MAX_SYRINGE_ML) add(Advisory.EXCEEDS_SYRINGE)
            if (u < SMALL_DRAW_UNITS) add(Advisory.VERY_SMALL_DRAW)
            if (round != null && round.isWide) add(Advisory.ROUNDING_IS_WIDE)
        }
        return Draw(mg, conc, ml, u, advisories, round)
    }
}
