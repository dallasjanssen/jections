package app.tidemark.core

import app.tidemark.data.Catalog
import app.tidemark.data.ReminderSettings
import app.tidemark.data.UserSettings
import app.tidemark.data.db.DayRecordEntity
import app.tidemark.data.db.DaySideEffectEntity
import app.tidemark.data.db.DosageEntity
import app.tidemark.data.db.InjectionSiteEntity
import app.tidemark.data.db.MedicationEntity
import app.tidemark.data.db.MedicationTypeEntity
import app.tidemark.data.db.ShotEntity
import app.tidemark.data.db.SideEffectDefinitionEntity
import app.tidemark.data.toProfile
import app.tidemark.domain.DaySideEffects
import app.tidemark.domain.NextShot
import app.tidemark.domain.RotationSite
import app.tidemark.domain.ShotSchedule
import app.tidemark.domain.SiteRotation
import app.tidemark.domain.TakenShot
import app.tidemark.domain.WeightPoint
import app.tidemark.domain.pk.DoseEvent
import app.tidemark.domain.pk.LevelEngine
import java.time.LocalDate
import java.time.ZoneId

/**
 * Everything the screens read, as one immutable snapshot. Built from Room and DataStore flows in
 * [app.tidemark.AppContainer.data]; derived values are computed lazily and cached per snapshot.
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
) {
    /**
     * Population PK models are scaled to the user's most recently recorded weight, so the estimate
     * reflects them rather than the published reference individual. With no weight recorded the
     * reference weight is used.
     */
    val engine: LevelEngine by lazy { LevelEngine(types.map { it.toProfile() }, latestWeightKg) }

    /** Most recent recorded weight in kg, or null if none has been entered. */
    val latestWeightKg: Double? by lazy { weights.lastOrNull()?.kg }
    val taken: List<ShotEntity> by lazy { shots.filter { it.wasTaken }.sortedBy { it.occurredAtEpochMs } }
    val planned: List<ShotEntity> by lazy { shots.filter { !it.wasTaken }.sortedBy { it.occurredAtEpochMs } }
    val typesById by lazy { types.associateBy { it.id } }
    val medicationsById by lazy { medications.associateBy { it.id } }
    val sitesById by lazy { sites.associateBy { it.id } }
    val recordsByDate by lazy { records.associateBy { it.date } }
    val effectsByDate by lazy { daySideEffects.groupBy { it.date } }

    val weights: List<WeightPoint> by lazy {
        records.mapNotNull { r -> r.weightKg?.let { WeightPoint(LocalDate.parse(r.date), it) } }.sortedBy { it.date }
    }

    fun weightsUpTo(today: LocalDate): List<WeightPoint> = weights.filter { !it.date.isAfter(today) }

    val dayEffects: List<DaySideEffects> by lazy {
        effectsByDate.map { (d, list) -> DaySideEffects(LocalDate.parse(d), list.map { it.name to it.severity }) }
    }

    val takenForStats: List<TakenShot> by lazy {
        taken.map { TakenShot(it.occurredAtEpochMs, it.dosageStrengthMg, it.medicationName, it.dosageColorHex, it.injectionSiteId, it.siteName) }
    }

    /** Types the user has actually used, most recent first; falls back to visible medications' types. */
    val chartableTypeIds: List<String> by lazy {
        val used = taken.sortedByDescending { it.occurredAtEpochMs }.map { it.typeId }.distinct()
        val fromMeds = medications.filter { it.visible }.map { it.typeId }.distinct()
        (used + fromMeds).distinct().filter { it in typesById }
    }

    val defaultTypeId: String get() = chartableTypeIds.firstOrNull() ?: Catalog.TIRZEPATIDE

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
