package app.jections.domain

import app.jections.data.Catalog
import app.jections.data.toProfile
import app.jections.domain.pk.BatemanCurve
import app.jections.domain.pk.DoseEvent
import app.jections.domain.pk.LevelEngine
import app.jections.domain.pk.PkProfile
import app.jections.domain.pk.PkStructure
import app.jections.domain.pk.TwoCompartmentCurve
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

private const val HOUR = 3_600_000L
private const val DAY = 24 * HOUR

/**
 * Golden values are derived from the closed-form equations, so each expectation can be checked by
 * hand from the published parameters. Tirzepatide and semaglutide use the published two-compartment
 * population PK models; [retatrutide] and [liraglutide] remain one-compartment Bateman types and
 * exercise that path.
 */
class PkModelTest {

    private val tirzepatide = Catalog.types.first { it.id == Catalog.TIRZEPATIDE }.toProfile()
    private val semaglutide = Catalog.types.first { it.id == Catalog.SEMAGLUTIDE }.toProfile()
    private val retatrutide = Catalog.types.first { it.id == Catalog.RETATRUTIDE }.toProfile()
    private val liraglutide = Catalog.types.first { it.id == Catalog.LIRAGLUTIDE }.toProfile()
    private val engine = LevelEngine(Catalog.types.map { it.toProfile() })

    @Test
    fun `ke follows the published half-life`() {
        val curve = BatemanCurve(retatrutide)
        // Retatrutide, 6-day half-life: ke = ln2 / 144 h = 0.0048135 per hour.
        assertEquals(0.0048135, curve.ke, 1e-6)
    }

    @Test
    fun `glemway follows the label and its two components agree with the curve`() {
        val glemway = Catalog.types.first { it.id == Catalog.GLEMWAY }.toProfile()
        assertEquals(PkStructure.BATEMAN, glemway.structure)
        // Label 12.3: half-life about 1 week, peak 1 to 3 days after the dose.
        assertEquals(168.0, glemway.halfLifeHours, 1e-12)
        assertTrue(glemway.tmaxHours in 24.0..72.0)
        // Bioavailability sits between the two components' stated 82% and 89%.
        assertTrue(glemway.bioavailability in 0.82..0.89)
        // CL/V from the label gives a half-life within 25% of "about 1 week" for both components,
        // which is why a single curve can stand for the pair.
        for ((cl, v) in listOf(0.039 to 11.3, 0.038 to 11.5)) {
            val t12 = kotlin.math.ln(2.0) * v / cl
            assertEquals(168.0, t12, 168.0 * 0.25)
        }
    }

    @Test
    fun `ka is fitted so the curve peaks at the published tmax`() {
        for (profile in Catalog.types.map { it.toProfile() }) {
            val curve = BatemanCurve(profile)
            assertEquals(
                "tmax for ${profile.typeId}",
                profile.tmaxHours, curve.fittedTmaxHours, 0.01,
            )
            assertTrue("ka must exceed ke for ${profile.typeId}", curve.ka > curve.ke)
        }
    }

    @Test
    fun `single dose peaks at tmax and matches the closed form`() {
        val curve = BatemanCurve(retatrutide)
        val ka = curve.ka
        val ke = curve.ke
        val expectedPeak = retatrutide.bioavailability * ka / (ka - ke) *
            (exp(-ke * retatrutide.tmaxHours) - exp(-ka * retatrutide.tmaxHours))
        assertEquals(expectedPeak, curve.peakPerMg, 1e-9)

        // The peak is the maximum: sampling either side gives smaller values.
        assertTrue(curve.amountPerMg(retatrutide.tmaxHours - 1) < curve.peakPerMg)
        assertTrue(curve.amountPerMg(retatrutide.tmaxHours + 1) < curve.peakPerMg)
    }

