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
        excludingShotId: Long? = null,
    ): Status {
        val drawn = shots.filter { it.wasTaken && it.vialId == vial.id && it.id != excludingShotId }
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

    /**
     * Ratio between a dose and the one before it beyond which the change is worth showing.
     *
     * Every published GLP-1 titration climbs in steps no larger than a doubling -- tirzepatide
     * goes 2.5, 5, 7.5, 10, 12.5, 15, so the widest legitimate step is 2.5 to 5. Sitting the
     * threshold above that means an ordinary titration never trips it, while the two mistakes that
     * actually happen do: a misplaced decimal point (0.25 for 2.5) and a titration read off the
     * wrong row (2.5 for 12.5). Both are ten-fold and five-fold respectively.
     */
    const val DOSE_CHANGE_RATIO = 2.5

    /** A dose next to the last one drawn from the same vial. */
    data class DoseChange(
        val lastDoseMg: Double,
        val newDoseMg: Double,
    ) {
        /** How many times the previous dose the new one is. Above 1 is an increase. */
        val ratio: Double get() = newDoseMg / lastDoseMg

        /** True when the step is wider than any ordinary titration. */
        val isUnusual: Boolean
            get() = ratio >= DOSE_CHANGE_RATIO || ratio <= 1.0 / DOSE_CHANGE_RATIO
    }

    /**
     * How [newDoseMg] compares with [lastDoseMg], or null when either is unusable.
     *
     * This is the one cross-check the app can make without holding any opinion about what dose
     * anyone should be on: it compares the user's own record with itself. It does not know a
     * maximum for any drug and deliberately does not -- a ceiling would be wrong for anyone
     * tapering, splitting doses, or prescribed off-label, and the screen's promise is that it does
     * not decide doses.
     *
     * The comparison is against the last dose of the same medication rather than the last from the
     * same vial, which is strictly broader: it still catches a jump mid-vial, and it also catches
     * one on the first draw from a fresh vial, where a per-vial check would have nothing to say.
     */
    fun doseChange(lastDoseMg: Double?, newDoseMg: Double?): DoseChange? {
        if (lastDoseMg == null || newDoseMg == null) return null
        if (!lastDoseMg.isFinite() || !newDoseMg.isFinite()) return null
        if (lastDoseMg <= 0.0 || newDoseMg <= 0.0) return null
        return DoseChange(lastDoseMg, newDoseMg)
    }

    /**
     * A saved vial whose strength differs from [typedMgPerMl], or null when none does.
     *
     * The calculator and the vial record hold the same number and, until this, compared it never.
     * That gap is what lets one physical vial produce two different answers: enter a 10 mg vial
     * made up to 2 mL as "10 mg/mL" instead of 5 and every draw is half what it should be, with
     * nothing in the arithmetic able to tell. The app cannot know which figure is right, so it
     * asks rather than correcting.
     */
    fun concentrationMismatch(
        typedMgPerMl: Double?,
        vials: List<VialEntity>,
    ): VialEntity? {
        if (typedMgPerMl == null || !typedMgPerMl.isFinite() || typedMgPerMl <= 0.0) return null
        val usable = vials.filter { !it.archived && it.concentrationMgPerMl > 0.0 }
        if (usable.isEmpty()) return null
        // An exact match anywhere means the typed figure is one the user already keeps, so there
        // is nothing to query even if their other vials differ. Someone holding two strengths who
        // picks up the wrong one types a strength they genuinely keep, and no check on a typed
        // number can see that -- see [strengthsOnHand], which states the choice instead.
        if (usable.any { closeEnough(it.concentrationMgPerMl, typedMgPerMl) }) return null
        return usable.maxByOrNull { it.openedAtEpochMs ?: it.createdAtEpochMs }
    }

    /**
     * The distinct concentrations the user has unarchived vials at, when there is more than one.
     *
     * [concentrationMismatch] catches a strength unlike anything on hand. It cannot catch the
     * likelier accident in the same household: two strengths in the fridge and the wrong one in
     * your hand. The typed figure is then a strength they really do keep, so every check on that
     * number passes, and the calculator returns a correct answer to the wrong question.
     *
     * Nothing here can tell which vial someone is holding. What the app can do is stop presenting
     * one strength as though it were the only one, so the figure is read as the answer for a
     * particular vial rather than the answer.
     *
     * Empty when they keep a single strength, which is the ordinary case and needs no remark.
     */
    fun strengthsOnHand(vials: List<VialEntity>): List<Double> {
        val distinct = vials.asSequence()
            .filter { !it.archived && it.concentrationMgPerMl > 0.0 }
            .map { it.concentrationMgPerMl }
            .distinct()
            .sorted()
            .toList()
        return if (distinct.size > 1) distinct else emptyList()
    }

    /** Within a tenth of a per cent, which is far tighter than anyone types. */
    private fun closeEnough(a: Double, b: Double) = kotlin.math.abs(a - b) / b < 0.001
}
