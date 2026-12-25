package app.jections.domain

import app.jections.data.db.ShotEntity
import app.jections.data.db.VialEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

/**
 * The central claim under test is that remaining volume is a function of the shot history and
 * nothing else, so editing or deleting a shot corrects it with no bookkeeping anywhere.
 */
class VialsTest {

    private val now = 1_764_000_000_000L // 2025-11-24T16:00Z, a fixed point
    private val day = 86_400_000L
    private val utc = ZoneOffset.UTC

    private fun vial(
        id: Long = 1,
        concentration: Double = 5.0,
        totalMl: Double = 2.0,
        openedAt: Long? = now - 7 * day,
        discardAfterDays: Int? = null,
        archived: Boolean = false,
        medicationId: Long? = 10,
    ) = VialEntity(
        id = id, label = "Vial $id", medicationId = medicationId, medicationName = "Zepbound",
        concentrationMgPerMl = concentration, totalVolumeMl = totalMl, openedAtEpochMs = openedAt,
        discardAfterDays = discardAfterDays, archived = archived,
        createdAtEpochMs = openedAt ?: now, updatedAtEpochMs = openedAt ?: now,
    )

    private fun shot(
        id: Long, mg: Double, vialId: Long? = 1, taken: Boolean = true,
        concentration: Double? = 5.0, at: Long = now - day,
    ) = ShotEntity(
        id = id, occurredAtEpochMs = at, zoneId = "UTC", wasTaken = taken, medicationId = 10,
        medicationName = "Zepbound", typeId = "tirzepatide", dosageStrengthMg = mg,
        dosageColorHex = "#8E52C9", injectionSiteId = null, siteName = null, painLevel = null,
        vialId = vialId, concentrationMgPerMl = concentration, createdAtEpochMs = at,
        updatedAtEpochMs = at,
    )

    @Test
    fun `an untouched vial is full`() {
        val s = Vials.status(vial(), emptyList(), now, utc)
        assertEquals(0.0, s.usedMl, 1e-12)
        assertEquals(2.0, s.remainingMl, 1e-12)
        assertEquals(200.0, s.remainingUnits, 1e-9)
        assertEquals(0, s.shotCount)
        assertFalse(s.isEmpty)
        assertEquals(0f, s.usedFraction, 1e-6f)
    }

    @Test
    fun `each taken shot removes its own volume`() {
        // 2.5 mg from a 5 mg/ml vial is 0.5 ml a time, so a 2 ml vial holds four.
        val shots = listOf(shot(1, 2.5), shot(2, 2.5))
        val s = Vials.status(vial(), shots, now, utc)
        assertEquals(1.0, s.usedMl, 1e-12)
        assertEquals(1.0, s.remainingMl, 1e-12)
        assertEquals(100.0, s.remainingUnits, 1e-9)
        assertEquals(2, s.shotCount)
        assertEquals(0.5f, s.usedFraction, 1e-6f)
    }

    @Test
    fun `deleting a shot restores the volume with no bookkeeping`() {
        val all = listOf(shot(1, 2.5), shot(2, 2.5), shot(3, 2.5))
        assertEquals(0.5, Vials.status(vial(), all, now, utc).remainingMl, 1e-12)
        // The "delete" is simply the shot no longer being in the list.
        val afterDelete = all.filterNot { it.id == 3L }
        assertEquals(1.0, Vials.status(vial(), afterDelete, now, utc).remainingMl, 1e-12)
    }

    @Test
    fun `editing a shot's dose changes the volume it accounts for`() {
        val before = listOf(shot(1, 2.5))
        assertEquals(1.5, Vials.status(vial(), before, now, utc).remainingMl, 1e-12)
        val after = listOf(shot(1, 5.0))
        assertEquals(1.0, Vials.status(vial(), after, now, utc).remainingMl, 1e-12)
    }

    @Test
    fun `shots belonging to other vials and to no vial are ignored`() {
        val shots = listOf(
            shot(1, 2.5, vialId = 1),
            shot(2, 2.5, vialId = 2),
            shot(3, 2.5, vialId = null, concentration = null),
        )
        val s = Vials.status(vial(id = 1), shots, now, utc)
        assertEquals(0.5, s.usedMl, 1e-12)
        assertEquals(1, s.shotCount)
    }

