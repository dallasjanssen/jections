package app.jections.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ShotScheduleTest {

    private val zone = ZoneId.of("America/Chicago")
    private fun at(text: String): Long = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `next shot is the last taken plus the interval`() {
        val next = ShotSchedule.next(
            lastTakenAtMs = at("2026-03-01T08:00"), earliestPlanned = null,
            daysBetweenShots = 7, nowMs = at("2026-03-03T10:00"), zone = zone,
        )!!
        assertEquals(at("2026-03-08T08:00"), next.dueAtEpochMs)
        assertEquals(DueState.UPCOMING, next.state)
        assertEquals(5, next.daysUntil)
        assertNull(next.plannedShotId)
    }

    @Test
    fun `a planned shot takes priority over the interval`() {
        val next = ShotSchedule.next(
            lastTakenAtMs = at("2026-03-01T08:00"), earliestPlanned = 42L to at("2026-03-05T20:00"),
            daysBetweenShots = 7, nowMs = at("2026-03-03T10:00"), zone = zone,
        )!!
        assertEquals(at("2026-03-05T20:00"), next.dueAtEpochMs)
        assertEquals(42L, next.plannedShotId)
    }

    @Test
    fun `due today is shot day all day, even after the due time`() {
        val due = at("2026-03-08T08:00")
        val morning = ShotSchedule.next(at("2026-03-01T08:00"), null, 7, at("2026-03-08T06:00"), zone)!!
        val evening = ShotSchedule.next(at("2026-03-01T08:00"), null, 7, at("2026-03-08T23:30"), zone)!!
        assertEquals(due, morning.dueAtEpochMs)
        assertEquals(DueState.SHOT_DAY, morning.state)
        assertEquals(DueState.SHOT_DAY, evening.state)
        assertEquals(0, evening.daysUntil)
    }

    @Test
    fun `past due counts whole days late`() {
        val next = ShotSchedule.next(at("2026-03-01T08:00"), null, 7, at("2026-03-11T09:00"), zone)!!
        assertEquals(DueState.PAST_DUE, next.state)
        assertEquals(-3, next.daysUntil)
    }

    @Test
    fun `interval is added in local days so it survives a DST change`() {
        // US spring-forward is 8 March 2026; 08:00 local stays 08:00 local a week later.
        val next = ShotSchedule.next(at("2026-03-05T08:00"), null, 7, at("2026-03-06T08:00"), zone)!!
        val dueLocal = java.time.Instant.ofEpochMilli(next.dueAtEpochMs).atZone(zone).toLocalDateTime()
        assertEquals(LocalDateTime.parse("2026-03-12T08:00"), dueLocal)
    }

    @Test
    fun `daily medication uses a one-day interval`() {
        val next = ShotSchedule.next(at("2026-06-01T21:00"), null, 1, at("2026-06-01T22:00"), zone)!!
        assertEquals(at("2026-06-02T21:00"), next.dueAtEpochMs)
        assertEquals(DueState.UPCOMING, next.state)
    }

    @Test
    fun `no shots at all means no schedule`() {
        assertNull(ShotSchedule.next(null, null, 7, at("2026-03-03T10:00"), zone))
    }
}
