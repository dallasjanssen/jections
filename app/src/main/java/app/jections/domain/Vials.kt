package app.jections.domain

import app.jections.data.db.ShotEntity
import app.jections.data.db.VialEntity
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * What is left in a vial, and when it should be thrown away.
 *
 * Nothing here is stored. Remaining volume is recomputed from the shots assigned to the vial every
 * time it is asked for, which is the whole point: a stored counter would have to be decremented on
 * save, credited back on delete, and adjusted on every edit of a dose, and the first of those three
 * that was missed would leave the figure quietly wrong for good. Derived, it simply cannot drift.
 */
object Vials {

    /** Milliseconds in a day, for counting down to a beyond-use date. */
    private const val DAY_MS = 86_400_000L

    /** A vial with under this much left cannot usefully be drawn from again. */
    const val EMPTY_ML = 0.005

    /**
     * How much liquid a shot took out of its vial.
     *
     * Uses the concentration snapshotted on the shot, falling back to the vial's current figure
     * only when the shot predates the snapshot. Reading the vial first would restate history: if a
     * concentration was entered wrongly and later corrected, every past draw from that vial would
     * silently change size.
     */
    fun volumeDrawnMl(shot: ShotEntity, vial: VialEntity): Double? {
        val concentration = shot.concentrationMgPerMl ?: vial.concentrationMgPerMl
        return Reconstitution.volumeMl(shot.dosageStrengthMg, concentration)
    }

    /**
     * A vial's state at [nowMs].
     *
     * [remainingMl] may be negative when more has been assigned to the vial than it held, which is
     * reported rather than clamped: a vial that cannot account for its own shots is a mistake in
     * the record, and hiding it behind a floor of zero would make it unfindable.
     */
    data class Status(
        val vial: VialEntity,
        val usedMl: Double,
        val remainingMl: Double,
        val shotCount: Int,
        /** Null when the vial has no beyond-use date set, or was never marked as opened. */
        val discardAtEpochMs: Long?,
        /**
         * Calendar days from today until the discard date, in the user's own zone; negative once
         * past it, zero on the day itself.
         *
         * Counted between dates rather than by dividing elapsed milliseconds. A vial opened this
         * morning and set to 28 days is due in 28 days, but only 27 days and some hours of elapsed
         * time separate the two instants, so division reported 27 the moment the user picked 28.
         */
        val daysUntilDiscard: Long?,
    ) {
        val remainingUnits: Double get() = remainingMl * Reconstitution.UNITS_PER_ML
        val isEmpty: Boolean get() = remainingMl < EMPTY_ML
        val isOverdrawn: Boolean get() = remainingMl < -EMPTY_ML
        val isPastDiscardDate: Boolean get() = daysUntilDiscard != null && daysUntilDiscard < 0
        /** Fraction used, clamped to 0..1 purely so a progress bar cannot run off its track. */
        val usedFraction: Float
            get() = if (vial.totalVolumeMl <= 0) 0f
            else (usedMl / vial.totalVolumeMl).coerceIn(0.0, 1.0).toFloat()
    }

    /**
     * Computes [Status] for [vial] from [shots], which may be the whole history: only shots
     * assigned to this vial and actually taken are counted.
     *
     * Planned shots are deliberately excluded. A plan is a forecast, and counting it as drawn would
     * show a vial as empty while liquid is still in it.
     */
    fun status(
        vial: VialEntity,
        shots: List<ShotEntity>,
        nowMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Status {
        val drawn = shots.filter { it.wasTaken && it.vialId == vial.id }
        val used = drawn.sumOf { volumeDrawnMl(it, vial) ?: 0.0 }
        val discardAt = vial.openedAtEpochMs?.let { opened ->
            vial.discardAfterDays?.let { days -> opened + days * DAY_MS }
        }
        return Status(
            vial = vial,
            usedMl = used,
            remainingMl = vial.totalVolumeMl - used,
            shotCount = drawn.size,
            discardAtEpochMs = discardAt,
            daysUntilDiscard = discardAt?.let {
                ChronoUnit.DAYS.between(
                    Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate(),
                    Instant.ofEpochMilli(it).atZone(zone).toLocalDate(),
                )
            },
        )
    }

    /** [Status] for every vial, in the order given. */
    fun statuses(
        vials: List<VialEntity>,
        shots: List<ShotEntity>,
        nowMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<Status> = vials.map { status(it, shots, nowMs, zone) }

    /**
     * Whole doses of [doseMg] still drawable from the vial. Zero when the dose is unusable or
     * nothing is left; never negative.
     */
    fun wholeDosesLeft(status: Status, doseMg: Double?): Int? {
        val perDose = Reconstitution.volumeMl(doseMg, status.vial.concentrationMgPerMl) ?: return null
        if (status.remainingMl <= 0) return 0
        // A hair of tolerance, so a vial holding exactly three doses is not reported as two
        // because the division landed a billionth of a millilitre short.
        return ((status.remainingMl + EMPTY_ML) / perDose).toInt().coerceAtLeast(0)
    }

    /**
     * The vial to offer for the next shot: not archived, not empty, not past its discard date,
     * and matching [medicationId] when one is given. The most recently opened wins, since that is
     * the one in the fridge door.
     */
    @Suppress("UNUSED_PARAMETER")
    fun suggested(statuses: List<Status>, medicationId: Long?, nowMs: Long): Status? =
        statuses.asSequence()
            .filter { !it.vial.archived && !it.isEmpty && !it.isPastDiscardDate }
            .filter { medicationId == null || it.vial.medicationId == medicationId }
            .maxByOrNull { it.vial.openedAtEpochMs ?: it.vial.createdAtEpochMs }
}
