package app.jections.domain

import app.jections.data.db.ShotEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * The same-day check exists for one accident: a second dose given because nobody could tell
 * whether the first had been. These pin the cases that accident actually takes.
 */
class SameDayDoseTest {

    private val chicago: ZoneId = ZoneId.of("America/Chicago")

    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0, zone: ZoneId = chicago): Long =
        LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()

    private fun shot(
        id: Long, atMs: Long, taken: Boolean = true, medicationId: Long? = 10, mg: Double = 10.0,
    ) = ShotEntity(
        id = id, occurredAtEpochMs = atMs, zoneId = chicago.id, wasTaken = taken,
        medicationId = medicationId, medicationName = "Zepbound", typeId = "tirzepatide",
        dosageStrengthMg = mg, dosageColorHex = "#A855F7", injectionSiteId = null,
        siteName = null, painLevel = null, createdAtEpochMs = atMs, updatedAtEpochMs = atMs,
    )

    @Test
    fun `a dose earlier the same day is found`() {
        val morning = shot(1, at(2026, 12, 25, 7, 15))
        val found = ShotSchedule.sameDayDose(
            listOf(morning), at(2026, 12, 25, 12, 51), chicago, medicationId = 10,
        )
        assertEquals(morning, found)
    }

    @Test
    fun `yesterday is not today`() {
        val yesterday = shot(1, at(2026, 12, 24, 23, 30))
        assertNull(
            ShotSchedule.sameDayDose(
                listOf(yesterday), at(2026, 12, 25, 0, 30), chicago, medicationId = 10,
            ),
        )
    }

    @Test
    fun `the day is the local day, not a rolling 24 hours`() {
        // 23:30 and 00:30 are an hour apart and on different days. The question a person asks is
        // "did I already do this today", which is a calendar question.
        val lateLast = shot(1, at(2026, 12, 24, 23, 30))
        assertNull(
            ShotSchedule.sameDayDose(
                listOf(lateLast), at(2026, 12, 25, 0, 30), chicago, medicationId = 10,
            ),
        )
        // ... while 00:30 and 23:30 on the same date are 23 hours apart and do match.
        val earlyToday = shot(2, at(2026, 12, 25, 0, 30))
        assertEquals(
            earlyToday,
            ShotSchedule.sameDayDose(
                listOf(earlyToday), at(2026, 12, 25, 23, 30), chicago, medicationId = 10,
            ),
        )
    }

    @Test
    fun `a planned shot is not a dose that was given`() {
        val planned = shot(1, at(2026, 12, 25, 8, 0), taken = false)
        assertNull(
            ShotSchedule.sameDayDose(
                listOf(planned), at(2026, 12, 25, 12, 0), chicago, medicationId = 10,
            ),
        )
    }

    @Test
    fun `a different medication on the same day is not a repeat`() {
        // Two people's prescriptions, or two drugs, can legitimately share a day.
        val other = shot(1, at(2026, 12, 25, 7, 0), medicationId = 99)
        assertNull(
            ShotSchedule.sameDayDose(
                listOf(other), at(2026, 12, 25, 12, 0), chicago, medicationId = 10,
            ),
        )
    }

    @Test
    fun `with no medication chosen any medication counts`() {
        val other = shot(1, at(2026, 12, 25, 7, 0), medicationId = 99)
        assertEquals(
            other,
            ShotSchedule.sameDayDose(
                listOf(other), at(2026, 12, 25, 12, 0), chicago, medicationId = null,
            ),
        )
    }

    @Test
    fun `the shot being edited does not match itself`() {
        val existing = shot(5, at(2026, 12, 25, 7, 15))
        assertNull(
            ShotSchedule.sameDayDose(
                listOf(existing), at(2026, 12, 25, 9, 0), chicago,
                medicationId = 10, excludingShotId = 5,
            ),
        )
    }

    @Test
    fun `the most recent dose of the day is the one reported`() {
        val first = shot(1, at(2026, 12, 25, 7, 15))
        val second = shot(2, at(2026, 12, 25, 11, 0))
        assertEquals(
            second,
            ShotSchedule.sameDayDose(
                listOf(first, second), at(2026, 12, 25, 18, 0), chicago, medicationId = 10,
            ),
        )
    }

    @Test
    fun `the day is read in the given zone`() {
        // Chicago is seven hours behind Oslo in December. These two instants straddle midnight in
        // Chicago and sit together inside Dec 26 in Oslo, so the same pair of shots is "two days"
        // in one zone and "one day" in the other. Which answer a person wants is the zone they are
        // living in, so the caller supplies it rather than the record carrying it.
        val oslo = ZoneId.of("Europe/Oslo")
        val evening = shot(1, at(2026, 12, 25, 20, 0))      // Dec 26 03:00 in Oslo
        val afterMidnight = at(2026, 12, 26, 0, 30)          // Dec 26 07:30 in Oslo

        assertNull(
            ShotSchedule.sameDayDose(listOf(evening), afterMidnight, chicago, medicationId = 10),
        )
        assertEquals(
            evening,
            ShotSchedule.sameDayDose(listOf(evening), afterMidnight, oslo, medicationId = 10),
        )
    }

    @Test
    fun `nothing recorded means nothing to warn about`() {
        assertNull(
            ShotSchedule.sameDayDose(emptyList(), at(2026, 12, 25, 12, 0), chicago, 10),
        )
    }
}