    @Test
    fun `peak of a 10 mg tirzepatide dose is about 5 point 4 mg`() {
        // Published two-compartment model at the 70 kg reference: the body burden peaks 62 h after
        // the injection at 0.5410 mg per mg injected, so 10 mg peaks at 5.41 mg. Note this is later
        // and lower than the one-compartment fallback would give, because the drug keeps
        // distributing into the peripheral compartment after the concentration has peaked.
        val curve = TwoCompartmentCurve(tirzepatide)
        assertEquals(61.989, curve.peakTimeHours, 0.05)
        assertEquals(5.4095, 10.0 * curve.peakPerMg, 0.005)
    }

    @Test
    fun `level is zero before the first dose and at the moment of injection`() {
        val events = listOf(DoseEvent(1_000 * DAY, 10.0, Catalog.TIRZEPATIDE))
        assertEquals(0.0, engine.levelAt(events, 1_000 * DAY - HOUR), 0.0)
        assertEquals(0.0, engine.levelAt(events, 1_000 * DAY), 0.0)
        assertTrue(engine.levelAt(events, 1_000 * DAY + HOUR) > 0.0)
    }

    @Test
    fun `no doses returns zeros and an empty summary`() {
        assertEquals(0.0, engine.levelAt(emptyList(), 0), 0.0)
        val samples = engine.sample(emptyList(), 0, 7 * DAY, HOUR)
        assertEquals(169, samples.size)
        assertTrue(samples.all { it.mg == 0.0 })
        val summary = engine.summary(emptyList(), 0)
        assertEquals(0.0, summary.currentMg, 0.0)
        assertNull(summary.peakMg)
        assertNull(summary.peakAtEpochMs)
    }

    @Test
    fun `two doses superpose exactly`() {
        val a = DoseEvent(0, 5.0, Catalog.TIRZEPATIDE)
        val b = DoseEvent(7 * DAY, 5.0, Catalog.TIRZEPATIDE)
        val t = 10 * DAY
        val combined = engine.levelAt(listOf(a, b), t)
        val separate = engine.levelAt(listOf(a), t) + engine.levelAt(listOf(b), t)
        assertEquals(separate, combined, 1e-12)
        // And a split dose equals one whole dose given at the same moment.
        val whole = engine.levelAt(listOf(DoseEvent(0, 10.0, Catalog.TIRZEPATIDE)), 3 * DAY)
        val split = engine.levelAt(listOf(DoseEvent(0, 4.0, Catalog.TIRZEPATIDE), DoseEvent(0, 6.0, Catalog.TIRZEPATIDE)), 3 * DAY)
        assertEquals(whole, split, 1e-12)
    }

    @Test
    fun `weekly dosing converges to a steady state predicted by the accumulation ratio`() {
        val weekly = (0 until 60).map { DoseEvent(it * 7L * DAY, 10.0, Catalog.RETATRUTIDE) }
        val curve = BatemanCurve(retatrutide)
        // Trough just before dose n equals a geometric series: A1 · r / (1 − r), r = e^(−ke·τ).
        val tau = 7 * 24.0
        val r = exp(-curve.ke * tau)
        val troughAtLast = engine.levelAt(weekly, 59 * 7L * DAY)
        val singleAtTau = 10.0 * curve.amountPerMg(tau)
        val expectedTrough = singleAtTau / (1 - r)
        assertEquals(expectedTrough, troughAtLast, expectedTrough * 0.02)

        // Steady state is reached: troughs one week apart differ by under 1 %.
        val previous = engine.levelAt(weekly, 58 * 7L * DAY)
        assertTrue(abs(troughAtLast - previous) / troughAtLast < 0.01)

        // Accumulation: with a 6-day half-life and weekly dosing the steady-state trough is about
        // 1.8× the first week's trough.
        assertEquals(1.803, troughAtLast / singleAtTau, 0.02)
    }

