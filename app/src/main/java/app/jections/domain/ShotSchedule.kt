package app.jections.domain

import app.jections.data.db.ShotEntity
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

    /**
     * A dose already recorded on the same local day as one being entered.
     *
     * The accident this exists for is giving a second dose because nobody could tell whether the
     * first had been given -- the commonest way a weekly injection goes wrong in a household where
     * more than one person helps. The app holds the answer and, until this, spent that screen
     * talking about the schedule instead.
     *
     * Deliberately not a validation error. Two doses on one day can be legitimate: a split dose, a
     * correction being re-entered, a missed week being caught up. The app states what it already
     * knows and leaves the judgement where it belongs.
     *
     * [excludingShotId] keeps a shot being edited from matching itself.
     */
    fun sameDayDose(
        shots: List<ShotEntity>,
        occurredAtMs: Long,
        zone: ZoneId,
        medicationId: Long?,
        excludingShotId: Long? = null,
    ): ShotEntity? {
        val day = Instant.ofEpochMilli(occurredAtMs).atZone(zone).toLocalDate()
        return shots.asSequence()
            .filter { it.wasTaken && it.id != excludingShotId }
            .filter { medicationId == null || it.medicationId == medicationId }
            .filter { Instant.ofEpochMilli(it.occurredAtEpochMs).atZone(zone).toLocalDate() == day }
            .maxByOrNull { it.occurredAtEpochMs }
    }
}