    @Test
    fun `planned shots do not consume anything`() {
        val shots = listOf(shot(1, 2.5, taken = true), shot(2, 2.5, taken = false))
        val s = Vials.status(vial(), shots, now, utc)
        assertEquals(0.5, s.usedMl, 1e-12)
        assertEquals(1, s.shotCount)
    }

    @Test
    fun `a shot keeps the strength it was drawn at when the vial is corrected later`() {
        // Logged at 5 mg/ml, then the vial's concentration is corrected to 10.
        val shots = listOf(shot(1, 2.5, concentration = 5.0))
        val corrected = vial(concentration = 10.0)
        // The draw stays 0.5 ml, the volume that actually left the vial.
        assertEquals(0.5, Vials.status(corrected, shots, now, utc).usedMl, 1e-12)
        // Reading the vial's new figure instead would have restated it as 0.25 ml.
    }

    @Test
    fun `a shot with no snapshot falls back to the vial's concentration`() {
        val shots = listOf(shot(1, 2.5, concentration = null))
        assertEquals(0.5, Vials.status(vial(), shots, now, utc).usedMl, 1e-12)
    }

    @Test
    fun `over-assigning is reported rather than clamped`() {
        // Five 0.5 ml draws out of a 2 ml vial: the record cannot be right.
        val shots = (1L..5L).map { shot(it, 2.5) }
        val s = Vials.status(vial(), shots, now, utc)
        assertEquals(-0.5, s.remainingMl, 1e-12)
        assertTrue(s.isOverdrawn)
        assertTrue(s.isEmpty)
        // The bar still cannot run off its track.
        assertEquals(1f, s.usedFraction, 1e-6f)
    }

    @Test
    fun `a vial is empty just under the threshold and not at it`() {
        assertFalse(Vials.status(vial(totalMl = 0.006), emptyList(), now, utc).isEmpty)
        assertTrue(Vials.status(vial(totalMl = 0.004), emptyList(), now, utc).isEmpty)
    }

    @Test
    fun `whole doses left counts what can actually be drawn`() {
        val s = Vials.status(vial(), emptyList(), now, utc)
        assertEquals(4, Vials.wholeDosesLeft(s, 2.5))
        assertEquals(2, Vials.wholeDosesLeft(s, 5.0))
        assertEquals(1, Vials.wholeDosesLeft(s, 10.0))
        assertEquals(0, Vials.wholeDosesLeft(s, 15.0))
        assertNull("an unusable dose has no answer", Vials.wholeDosesLeft(s, 0.0))
        assertNull(Vials.wholeDosesLeft(s, null))
    }

    @Test
    fun `whole doses left is never negative and is zero once empty`() {
        val overdrawn = Vials.status(vial(), (1L..5L).map { shot(it, 2.5) }, now, utc)
        assertEquals(0, Vials.wholeDosesLeft(overdrawn, 2.5))
    }

    @Test
    fun `a vial holding exactly three doses reports three`() {
        // 1.5 ml at 5 mg/ml is exactly three 2.5 mg doses; floating point must not report two.
        val s = Vials.status(vial(totalMl = 1.5), emptyList(), now, utc)
        assertEquals(3, Vials.wholeDosesLeft(s, 2.5))
    }

    @Test
    fun `no discard date when either the open date or the interval is missing`() {
        assertNull(Vials.status(vial(discardAfterDays = null), emptyList(), now, utc).discardAtEpochMs)
        assertNull(Vials.status(vial(openedAt = null, discardAfterDays = 28), emptyList(), now, utc).discardAtEpochMs)
        assertNull(Vials.status(vial(discardAfterDays = null), emptyList(), now, utc).daysUntilDiscard)
    }

    @Test
    fun `the discard date counts from when the vial was opened`() {
        // Opened seven days ago with a 28 day beyond-use date: 21 days left.
        val s = Vials.status(vial(discardAfterDays = 28), emptyList(), now, utc)
        assertEquals(now - 7 * day + 28 * day, s.discardAtEpochMs!!)
        assertEquals(21L, s.daysUntilDiscard)
        assertFalse(s.isPastDiscardDate)
    }

    @Test
    fun `the final day reads as zero days left, not one`() {
        val s = Vials.status(vial(openedAt = now - 28 * day, discardAfterDays = 28), emptyList(), now, utc)
        assertEquals(0L, s.daysUntilDiscard)
        assertFalse("due today is not yet past", s.isPastDiscardDate)
    }