    @Test
    fun `summary reports the current level and the peak after the latest dose`() {
        val now = 100 * DAY
        val events = listOf(
            DoseEvent(now - 14 * DAY, 5.0, Catalog.TIRZEPATIDE),
            DoseEvent(now - 7 * DAY, 5.0, Catalog.TIRZEPATIDE),
            DoseEvent(now - 2 * HOUR, 5.0, Catalog.TIRZEPATIDE),
        )
        val summary = engine.summary(events, now)
        assertEquals(engine.levelAt(events, now), summary.currentMg, 1e-12)
        assertNotNull(summary.peakMg)
        // The latest dose peaks about 24 h after injection, which is in the future.
        assertTrue(summary.peakAtEpochMs!! > now)
        assertTrue(summary.peakMg!! >= summary.currentMg)
    }

    @Test
    fun `future doses do not affect the present`() {
        val now = 50 * DAY
        val withFuture = listOf(DoseEvent(now - DAY, 5.0, Catalog.TIRZEPATIDE), DoseEvent(now + 7 * DAY, 5.0, Catalog.TIRZEPATIDE))
        assertEquals(
            engine.levelAt(listOf(withFuture[0]), now),
            engine.levelAt(withFuture, now),
            1e-12,
        )
    }

    @Test
    fun `doses much older than the window are dropped without changing the result`() {
        val now = 10_000 * DAY
        val ancient = DoseEvent(0, 15.0, Catalog.TIRZEPATIDE)
        val recent = DoseEvent(now - 3 * DAY, 10.0, Catalog.TIRZEPATIDE)
        assertEquals(engine.levelAt(listOf(recent), now), engine.levelAt(listOf(ancient, recent), now), 1e-9)
    }

    @Test
    fun `different types use their own curves and semaglutide clears more slowly`() {
        val t = 14 * DAY
        val tirz = engine.levelAt(listOf(DoseEvent(0, 1.0, Catalog.TIRZEPATIDE)), t)
        val sema = engine.levelAt(listOf(DoseEvent(0, 1.0, Catalog.SEMAGLUTIDE)), t)
        // Semaglutide clears more slowly, so more remains after two weeks per mg injected.
        assertTrue(sema > tirz)
        // The population model estimates bioavailability at 84.7%; the label states 89%.
        assertEquals(0.847, semaglutide.bioavailability, 0.0)
    }

    @Test
    fun `custom type produces a usable curve`() {
        val custom = PkProfile("custom-test", bioavailability = 1.0, tmaxHours = 12.0, halfLifeHours = 48.0)
        val custom_engine = LevelEngine(listOf(custom))
        val events = listOf(DoseEvent(0, 8.0, "custom-test"))
        val summary = custom_engine.summary(events, 12 * HOUR)
        assertTrue(summary.currentMg > 0)
        assertEquals(12.0, BatemanCurve(custom).fittedTmaxHours, 0.01)
    }

    @Test
    fun `unknown type contributes nothing instead of crashing`() {
        assertEquals(0.0, engine.levelAt(listOf(DoseEvent(0, 10.0, "not-a-type")), 2 * DAY), 0.0)
    }

    @Test
    fun `sampling two years of weekly doses stays fast`() {
        val events = (0 until 104).map { DoseEvent(it * 7L * DAY, 10.0, Catalog.TIRZEPATIDE) }
        val end = 104 * 7L * DAY
        val warmup = engine.sample(events, 0, end, HOUR)
        assertTrue(warmup.isNotEmpty())
        val startNs = System.nanoTime()
        val points = engine.sample(events, 0, end, HOUR)
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000
        assertEquals(17473, points.size)
        assertTrue("sampling took $elapsedMs ms", elapsedMs < 200)
    }

    @Test
    fun `solveKa clamps when tmax is longer than the elimination phase allows`() {
        val ke = ln(2.0) / 10.0
        val ka = BatemanCurve.solveKa(tmaxHours = 500.0, ke = ke)
        assertTrue(ka > ke)
        assertTrue(ka.isFinite())
    }

    // ---- Published population PK (two-compartment) ----------------------------------------

