package app.jections.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ResultsTest {

    private val zone = ZoneId.of("UTC")
    private fun d(day: Int) = LocalDate.of(2026, 1, 1).plusDays(day.toLong())

    private val weights = listOf(
        WeightPoint(d(0), 100.0),
        WeightPoint(d(7), 99.0),
        WeightPoint(d(14), 98.0),
        WeightPoint(d(28), 96.0),
    )

    @Test
    fun `weight metrics use the first weigh-in when no start is configured`() {
        val m = Results.weightMetrics(weights, null, goalKg = 90.0, heightInches = 70.0)!!
        assertEquals(100.0, m.startKg, 0.0)
        assertEquals(96.0, m.currentKg, 0.0)
        assertEquals(-4.0, m.changeKg, 1e-9)
        assertEquals(-4.0, m.percentChange, 1e-9)
        assertEquals(-1.0, m.avgChangePerWeekKg!!, 1e-9) // 4 kg over 28 days
        assertEquals(6.0, m.remainingKg!!, 1e-9)
        assertEquals(0.4, m.goalProgress!!, 1e-9) // 4 of 10 kg
        assertNotNull(m.bmi)
    }

    @Test
    fun `a configured start weight overrides the first weigh-in`() {
        val m = Results.weightMetrics(weights, WeightPoint(d(-7), 104.0), goalKg = null, heightInches = null)!!
        assertEquals(104.0, m.startKg, 0.0)
        assertEquals(-8.0, m.changeKg, 1e-9)
        assertNull(m.goalProgress)
        assertNull(m.remainingKg)
    }

    @Test
    fun `fewer than seven days gives no weekly average`() {
        val m = Results.weightMetrics(listOf(WeightPoint(d(0), 100.0), WeightPoint(d(3), 99.0)), null, null, null)!!
        assertNull(m.avgChangePerWeekKg)
    }

    @Test
    fun `no weigh-ins means no metrics`() {
        assertNull(Results.weightMetrics(emptyList(), null, 90.0, 70.0))
    }

    @Test
    fun `goal progress is clamped and never negative`() {
        val gaining = listOf(WeightPoint(d(0), 100.0), WeightPoint(d(14), 103.0))
        assertEquals(0.0, Results.weightMetrics(gaining, null, 90.0, null)!!.goalProgress!!, 0.0)
        val overshoot = listOf(WeightPoint(d(0), 100.0), WeightPoint(d(14), 85.0))
        assertEquals(1.0, Results.weightMetrics(overshoot, null, 90.0, null)!!.goalProgress!!, 0.0)
    }

    @Test
    fun `weight interpolation is linear and bounded by recorded days`() {
        val pts = weights.map { Results.noonMs(it.date, zone) to it.kg }
        assertEquals(99.5, Results.weightAt(pts, Results.noonMs(d(3), zone) + 12 * 3_600_000)!!, 0.05)
        assertEquals(100.0, Results.weightAt(pts, Results.noonMs(d(0), zone))!!, 0.0)
        assertNull(Results.weightAt(pts, Results.noonMs(d(-1), zone)))
        assertNull(Results.weightAt(pts, Results.noonMs(d(40), zone)))
        assertNull(Results.weightAt(emptyList(), 0))
    }

    @Test
    fun `dose groups measure shots, active days and change inside their periods`() {
        val shots = listOf(
            TakenShot(Results.noonMs(d(0), zone), 2.5, "Zepbound", "#111111", 1, "Stomach"),
            TakenShot(Results.noonMs(d(7), zone), 2.5, "Zepbound", "#111111", 2, "Thigh"),
            TakenShot(Results.noonMs(d(14), zone), 5.0, "Zepbound", "#222222", 1, "Stomach"),
        )
        val now = Results.noonMs(d(28), zone)
        val stats = Results.groupStats(shots, weights, emptyList(), now, zone, Results::doseKey, labelOf = { it.medicationName })
        assertEquals(2, stats.size)
        val low = stats.first { it.key.endsWith("2.500") }
        val high = stats.first { it.key.endsWith("5.000") }
        assertEquals(2, low.shots)
        assertEquals(1, high.shots)
        assertEquals(14.0, low.daysActive, 1e-6)
        assertEquals(14.0, high.daysActive, 1e-6)
        assertEquals(-2.0, low.totalChangeKg!!, 1e-6)  // 100 → 98 over its two weeks
        assertEquals(-2.0, high.totalChangeKg!!, 1e-6) // 98 → 96 over its two weeks
        assertEquals(-1.0, low.avgChangePerWeekKg!!, 1e-6)
    }

    @Test
    fun `site groups collect side effect counts and average severity`() {
        val shots = listOf(
            TakenShot(Results.noonMs(d(0), zone), 5.0, "Zepbound", null, 1, "Stomach"),
            TakenShot(Results.noonMs(d(7), zone), 5.0, "Zepbound", null, 2, "Thigh"),
        )
        val effects = listOf(
            DaySideEffects(d(1), listOf("Nausea" to 6)),
            DaySideEffects(d(3), listOf("Nausea" to 4, "Fatigue" to 8)),
            DaySideEffects(d(9), listOf("Nausea" to 2)),
        )
        val now = Results.noonMs(d(14), zone)
        val stats = Results.groupStats(shots, weights, effects, now, zone, { it.siteId.toString() }, { it.siteName!! })
        val stomach = stats.first { it.label == "Stomach" }
        val thigh = stats.first { it.label == "Thigh" }
        assertEquals(mapOf("Nausea" to 2, "Fatigue" to 1), stomach.sideEffectCounts)
        assertEquals(6.0, stomach.avgSideEffectSeverity!!, 1e-9) // (6+4+8)/3
        assertEquals(mapOf("Nausea" to 1), thigh.sideEffectCounts)
        assertEquals(2.0, thigh.avgSideEffectSeverity!!, 1e-9)
    }

    @Test
    fun `groups report null change when there are no weigh-ins`() {
        val shots = listOf(TakenShot(Results.noonMs(d(0), zone), 5.0, "Zepbound", null, null, null))
        val stats = Results.groupStats(shots, emptyList(), emptyList(), Results.noonMs(d(7), zone), zone, Results::doseKey,
            labelOf = { it.medicationName })
        assertEquals(1, stats.size)
        assertNull(stats[0].totalChangeKg)
        assertNull(stats[0].percentChange)
        assertNull(stats[0].avgSideEffectSeverity)
    }

    @Test
    fun `a site group averages the pain recorded at the needle`() {
        // What replaced side-effect severity on the by-site card. Systemic side effects grouped
        // by injection site asserted a mechanism that does not exist; pain at the needle really
        // is a property of where the needle went.
        val shots = listOf(
            TakenShot(Results.noonMs(d(0), zone), 10.0, "Zepbound", "#AAAAAA", 1L, "Left arm", painLevel = 2),
            TakenShot(Results.noonMs(d(7), zone), 10.0, "Zepbound", "#AAAAAA", 1L, "Left arm", painLevel = 4),
            TakenShot(Results.noonMs(d(14), zone), 10.0, "Zepbound", "#AAAAAA", 2L, "Right arm", painLevel = 7),
        )
        val stats = Results.groupStats(shots, emptyList(), emptyList(), Results.noonMs(d(21), zone), zone,
            keyOf = { it.siteId.toString() }, labelOf = { it.siteName.orEmpty() })

        assertEquals(3.0, stats.first { it.label == "Left arm" }.avgPain!!, 1e-9)
        assertEquals(7.0, stats.first { it.label == "Right arm" }.avgPain!!, 1e-9)
    }

    @Test
    fun `a site with no pain recorded reports none rather than zero`() {
        // Zero out of ten is a real reading -- a painless shot -- and must not be what the app
        // shows when nothing was recorded at all.
        val shots = listOf(
            TakenShot(Results.noonMs(d(0), zone), 10.0, "Zepbound", "#AAAAAA", 1L, "Left arm", painLevel = null),
            TakenShot(Results.noonMs(d(7), zone), 10.0, "Zepbound", "#AAAAAA", 2L, "Right arm", painLevel = 0),
        )
        val stats = Results.groupStats(shots, emptyList(), emptyList(), Results.noonMs(d(14), zone), zone,
            keyOf = { it.siteId.toString() }, labelOf = { it.siteName.orEmpty() })

        assertNull(stats.first { it.label == "Left arm" }.avgPain)
        assertEquals(0.0, stats.first { it.label == "Right arm" }.avgPain!!, 1e-9)
    }

    @Test
    fun `a group takes its swatch from the selector, not always from the dose`() {
        // Sites grouped by site took the colour of whichever dose happened to be the first shot
        // in the group, so the Results screen drew the dose palette twice and one of the two
        // meant nothing.
        val shots = listOf(
            TakenShot(Results.noonMs(d(0), zone), 2.5, "Zepbound", "#AAAAAA", 1L, "Left arm", siteColorHex = "#111111"),
            TakenShot(Results.noonMs(d(7), zone), 5.0, "Zepbound", "#BBBBBB", 2L, "Right arm", siteColorHex = "#222222"),
        )
        val now = Results.noonMs(d(14), zone)

        val byDose = Results.groupStats(shots, emptyList(), emptyList(), now, zone, Results::doseKey,
            labelOf = { it.medicationName })
        assertEquals(listOf("#AAAAAA", "#BBBBBB"), byDose.map { it.colorHex })

        val bySite = Results.groupStats(shots, emptyList(), emptyList(), now, zone,
            keyOf = { it.siteId.toString() }, labelOf = { it.siteName.orEmpty() },
            colorOf = { it.siteColorHex })
        assertEquals(listOf("#111111", "#222222"), bySite.map { it.colorHex })
    }

    @Test
    fun `no shots gives no groups`() {
        assertTrue(Results.groupStats(emptyList(), weights, emptyList(), 0, zone, Results::doseKey, labelOf = { "" }).isEmpty())
    }

    @Test
    fun `side effect averages are ordered by severity`() {
        val days = listOf(
            DaySideEffects(d(0), listOf("Nausea" to 3, "Fatigue" to 9)),
            DaySideEffects(d(1), listOf("Nausea" to 5)),
        )
        val avgs = Results.sideEffectAverages(days)
        assertEquals(listOf("Fatigue" to 9.0, "Nausea" to 4.0), avgs.map { it.name to it.mean })
        // The denominator travels with the mean. Fatigue outranks nausea on one logged day
        // against two, which is exactly the inversion the count exists to make visible.
        assertEquals(listOf(1, 2), avgs.map { it.days })
        assertTrue(Results.sideEffectAverages(emptyList()).isEmpty())
    }

    @Test
    fun `maintenance counts days inside a range around the goal`() {
        val w = listOf(
            WeightPoint(d(0), 90.5), WeightPoint(d(1), 91.6), WeightPoint(d(2), 89.8), WeightPoint(d(3), 90.0),
        )
        val stats = Results.maintenance(w, d(0), goalKg = 90.0, MaintenanceMode.PLUS_MINUS, deltaKg = 1.0, today = d(3))!!
        assertEquals(89.0, stats.lowKg, 1e-9)
        assertEquals(91.0, stats.highKg, 1e-9)
        assertEquals(4, stats.weighInDays)
        assertEquals(3, stats.daysInRange)
        assertEquals(75.0, stats.percentInRange, 1e-9)
        assertEquals(2, stats.daysAtOrBelowGoal)
        assertEquals(3, stats.durationDays)
    }

    @Test
    fun `at-or-below mode has no lower bound and ignores the range size`() {
        val w = listOf(WeightPoint(d(0), 80.0), WeightPoint(d(1), 90.0), WeightPoint(d(2), 90.5))
        val stats = Results.maintenance(w, d(0), 90.0, MaintenanceMode.AT_OR_BELOW, 1.0, d(2))!!
        assertTrue(stats.lowKg.isInfinite())
        assertEquals(90.0, stats.highKg, 1e-9)
        assertEquals(2, stats.daysInRange)
        assertEquals(2, stats.daysAtOrBelowGoal)
    }

    @Test
    fun `maintenance needs weigh-ins after its start date`() {
        assertNull(Results.maintenance(weights, d(60), 90.0, MaintenanceMode.PLUS_MINUS, 1.0, d(70)))
    }

    @Test
    fun `maintenance handles floating-point boundary tolerance and clamps negative duration to zero`() {
        val w = listOf(
            WeightPoint(d(10), 89.0 - 5e-10),
            WeightPoint(d(11), 91.0 + 5e-10),
        )
        val plusMinus = Results.maintenance(w, startDate = d(10), goalKg = 90.0, MaintenanceMode.PLUS_MINUS, deltaKg = 1.0, today = d(5))!!
        assertEquals(0, plusMinus.durationDays)
        assertEquals(2, plusMinus.daysInRange)
        assertEquals(100.0, plusMinus.percentInRange, 1e-9)

        val atOrBelow = Results.maintenance(
            listOf(WeightPoint(d(10), 90.0 + 5e-10)),
            startDate = d(10), goalKg = 90.0, MaintenanceMode.AT_OR_BELOW, deltaKg = 1.0, today = d(5),
        )!!
        assertEquals(0, atOrBelow.durationDays)
        assertEquals(1, atOrBelow.daysInRange)
        assertEquals(1, atOrBelow.daysAtOrBelowGoal)
    }
}