    @Test
    fun `a vial past its discard date is flagged`() {
        val s = Vials.status(vial(openedAt = now - 30 * day, discardAfterDays = 28), emptyList(), now, utc)
        assertEquals(-2L, s.daysUntilDiscard)
        assertTrue(s.isPastDiscardDate)
    }

    @Test
    fun `the suggested vial is the most recently opened usable one`() {
        val older = vial(id = 1, openedAt = now - 20 * day)
        val newer = vial(id = 2, openedAt = now - 2 * day)
        val statuses = Vials.statuses(listOf(older, newer), emptyList(), now, utc)
        assertEquals(2L, Vials.suggested(statuses, medicationId = 10, nowMs = now)!!.vial.id)
    }

    @Test
    fun `archived, empty and expired vials are never suggested`() {
        val archived = vial(id = 1, archived = true, openedAt = now)
        val expired = vial(id = 2, openedAt = now - 40 * day, discardAfterDays = 28)
        val usable = vial(id = 3, openedAt = now - 5 * day)
        val emptied = vial(id = 4, openedAt = now)
        val shots = listOf(shot(1, 10.0, vialId = 4), shot(2, 10.0, vialId = 4))
        val statuses = Vials.statuses(listOf(archived, expired, usable, emptied), shots, now, utc)

        assertEquals(3L, Vials.suggested(statuses, medicationId = 10, nowMs = now)!!.vial.id)
        // And nothing at all when none qualifies.
        val noneUsable = Vials.statuses(listOf(archived, expired, emptied), shots, now, utc)
        assertNull(Vials.suggested(noneUsable, medicationId = 10, nowMs = now))
    }

    @Test
    fun `a vial for another medication is not suggested`() {
        val other = vial(id = 1, medicationId = 99, openedAt = now)
        val statuses = Vials.statuses(listOf(other), emptyList(), now, utc)
        assertNull(Vials.suggested(statuses, medicationId = 10, nowMs = now))
        // With no medication named, any usable vial will do.
        assertEquals(1L, Vials.suggested(statuses, medicationId = null, nowMs = now)!!.vial.id)
    }

    @Test
    fun `volume drawn is null when the strength cannot give an answer`() {
        val zero = vial(concentration = 0.0)
        assertNull(Vials.volumeDrawnMl(shot(1, 2.5, concentration = null), zero))
        // A shot whose own snapshot is unusable falls through to null rather than to the vial.
        assertNull(Vials.volumeDrawnMl(shot(1, 2.5, concentration = 0.0), vial()))
    }

    @Test
    fun `an unusable draw contributes nothing rather than breaking the total`() {
        val shots = listOf(shot(1, 2.5), shot(2, 2.5, concentration = 0.0))
        // The good shot still counts; the bad one adds zero instead of NaN.
        assertEquals(0.5, Vials.status(vial(), shots, now, utc).usedMl, 1e-12)
    }

    /**
     * Regression: picking "28 days" on a vial opened this morning showed "Discard in 27 days" the
     * instant it was saved, because the count divided elapsed milliseconds. A day is a calendar
     * day to the person reading it, not a 24-hour block from the moment they tapped.
     */
    @Test
    fun `a vial opened today with a 28 day date is due in 28 days, not 27`() {
        // Opened at local midnight, read at 11am the same day: 27 days and 13 hours of elapsed
        // time, but 28 calendar days.
        val midnight = 1_763_942_400_000L // 2025-11-24T00:00Z
        val elevenAm = midnight + 11 * 3_600_000L
        val s = Vials.status(
            vial(openedAt = midnight, discardAfterDays = 28), emptyList(), elevenAm, utc,
        )
        assertEquals(28L, s.daysUntilDiscard)
        assertFalse(s.isPastDiscardDate)
    }

    @Test
    fun `the count does not change through the course of a day`() {
        val midnight = 1_763_942_400_000L
        val v = vial(openedAt = midnight, discardAfterDays = 28)
        listOf(0L, 6, 12, 18, 23).forEach { hour ->
            assertEquals(
                "at ${hour}:00 the same day",
                28L,
                Vials.status(v, emptyList(), midnight + hour * 3_600_000L, utc).daysUntilDiscard,
            )
        }
    }
}