    @Test
    fun `tirzepatide and semaglutide use the published two-compartment model`() {
        assertEquals(PkStructure.TWO_COMPARTMENT, tirzepatide.structure)
        assertEquals(PkStructure.TWO_COMPARTMENT, semaglutide.structure)
        assertNotNull(tirzepatide.popPk)
        assertNotNull(semaglutide.popPk)
        // Types without a published population analysis stay on the one-compartment model.
        assertEquals(PkStructure.BATEMAN, retatrutide.structure)
        assertEquals(PkStructure.BATEMAN, liraglutide.structure)
        assertNull(retatrutide.popPk)
    }

    @Test
    fun `published parameters are stored exactly as the papers report them`() {
        // Schneck & Urva 2024, Table 3, per 70 kg, F fixed at 0.8.
        val t = tirzepatide.popPk!!
        assertEquals(0.0373, t.absorptionRatePerH, 1e-12)
        assertEquals(0.0329, t.clearanceLPerH, 1e-12)
        assertEquals(0.126, t.interCompartmentalLPerH, 1e-12)
        assertEquals(2.47, t.centralVolumeL, 1e-12)
        assertEquals(3.98, t.peripheralVolumeL, 1e-12)
        assertEquals(70.0, t.referenceWeightKg, 1e-12)
        assertEquals(0.8, t.clearanceWeightExponent, 1e-12)
        assertEquals(0.80, tirzepatide.bioavailability, 1e-12)

        // Overgaard et al. 2019, Table 4, typical subject with type 2 diabetes at 85 kg.
        val s = semaglutide.popPk!!
        assertEquals(0.0253, s.absorptionRatePerH, 1e-12)
        assertEquals(0.0348, s.clearanceLPerH, 1e-12)
        assertEquals(0.304, s.interCompartmentalLPerH, 1e-12)
        assertEquals(3.59, s.centralVolumeL, 1e-12)
        assertEquals(4.10, s.peripheralVolumeL, 1e-12)
        assertEquals(85.0, s.referenceWeightKg, 1e-12)
        assertEquals(1.01, s.clearanceWeightExponent, 1e-12)
        assertEquals(0.923, s.volumeWeightExponent, 1e-12)
        assertEquals(0.847, semaglutide.bioavailability, 1e-12)
    }

    /**
     * The closed form must agree with direct integration of the differential equations it solves.
     * Fourth-order Runge-Kutta at a 0.01 h step is accurate to about 1e-10 relative over this span.
     */
    @Test
    fun `closed form matches numerical integration of the compartment system`() {
        for (profile in listOf(tirzepatide, semaglutide)) {
            val curve = TwoCompartmentCurve(profile)
            val pop = profile.popPk!!
            val k10 = pop.clearanceLPerH / pop.centralVolumeL
            val k12 = pop.interCompartmentalLPerH / pop.centralVolumeL
            val k21 = pop.interCompartmentalLPerH / pop.peripheralVolumeL
            val ka = pop.absorptionRatePerH
            val f = profile.bioavailability

            val dt = 0.01
            var depot = f
            var central = 0.0
            var peripheral = 0.0
            var t = 0.0
            val checkpoints = listOf(6.0, 24.0, 72.0, 168.0, 336.0, 720.0)
            var next = 0
            while (next < checkpoints.size) {
                // RK4 step on (depot, central, peripheral)
                fun deriv(d: Double, c: Double, p: Double) = Triple(
                    -ka * d,
                    ka * d - (k10 + k12) * c + k21 * p,
                    k12 * c - k21 * p,
                )
                val a1 = deriv(depot, central, peripheral)
                val a2 = deriv(depot + dt / 2 * a1.first, central + dt / 2 * a1.second, peripheral + dt / 2 * a1.third)
                val a3 = deriv(depot + dt / 2 * a2.first, central + dt / 2 * a2.second, peripheral + dt / 2 * a2.third)
                val a4 = deriv(depot + dt * a3.first, central + dt * a3.second, peripheral + dt * a3.third)
                depot += dt / 6 * (a1.first + 2 * a2.first + 2 * a3.first + a4.first)
                central += dt / 6 * (a1.second + 2 * a2.second + 2 * a3.second + a4.second)
                peripheral += dt / 6 * (a1.third + 2 * a2.third + 2 * a3.third + a4.third)
                t += dt
                if (t >= checkpoints[next] - dt / 2) {
                    val numeric = central + peripheral
                    val closed = curve.amountPerMg(checkpoints[next])
                    assertEquals(
                        "${profile.typeId} at ${checkpoints[next]} h",
                        numeric, closed, numeric * 1e-6,
                    )
                    next++
                }
            }
        }
    }

