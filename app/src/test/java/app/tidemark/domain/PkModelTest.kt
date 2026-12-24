package app.tidemark.domain

import app.tidemark.data.Catalog
import app.tidemark.data.toProfile
import app.tidemark.domain.pk.BatemanCurve
import app.tidemark.domain.pk.DoseEvent
import app.tidemark.domain.pk.LevelEngine
import app.tidemark.domain.pk.PkProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

private const val HOUR = 3_600_000L
private const val DAY = 24 * HOUR

/**
 * Golden values are derived from the closed-form Bateman equation, so each expectation can be
 * checked by hand from the published tmax, half-life and bioavailability.
 */
class PkModelTest {

    private val tirzepatide = Catalog.types.first { it.id == Catalog.TIRZEPATIDE }.toProfile()
    private val semaglutide = Catalog.types.first { it.id == Catalog.SEMAGLUTIDE }.toProfile()
    private val engine = LevelEngine(Catalog.types.map { it.toProfile() })

    @Test
    fun `ke follows the published half-life`() {
        val curve = BatemanCurve(tirzepatide)
        // 5-day half-life: ke = ln2 / 120 h = 0.005776 per hour.
        assertEquals(0.0057762, curve.ke, 1e-6)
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
        val curve = BatemanCurve(tirzepatide)
        val ka = curve.ka
        val ke = curve.ke
        val expectedPeak = tirzepatide.bioavailability * ka / (ka - ke) *
            (exp(-ke * tirzepatide.tmaxHours) - exp(-ka * tirzepatide.tmaxHours))
        assertEquals(expectedPeak, curve.peakPerMg, 1e-9)

        // The peak is the maximum: sampling either side gives smaller values.
        assertTrue(curve.amountPerMg(tirzepatide.tmaxHours - 1) < curve.peakPerMg)
        assertTrue(curve.amountPerMg(tirzepatide.tmaxHours + 1) < curve.peakPerMg)
    }

    @Test
    fun `peak of a 10 mg tirzepatide dose is about 7 mg`() {
        // 10 mg × 0.80 bioavailability = 8 mg absorbed in total; about 13 % of it has already been
        // eliminated by the 24-hour peak, leaving 6.96 mg (closed form, ka = 0.1380/h).
        val peak = 10.0 * BatemanCurve(tirzepatide).peakPerMg
        assertEquals(6.964, peak, 0.005)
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
        val weekly = (0 until 60).map { DoseEvent(it * 7L * DAY, 10.0, Catalog.TIRZEPATIDE) }
        val curve = BatemanCurve(tirzepatide)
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

        // Accumulation: the steady-state trough is about 1.6× the first week's trough.
        assertEquals(1.61, troughAtLast / singleAtTau, 0.02)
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
        // Semaglutide: 7-day half-life vs 5-day, so more remains after two weeks per mg injected.
        assertTrue(sema > tirz)
        assertEquals(0.89, semaglutide.bioavailability, 0.0)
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
