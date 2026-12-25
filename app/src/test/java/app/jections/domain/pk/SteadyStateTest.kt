package app.jections.domain.pk

import app.jections.data.Catalog
import app.jections.data.toProfile
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reference the app states levels against. These lock the two properties the display relies
 * on: that the mean is really the mean of the settled cycle, and that the share reads near 100%
 * in the middle of an ordinary week rather than drifting somewhere meaningless.
 */
class SteadyStateTest {

    private fun engine() = LevelEngine(Catalog.types.map { it.toProfile() }, 91.1)

    @Test
    fun `the steady state mean is the average of the settled cycle`() {
        val engine = engine()
        val curve = engine.curveFor(Catalog.TIRZEPATIDE) as TwoCompartmentCurve
        val interval = 168.0
        val perMg = engine.steadyStateMeanPerMg(Catalog.TIRZEPATIDE, interval)!!

        // Averaged independently, at a different resolution, from the same superposition.
        val samples = 500
        val mean = (0 until samples).sumOf { i ->
            val t = interval * i / samples
            (0..60).sumOf { n -> curve.amountPerMg(t + n * interval) }
        } / samples
        assertEquals(mean, perMg, mean * 0.01)
    }

    @Test
    fun `a level mid-cycle reads near the usual level, and the trough reads below it`() {
        val engine = engine()
        val curve = engine.curveFor(Catalog.TIRZEPATIDE)!!
        val perMg = engine.steadyStateMeanPerMg(Catalog.TIRZEPATIDE, 168.0)!!
        val steadyStateMg = 10.0 * perMg

        fun amountAt(h: Double) = (0 until 60).sumOf { n -> 10.0 * curve.amountPerMg(h + n * 168.0) }

        val peakShare = amountAt(63.0) / steadyStateMg * 100
        val troughShare = amountAt(167.9) / steadyStateMg * 100
        // The point of the unit: a routine week sits around 100, not at a number that invites
        // comparison with the dose in milligrams.
        assertTrue("peak share was $peakShare", peakShare in 100.0..135.0)
        assertTrue("trough share was $troughShare", troughShare in 65.0..100.0)
    }

    @Test
    fun `the mean scales with the dosing interval, not with the dose`() {
        val engine = engine()
        val weekly = engine.steadyStateMeanPerMg(Catalog.TIRZEPATIDE, 168.0)!!
        val fortnightly = engine.steadyStateMeanPerMg(Catalog.TIRZEPATIDE, 336.0)!!
        // Half as often is half the average exposure, whatever the dose happens to be.
        assertEquals(weekly / 2, fortnightly, weekly * 0.02)
    }

    @Test
    fun `a Bateman type has a reference too, so every medication can use the same unit`() {
        val engine = engine()
        val perMg = engine.steadyStateMeanPerMg(Catalog.RETATRUTIDE, 168.0)
        assertTrue("retatrutide had no steady-state reference", perMg != null && perMg > 0.0)
    }

    @Test
    fun `each medication has its own reference, so two are never mixed`() {
        val engine = engine()
        val tirz = engine.steadyStateMeanPerMg(Catalog.TIRZEPATIDE, 168.0)!!
        val sema = engine.steadyStateMeanPerMg(Catalog.SEMAGLUTIDE, 168.0)!!
        // Different molecules settle at different exposures per mg. The levels screen lets the
        // user switch between them, and dividing one drug's level by another's reference would
        // produce a percentage of nothing.
        assertTrue("the two references were indistinguishable", abs(tirz - sema) > tirz * 0.05)
    }

    @Test
    fun `a nonsensical interval has no reference rather than a wrong one`() {
        val engine = engine()
        assertNull(engine.steadyStateMeanPerMg(Catalog.TIRZEPATIDE, 0.0))
        assertNull(engine.steadyStateMeanPerMg(Catalog.TIRZEPATIDE, -168.0))
        assertNull(engine.steadyStateMeanPerMg("not-a-medication", 168.0))
    }

    @Test
    fun `the published terminal half-life is what the model actually produces`() {
        val curve = engine().curveFor(Catalog.TIRZEPATIDE) as TwoCompartmentCurve
        // Schneck/Urva population PK; the app quotes this figure to the user, so it is checked.
        assertEquals(6.6, curve.terminalHalfLifeHours / 24, 0.1)
        // A reviewer measured roughly 7.4 days off the drawn curve between days 3 and 7 and
        // concluded elimination was wrong. It is not: absorption is still feeding in at day 3,
        // which flattens the decline. The apparent slope is slower than terminal, by design.
        fun amountAt(h: Double) = (0 until 60).sumOf { n -> 10.0 * curve.amountPerMg(h + n * 168.0) }
        val apparent = kotlin.math.ln(2.0) / (kotlin.math.ln(amountAt(72.0) / amountAt(168.0)) / 4.0)
        assertTrue("apparent half-life was $apparent days", apparent > curve.terminalHalfLifeHours / 24)
        assertTrue("apparent half-life was $apparent days", abs(apparent - 7.4) < 0.5)
    }
}