    @Test
    fun `concentration peaks earlier than the body burden, and within the published tmax range`() {
        val tirz = TwoCompartmentCurve(tirzepatide)
        // Mounjaro label: tmax 8-72 h. The model puts peak concentration at 29.6 h.
        assertEquals(29.588, tirz.concentrationTmaxHours, 0.05)
        assertTrue(tirz.concentrationTmaxHours in 8.0..72.0)
        assertTrue(tirz.concentrationTmaxHours < tirz.peakTimeHours)

        val sema = TwoCompartmentCurve(semaglutide)
        // Ozempic label: maximum concentration 1-3 days after dosing. The population model puts it
        // at 73.5 h, just past the label's 72 h upper bound -- a known, documented discrepancy
        // between the two sources rather than an arithmetic error here.
        assertEquals(73.512, sema.concentrationTmaxHours, 0.05)
        assertTrue(sema.concentrationTmaxHours in 24.0..80.0)
        assertTrue(sema.concentrationTmaxHours < sema.peakTimeHours)
    }

    @Test
    fun `terminal half-life implied by the model matches the published value`() {
        // Schneck reports a mean half-life of 5.4 days; the model's terminal phase is 6.3 days.
        // These differ because one is an effective steady-state value and the other the terminal
        // slope, so the test only pins the model's own arithmetic and a plausible range.
        val tirz = TwoCompartmentCurve(tirzepatide)
        assertEquals(150.199, tirz.terminalHalfLifeHours, 0.05)
        assertTrue(tirz.terminalHalfLifeHours / 24 in 4.0..8.0)

        // Ozempic label: half-life approximately 1 week.
        val sema = TwoCompartmentCurve(semaglutide)
        assertEquals(158.295, sema.terminalHalfLifeHours, 0.05)
        assertTrue(sema.terminalHalfLifeHours / 24 in 5.0..9.0)
    }

    @Test
    fun `a null weight reproduces the published reference individual`() {
        val reference = TwoCompartmentCurve(tirzepatide, weightKg = null)
        val explicit = TwoCompartmentCurve(tirzepatide, weightKg = 70.0)
        assertEquals(70.0, reference.scaledToWeightKg, 1e-12)
        assertEquals(explicit.amountPerMg(100.0), reference.amountPerMg(100.0), 1e-12)
        // A non-positive weight is ignored rather than producing a degenerate curve.
        assertEquals(70.0, TwoCompartmentCurve(tirzepatide, weightKg = 0.0).scaledToWeightKg, 1e-12)
        assertEquals(70.0, TwoCompartmentCurve(tirzepatide, weightKg = -5.0).scaledToWeightKg, 1e-12)
    }

    @Test
    fun `clearance and volume scale allometrically with body weight`() {
        val heavy = TwoCompartmentCurve(tirzepatide, weightKg = 110.0)
        val ratio = 110.0 / 70.0
        // CL exponent 0.8, V exponent 1.0, as published.
        assertEquals(0.0329 * ratio.pow(0.8), heavy.clearanceLPerH, 1e-9)
        assertEquals(2.47 * ratio, heavy.centralVolumeL, 1e-9)
        assertEquals(3.98 * ratio, heavy.peripheralVolumeL, 1e-9)

        // Volume grows faster than clearance, so the elimination rate constant falls and a heavier
        // person retains a slightly larger *amount* for longer -- while their concentration is lower.
        val light = TwoCompartmentCurve(tirzepatide, weightKg = 70.0)
        assertTrue(heavy.amountPerMg(168.0) > light.amountPerMg(168.0))
        assertTrue(heavy.centralConcentrationPerMg(168.0) < light.centralConcentrationPerMg(168.0))
        assertEquals(1.0567, heavy.amountPerMg(168.0) / light.amountPerMg(168.0), 0.001)
    }

