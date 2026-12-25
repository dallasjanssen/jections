package app.jections.core

import app.jections.data.Catalog
import app.jections.data.ReminderSettings
import app.jections.data.UserSettings
import app.jections.data.db.DayRecordEntity
import app.jections.data.db.DaySideEffectEntity
import app.jections.data.db.DosageEntity
import app.jections.data.db.InjectionSiteEntity
import app.jections.data.db.MedicationEntity
import app.jections.data.db.MedicationTypeEntity
import app.jections.data.db.ShotEntity
import app.jections.data.db.VialEntity
import app.jections.domain.Vials
import app.jections.data.db.SideEffectDefinitionEntity
import app.jections.data.toProfile
import app.jections.domain.DaySideEffects
import app.jections.domain.NextShot
import app.jections.domain.RotationSite
import app.jections.domain.ShotSchedule
import app.jections.domain.SiteRotation
import app.jections.domain.TakenShot
import app.jections.domain.WeightPoint
import app.jections.domain.pk.DoseEvent
import app.jections.domain.pk.LevelEngine
import java.time.LocalDate
import java.time.ZoneId

/**
 * Everything the screens read, as one immutable snapshot. Built from Room and DataStore flows in
 * [app.jections.AppContainer.data]; derived values are computed lazily and cached per snapshot.
 */
