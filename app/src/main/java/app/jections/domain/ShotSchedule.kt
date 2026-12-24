package app.jections.domain

import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

enum class DueState {
    /** Next shot is on a later calendar day. */
    UPCOMING,
    /** Next shot is due today (local calendar day). */
    SHOT_DAY,
    /** The due day has passed without a recorded shot. */
    PAST_DUE,
}

data class NextShot(
    val dueAtEpochMs: Long,
    /** Set when the next shot is an explicitly planned shot rather than computed from the interval. */
    val plannedShotId: Long?,
    val state: DueState,
    /** Whole local calendar days from today to the due day (negative when past due). */
    val daysUntil: Long,
)

object ShotSchedule {
    /**
     * The next shot is the earliest planned shot if one exists; otherwise the last taken shot plus
     * [daysBetweenShots]. Due states use local calendar days, so a shot due at 08:00 is "shot day"
     * all day and only becomes "past due" the next morning — a deliberate, less alarming choice.
     */
    fun next(
        lastTakenAtMs: Long?,
        earliestPlanned: Pair<Long, Long>?,
        daysBetweenShots: Int,
        nowMs: Long,
        zone: ZoneId,
    ): NextShot? {
        val (due, plannedId) = when {
            earliestPlanned != null -> earliestPlanned.second to earliestPlanned.first
            lastTakenAtMs != null -> Instant.ofEpochMilli(lastTakenAtMs).atZone(zone)
                .plusDays(daysBetweenShots.toLong()).toInstant().toEpochMilli() to null
            else -> return null
        }
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val dueDay = Instant.ofEpochMilli(due).atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(today, dueDay)
        val state = when {
            days > 0 -> DueState.UPCOMING
            days == 0L -> DueState.SHOT_DAY
            else -> DueState.PAST_DUE
        }
        return NextShot(due, plannedId, state, days)
    }
}