    @Test
    fun `the engine scales population models to the recorded weight`() {
        val at70 = LevelEngine(Catalog.types.map { it.toProfile() }, bodyWeightKg = 70.0)
        val at110 = LevelEngine(Catalog.types.map { it.toProfile() }, bodyWeightKg = 110.0)
        val dose = listOf(DoseEvent(0, 10.0, Catalog.TIRZEPATIDE))
        assertTrue(at110.levelAt(dose, 7 * DAY) > at70.levelAt(dose, 7 * DAY))

        // Bateman types have no weight term, so they are identical either way.
        val bateman = listOf(DoseEvent(0, 10.0, Catalog.RETATRUTIDE))
        assertEquals(at70.levelAt(bateman, 7 * DAY), at110.levelAt(bateman, 7 * DAY), 1e-12)
    }

    @Test
    fun `two-compartment doses superpose and split doses equal one combined dose`() {
        val whole = engine.levelAt(listOf(DoseEvent(0, 10.0, Catalog.SEMAGLUTIDE)), 3 * DAY)
        val split = engine.levelAt(
            listOf(DoseEvent(0, 4.0, Catalog.SEMAGLUTIDE), DoseEvent(0, 6.0, Catalog.SEMAGLUTIDE)),
            3 * DAY,
        )
        assertEquals(whole, split, 1e-12)
    }

    @Test
    fun `two-compartment curve is zero before and at the injection and positive after`() {
        val curve = TwoCompartmentCurve(tirzepatide)
        assertEquals(0.0, curve.amountPerMg(-1.0), 0.0)
        assertEquals(0.0, curve.amountPerMg(0.0), 0.0)
        assertTrue(curve.amountPerMg(0.5) > 0.0)
        assertEquals(0.0, curve.amountPerMg(curve.cutoffHours + 1), 0.0)
        // Monotone rise to the peak, monotone fall after it, and never negative.
        var previous = 0.0
        var h = 1.0
        while (h < curve.peakTimeHours) {
            val v = curve.amountPerMg(h)
            assertTrue("rising at $h h", v >= previous)
            previous = v
            h += 1.0
        }
        previous = curve.peakPerMg
        h = curve.peakTimeHours + 1
        while (h < curve.cutoffHours) {
            val v = curve.amountPerMg(h)
            assertTrue("falling at $h h", v <= previous && v >= 0.0)
            previous = v
            h += 6.0
        }
    }

    @Test
    fun `a two-compartment type missing its parameters is rejected`() {
        val e = runCatching {
            PkProfile("broken", 0.8, 24.0, 120.0, PkStructure.TWO_COMPARTMENT, popPk = null)
        }.exceptionOrNull()
        assertNotNull(e)
        assertTrue(e is IllegalArgumentException)
    }

    @Test
    fun `sample respects the window and step`() {
        val events = listOf(DoseEvent(0, 10.0, Catalog.TIRZEPATIDE))
        val points = engine.sample(events, 0, DAY, 6 * HOUR)
        assertEquals(listOf(0L, 6 * HOUR, 12 * HOUR, 18 * HOUR, DAY), points.map { it.atEpochMs })
        assertTrue(engine.sample(events, DAY, 0, HOUR).isEmpty())
        // Sampled values match pointwise evaluation.
        points.forEach { assertEquals(engine.levelAt(events, it.atEpochMs), it.mg, 1e-12) }
    }
}