data class TrackerData(
    val shots: List<ShotEntity>,
    val types: List<MedicationTypeEntity>,
    val medications: List<MedicationEntity>,
    val dosages: List<DosageEntity>,
    val sites: List<InjectionSiteEntity>,
    val sideEffectDefs: List<SideEffectDefinitionEntity>,
    val records: List<DayRecordEntity>,
    val daySideEffects: List<DaySideEffectEntity>,
    val settings: UserSettings,
    val reminder: ReminderSettings,
    val vials: List<VialEntity> = emptyList(),
) {
    /**
     * Population PK models are scaled to the user's most recently recorded weight, so the estimate
     * reflects them rather than the published reference individual. With no weight recorded the
     * reference weight is used.
     */
    val engine: LevelEngine by lazy { LevelEngine(types.map { it.toProfile() }, latestWeightKg) }

    /**
     * The level the current regimen settles at: the mean amount in the body, in mg, once the
     * latest dose taken at the configured interval has reached steady state. Null until there is
     * a dose to work from.
     *
     * Levels are shown as a share of this rather than as a bare milligram figure, so that the
     * number on the screen cannot be read as a dose. See [LevelEngine.steadyStateMeanPerMg].
     */
    val steadyStateMg: Double? by lazy { steadyStateMgFor(defaultTypeId) }

    /**
     * The same reference for one particular medication. The levels screen lets the user switch
     * between medications, and a share computed against a different molecule's steady state is a
     * number with no meaning at all -- so the reference is taken from the latest dose *of this
     * type*, not simply the latest dose.
     */
    fun steadyStateMgFor(typeId: String?): Double? {
        if (typeId == null) return null
        val latest = taken.lastOrNull { it.typeId == typeId } ?: return null
        val perMg = engine.steadyStateMeanPerMg(typeId, settings.daysBetweenShots * 24.0) ?: return null
        return (latest.dosageStrengthMg * perMg).takeIf { it > 0.0 }
    }

    /**
     * Whether [mg] sits inside the swing a settled schedule of this medication actually makes, so
     * the screen can say the reading is ordinary instead of leaving a number above 100% to speak
     * for itself. Null when there is no model to ask, in which case no claim is made either way.
     */
    fun levelIsOrdinary(typeId: String?, mg: Double): Boolean? {
        val reference = steadyStateMgFor(typeId) ?: return null
        val band = engine.steadyStateBandPerMg(typeId!!, settings.daysBetweenShots * 24.0) ?: return null
        // A little slack at each end: the band is the model's own steady state, and a real
        // schedule drifts by hours either way without that meaning anything.
        return mg >= reference * band.start * 0.9 && mg <= reference * band.endInclusive * 1.1
    }

    /** Most recent recorded weight in kg, or null if none has been entered. */
    val latestWeightKg: Double? by lazy { weights.lastOrNull()?.kg }
    val taken: List<ShotEntity> by lazy { shots.filter { it.wasTaken }.sortedBy { it.occurredAtEpochMs } }
    val planned: List<ShotEntity> by lazy { shots.filter { !it.wasTaken }.sortedBy { it.occurredAtEpochMs } }
    val typesById by lazy { types.associateBy { it.id } }
    val medicationsById by lazy { medications.associateBy { it.id } }
    val sitesById by lazy { sites.associateBy { it.id } }
    val recordsByDate by lazy { records.associateBy { it.date } }
    val effectsByDate by lazy { daySideEffects.groupBy { it.date } }
    val vialsById by lazy { vials.associateBy { it.id } }

    /**
     * Each vial with how much is left in it, derived from the shot history rather than stored.
     *
     * Computed once per snapshot rather than per screen, since the vials list, the shot form and
     * the summary all want the same figures and recomputing them independently would let three
     * places disagree about how full a vial is.
     *
     * Note that this is evaluated against the clock at the moment the snapshot is read, so the
     * days-until-discard counts are as fresh as the data around them.
     */
    val vialStatuses: List<Vials.Status> by lazy {
        Vials.statuses(vials, shots, System.currentTimeMillis())
    }

    /** Vials still worth offering: not archived, not empty, not past their discard date. */
    val usableVials: List<Vials.Status> by lazy {
        vialStatuses.filter { !it.vial.archived && !it.isEmpty && !it.isPastDiscardDate }
    }

    /** The vial to preselect for a shot of [medicationId], or null when none fits. */
    fun suggestedVial(medicationId: Long?): Vials.Status? =
        Vials.suggested(vialStatuses, medicationId, System.currentTimeMillis())

    val weights: List<WeightPoint> by lazy {
        records.mapNotNull { r -> r.weightKg?.let { WeightPoint(LocalDate.parse(r.date), it) } }.sortedBy { it.date }
    }

    fun weightsUpTo(today: LocalDate): List<WeightPoint> = weights.filter { !it.date.isAfter(today) }

    val dayEffects: List<DaySideEffects> by lazy {
        effectsByDate.map { (d, list) -> DaySideEffects(LocalDate.parse(d), list.map { it.name to it.severity }) }
    }

    val takenForStats: List<TakenShot> by lazy {
        // The site name is denormalised onto the shot, so a renamed or deleted site keeps the name
        // it was logged under. When it is missing -- rows written before that field, or imported
        // from a file that had only an id -- fall back to the live site rather than showing nothing.
        taken.map {
            TakenShot(
                it.occurredAtEpochMs, it.dosageStrengthMg, it.medicationName, it.dosageColorHex,
                it.injectionSiteId, it.siteName ?: it.injectionSiteId?.let { id -> sitesById[id]?.name },
                siteColorHex = it.injectionSiteId?.let { id -> sitesById[id]?.colorHex },
                painLevel = it.painLevel,
            )
        }
    }

    /** Types the user has actually used, most recent first; falls back to visible medications' types. */
    val chartableTypeIds: List<String> by lazy {
        val used = taken.sortedByDescending { it.occurredAtEpochMs }.map { it.typeId }.distinct()
        val fromMeds = medications.filter { it.visible }.map { it.typeId }.distinct()
        (used + fromMeds).distinct().filter { it in typesById }
    }

    val defaultTypeId: String get() = chartableTypeIds.firstOrNull() ?: Catalog.TIRZEPATIDE

    /**
     * What to call a molecule on screen: the name the user's own most recent shot of it used.
     *
     * The level cards named the molecule while every shot row named the brand, so a Mounjaro
     * user met "Tirzepatide" on the summary and "Zepbound" in their history and recognised
     * neither. The molecule is how the PK model is keyed; it is not how anyone refers to the
     * pen in their fridge. Falls back to the molecule when nothing has been logged yet, which
     * is the only case where the app has nothing better to say.
     */
    fun displayNameFor(typeId: String?): String {
        if (typeId == null) return ""
        val logged = shots.asSequence()
            .filter { it.typeId == typeId && it.medicationName.isNotBlank() }
            .maxByOrNull { it.occurredAtEpochMs }
            ?.medicationName
        return logged ?: typesById[typeId]?.name.orEmpty()
    }

    fun events(typeId: String?, includePlanned: Boolean = false): List<DoseEvent> =
        (if (includePlanned) shots else taken)
            .filter { typeId == null || it.typeId == typeId }
            .map { DoseEvent(it.occurredAtEpochMs, it.dosageStrengthMg, it.typeId) }

    fun nextShot(nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): NextShot? = ShotSchedule.next(
        lastTakenAtMs = taken.lastOrNull()?.occurredAtEpochMs,
        earliestPlanned = planned.firstOrNull()?.let { it.id to it.occurredAtEpochMs },
        daysBetweenShots = settings.daysBetweenShots,
        nowMs = nowMs, zone = zone,
    )

    fun recommendedSiteId(): Long? {
        val lastUsed = taken.filter { it.injectionSiteId != null }
            .groupBy { it.injectionSiteId!! }.mapValues { (_, v) -> v.maxOf { it.occurredAtEpochMs } }
        return SiteRotation.next(
            sites = sites.map { RotationSite(it.id, it.sortOrder, it.visible, it.isUnknown) },
            lastSiteId = taken.lastOrNull { it.injectionSiteId != null }?.injectionSiteId,
            lastUsedBySite = lastUsed,
            mode = settings.rotationMode,
        )
    }

    /** Medication most recently used, else the user's preferred one, else the first visible one. */
    fun defaultMedication(): MedicationEntity? {
        val lastId = taken.lastOrNull()?.medicationId
        return medications.firstOrNull { it.id == lastId && it.visible }
            ?: settings.preferredMedicationId?.let { pref -> medications.firstOrNull { it.id == pref && it.visible } }
            ?: medications.firstOrNull { it.visible }
    }

    fun dosesFor(medicationId: Long): List<DosageEntity> =
        dosages.filter { it.medicationId == medicationId }.sortedBy { it.strengthMg }

    val isEmpty: Boolean get() = shots.isEmpty() && records.isEmpty()
}
