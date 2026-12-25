package app.jections.data.backup

import androidx.room.withTransaction
import app.jections.data.Catalog
import app.jections.data.SettingsRepository
import app.jections.data.db.DayRecordEntity
import app.jections.data.db.DaySideEffectEntity
import app.jections.data.db.DosageEntity
import app.jections.data.db.InjectionSiteEntity
import app.jections.data.db.MedicationEntity
import app.jections.data.db.MedicationTypeEntity
import app.jections.data.db.ShotEntity
import app.jections.data.db.VialEntity
import app.jections.data.db.SideEffectDefinitionEntity
import app.jections.data.db.JectionsDatabase
import java.time.Instant
import java.time.LocalDate
import kotlin.math.abs

enum class ImportMode {
    /** Adds what is missing; existing records win on conflict. Settings are kept. */
    MERGE,
    /** Wipes all data and settings, then restores the backup exactly. */
    REPLACE,
}

data class ImportCounts(var imported: Int = 0, var skipped: Int = 0, var failed: Int = 0)

data class ImportSummary(
    val medications: ImportCounts = ImportCounts(),
    val dosages: ImportCounts = ImportCounts(),
    val sites: ImportCounts = ImportCounts(),
    val sideEffects: ImportCounts = ImportCounts(),
    val shots: ImportCounts = ImportCounts(),
    val days: ImportCounts = ImportCounts(),
    val vials: ImportCounts = ImportCounts(),
    /**
     * The span the file's own records cover, as local dates, or null when it held none.
     *
     * A list of totals says a number of rows arrived and not which rows. Someone restoring after
     * losing a phone wants to know their history came back, and "Shots: 42 added" is consistent
     * with having restored the wrong file, or last year's. The first and last date in the file is
     * the cheapest thing that distinguishes those.
     */
    var earliestDate: String? = null,
    var latestDate: String? = null,
)

/** Builds backups from the database and restores them inside a single transaction. */
class BackupService(
    private val db: JectionsDatabase,
    private val settings: SettingsRepository,
    private val appVersion: String,
) {
    private val catalog = db.catalogDao()
    private val shots = db.shotDao()
    private val days = db.dayDao()
    private val vials = db.vialDao()

    suspend fun export(nowMs: Long = System.currentTimeMillis()): BackupFile {
        val effects = days.sideEffects().groupBy { it.date }
        return BackupFile(
            exportedAt = Instant.ofEpochMilli(nowMs).toString(),
            appVersion = appVersion,
            settings = settings.current(),
            reminder = settings.currentReminder(),
            medicationTypes = catalog.types().map { BType(it.id, it.name, it.bioavailability, it.tmaxHours, it.halfLifeHours, it.timePointsHours, it.note, it.publicationTitle, it.publicationUrl, it.isBuiltIn) },
            medications = catalog.medications().map { BMedication(it.id, it.name, it.typeId, it.visible, it.isBuiltIn, it.note, it.sortOrder) },
            dosages = catalog.dosages().map { BDosage(it.id, it.medicationId, it.strengthMg, it.colorHex, it.sortOrder) },
            injectionSites = catalog.sites().map { BSite(it.id, it.name, it.colorHex, it.region, it.visible, it.isBuiltIn, it.isUnknown, it.sortOrder) },
            sideEffectDefinitions = catalog.sideEffects().map {
                BSideEffectDef(it.id, it.name, it.visible, it.isBuiltIn, it.sortOrder,
                    isRedFlag = it.isRedFlag, isUrgent = it.isUrgent, isEmergency = it.isEmergency)
            },
            vials = vials.all().map {
                BVial(it.id, it.label, it.medicationId, it.medicationName, it.concentrationMgPerMl,
                    it.totalVolumeMl, it.openedAtEpochMs, it.createdAtEpochMs, it.updatedAtEpochMs,
                    powderMg = it.powderMg, diluentMl = it.diluentMl,
                    discardAfterDays = it.discardAfterDays, archived = it.archived, note = it.note)
            },
            shots = shots.all().sortedBy { it.occurredAtEpochMs }.map {
                BShot(it.id, it.occurredAtEpochMs, it.zoneId, it.wasTaken, it.medicationId, it.medicationName, it.typeId,
                    it.dosageStrengthMg, it.dosageColorHex, it.injectionSiteId, it.siteName, it.painLevel, it.notes,
                    it.createdAtEpochMs, it.updatedAtEpochMs,
                    vialId = it.vialId, concentrationMgPerMl = it.concentrationMgPerMl)
            },
            days = days.records().map { r ->
                BDay(r.date, r.notes, r.caloriesKcal, r.proteinG, r.waterMl, r.weightKg, r.updatedAtEpochMs,
                    effects[r.date].orEmpty().map { BDaySideEffect(it.sideEffectId, it.name, it.severity) },
                    carbsG = r.carbsG, fatG = r.fatG, fiberG = r.fiberG)
            },
        )
    }

    suspend fun import(file: BackupFile, mode: ImportMode): ImportSummary {
        val summary = ImportSummary()
        // Read off the file rather than the database, so the span describes what was restored and
        // not what happens to be stored afterwards -- which in merge mode is a different thing.
        // Only valid rows contribute so a malformed date cannot pollute the span or crash formatting.
        val dates = buildList {
            file.days.forEach { d ->
                if (BackupCodec.isValid(d)) add(LocalDate.parse(d.date))
            }
            file.shots.forEach { s ->
                if (BackupCodec.isValid(s)) {
                    add(
                        Instant.ofEpochMilli(s.occurredAtEpochMs)
                            .atZone(java.time.ZoneId.of(s.zoneId))
                            .toLocalDate(),
                    )
                }
            }
        }
        summary.earliestDate = dates.minOrNull()?.toString()
        summary.latestDate = dates.maxOrNull()?.toString()
        val priorWeightDates = if (mode == ImportMode.MERGE) {
            days.records().mapNotNull { r ->
                if (r.weightKg != null) runCatching { LocalDate.parse(r.date) }.getOrNull() else null
            }
        } else emptyList()
        val earliestImportedWeightDate = file.days.mapNotNull { d ->
            if (BackupCodec.isValid(d) && d.weightKg != null) LocalDate.parse(d.date) else null
        }.minOrNull()
        val medMap = db.withTransaction {
            if (mode == ImportMode.REPLACE) db.wipeDao().wipeAll()
            // Types: built-ins always present; custom type parameters restored in replace mode.
            val localTypes = catalog.types().associateBy { it.id }
            Catalog.types.forEach { if (localTypes[it.id] == null) catalog.upsertType(it) }
            file.medicationTypes.forEach { t ->
                val isCustom = !Catalog.types.any { it.id == t.id } || t.id == Catalog.CUSTOM
                if (isCustom && (mode == ImportMode.REPLACE || localTypes[t.id] == null) &&
                    t.bioavailability.isFinite() && t.bioavailability in 0.0001..1.0 &&
                    t.tmaxHours.isFinite() && t.tmaxHours > 0 &&
                    t.halfLifeHours.isFinite() && t.halfLifeHours > 0) {
                    catalog.upsertType(MedicationTypeEntity(t.id, t.name, t.bioavailability, t.tmaxHours, t.halfLifeHours,
                        t.timePointsHours, t.note, t.publicationTitle, t.publicationUrl, t.isBuiltIn))
                }
            }
            val typeIds = catalog.types().map { it.id }.toSet()

            val medMap = importMedications(file, typeIds, summary.medications)
            importDosages(file, medMap, summary.dosages)
            val siteMap = importSites(file, summary.sites)
            val effectMap = importSideEffectDefs(file, summary.sideEffects)
            val vialMap = importVials(file, medMap, summary.vials)
            importShots(file, mode, typeIds, medMap, siteMap, vialMap, summary.shots)
            importDays(file, mode, effectMap, summary.days)

            if (catalog.medications().none { it.visible }) {
                catalog.medications().firstOrNull()?.let { catalog.updateMedication(it.copy(visible = true)) }
            }
            medMap
        }
        // DataStore is not part of the SQLite transaction, so settings change only after it commits.
        if (mode == ImportMode.REPLACE) {
            val s = file.settings
            val sanitized = s.copy(
                daysBetweenShots = s.daysBetweenShots.coerceIn(1, 30),
                weightStartDate = s.weightStartDate?.takeIf { runCatching { LocalDate.parse(it) }.isSuccess },
                maintenanceStartDate = s.maintenanceStartDate?.takeIf { runCatching { LocalDate.parse(it) }.isSuccess },
                maintenanceDeltaKg = s.maintenanceDeltaKg.takeIf { it.isFinite() && it > 0 } ?: 1.0,
                weightStartKg = s.weightStartKg?.takeIf { it.isFinite() && it > 0 },
                goalWeightKg = s.goalWeightKg?.takeIf { it.isFinite() && it > 0 },
                heightInches = s.heightInches?.takeIf { it.isFinite() && it > 0 },
                preferredMedicationId = s.preferredMedicationId?.let { medMap[it] },
            )
            settings.replaceAll(sanitized, file.reminder)
        } else {
            settings.clearStaleStartWeightIfNeeded(earliestImportedWeightDate, priorWeightDates)
        }
        return summary
    }

    private suspend fun importMedications(file: BackupFile, typeIds: Set<String>, c: ImportCounts): Map<Long, Long> {
        val map = mutableMapOf<Long, Long>()
        val existing = catalog.medications().associateBy { it.name.lowercase() }.toMutableMap()
        file.medications.forEach { m ->
            if (m.name.isBlank()) { c.failed++; return@forEach }
            val name = m.name.trim()
            val match = existing[name.lowercase()]
            if (match != null) { map[m.id] = match.id; c.skipped++; return@forEach }
            val entity = MedicationEntity(
                name = name, typeId = if (m.typeId in typeIds) m.typeId else Catalog.CUSTOM,
                visible = m.visible, isBuiltIn = m.isBuiltIn, note = m.note.take(300), sortOrder = m.sortOrder,
            )
            val id = catalog.insertMedication(entity)
            existing[name.lowercase()] = entity.copy(id = id)
            map[m.id] = id; c.imported++
        }
        return map
    }

    private suspend fun importDosages(file: BackupFile, medMap: Map<Long, Long>, c: ImportCounts) {
        file.dosages.forEach { d ->
            val medId = medMap[d.medicationId]
            if (medId == null || !d.strengthMg.isFinite() || d.strengthMg <= 0 || d.strengthMg > 1000) { c.failed++; return@forEach }
            if (catalog.dosagesFor(medId).any { abs(it.strengthMg - d.strengthMg) < 0.0005 }) { c.skipped++; return@forEach }
            catalog.insertDosage(DosageEntity(medicationId = medId, strengthMg = d.strengthMg, colorHex = d.colorHex, sortOrder = d.sortOrder))
            c.imported++
        }
    }

    private suspend fun importSites(file: BackupFile, c: ImportCounts): Map<Long, Long> {
        val map = mutableMapOf<Long, Long>()
        val existing = catalog.sites().associateBy { it.name.lowercase() }.toMutableMap()
        file.injectionSites.forEach { s ->
            if (s.name.isBlank()) { c.failed++; return@forEach }
            val name = s.name.trim()
            val match = existing[name.lowercase()]
            if (match != null) { map[s.id] = match.id; c.skipped++; return@forEach }
            val entity = InjectionSiteEntity(
                name = name, colorHex = s.colorHex, region = s.region, visible = s.visible,
                isBuiltIn = s.isBuiltIn, isUnknown = s.isUnknown, sortOrder = s.sortOrder,
            )
            val id = catalog.insertSite(entity)
            existing[name.lowercase()] = entity.copy(id = id)
            map[s.id] = id
            c.imported++
        }
        return map
    }

    private suspend fun importSideEffectDefs(file: BackupFile, c: ImportCounts): Map<Long, Long> {
        val map = mutableMapOf<Long, Long>()
        val existing = catalog.sideEffects().associateBy { it.name.lowercase() }.toMutableMap()
        file.sideEffectDefinitions.forEach { s ->
            if (s.name.isBlank()) { c.failed++; return@forEach }
            val name = s.name.trim()
            val match = existing[name.lowercase()]
            if (match != null) { map[s.id] = match.id; c.skipped++; return@forEach }
            val entity = SideEffectDefinitionEntity(
                name = name, visible = s.visible, isBuiltIn = s.isBuiltIn, sortOrder = s.sortOrder,
                isRedFlag = s.isRedFlag || s.isUrgent || s.isEmergency,
                isUrgent = s.isUrgent || s.isEmergency,
                isEmergency = s.isEmergency,
            )
            val id = catalog.insertSideEffect(entity)
            existing[name.lowercase()] = entity.copy(id = id)
            map[s.id] = id
            c.imported++
        }
        return map
    }

    private suspend fun importShots(
        file: BackupFile, mode: ImportMode, typeIds: Set<String>,
        medMap: Map<Long, Long>, siteMap: Map<Long, Long>, vialMap: Map<Long, Long>, c: ImportCounts,
    ) {
        fun key(at: Long, name: String, mg: Double, taken: Boolean) =
            "$at|${name.lowercase()}|${(mg * 1000).toLong()}|$taken"
        val existing = if (mode == ImportMode.MERGE) {
            shots.all().map { key(it.occurredAtEpochMs, it.medicationName, it.dosageStrengthMg, it.wasTaken) }.toMutableSet()
        } else mutableSetOf()
        file.shots.forEach { s ->
            if (!BackupCodec.isValid(s)) { c.failed++; return@forEach }
            val k = key(s.occurredAtEpochMs, s.medicationName, s.dosageStrengthMg, s.wasTaken)
            if (!existing.add(k)) { c.skipped++; return@forEach }
            shots.insert(ShotEntity(
                occurredAtEpochMs = s.occurredAtEpochMs, zoneId = s.zoneId, wasTaken = s.wasTaken,
                medicationId = s.medicationId?.let { medMap[it] }, medicationName = s.medicationName,
                typeId = if (s.typeId in typeIds) s.typeId else Catalog.CUSTOM,
                dosageStrengthMg = s.dosageStrengthMg, dosageColorHex = s.dosageColorHex,
                injectionSiteId = s.injectionSiteId?.let { siteMap[it] }, siteName = s.siteName,
                painLevel = s.painLevel, notes = s.notes,
                // The vial link survives only if that vial came across too. The concentration is
                // kept either way: it records how much liquid the shot took, which stays true
                // whether or not the vial it came from is in this file.
                vialId = s.vialId?.let { vialMap[it] },
                concentrationMgPerMl = s.concentrationMgPerMl?.takeIf { it.isFinite() && it > 0 },
                createdAtEpochMs = s.createdAtEpochMs, updatedAtEpochMs = s.updatedAtEpochMs,
            ))
            c.imported++
        }
    }

    /**
     * Restores vials, returning old id -> new id so shots can be relinked.
     *
     * Matched on label and open date rather than id, since ids are reassigned on insert. A vial
     * whose concentration or volume cannot give an answer is refused rather than imported as a
     * divide-by-zero waiting to happen.
     */
    private suspend fun importVials(file: BackupFile, medMap: Map<Long, Long>, c: ImportCounts): Map<Long, Long> {
        val map = mutableMapOf<Long, Long>()
        fun key(label: String, openedAt: Long?) = "${label.trim().lowercase()}|${openedAt ?: 0}"
        val existing = vials.all().associateBy { key(it.label, it.openedAtEpochMs) }.toMutableMap()
        file.vials.forEach { v ->
            val label = v.label.trim()
            if (label.isEmpty() ||
                !v.concentrationMgPerMl.isFinite() || v.concentrationMgPerMl <= 0 ||
                !v.totalVolumeMl.isFinite() || v.totalVolumeMl <= 0
            ) { c.failed++; return@forEach }
            val k = key(label, v.openedAtEpochMs)
            val match = existing[k]
            if (match != null) { map[v.id] = match.id; c.skipped++; return@forEach }
            val id = vials.insert(VialEntity(
                label = label.take(60), medicationId = v.medicationId?.let { medMap[it] },
                medicationName = v.medicationName, concentrationMgPerMl = v.concentrationMgPerMl,
                powderMg = v.powderMg?.takeIf { it.isFinite() && it > 0 },
                diluentMl = v.diluentMl?.takeIf { it.isFinite() && it > 0 },
                totalVolumeMl = v.totalVolumeMl, openedAtEpochMs = v.openedAtEpochMs,
                discardAfterDays = v.discardAfterDays?.takeIf { it in 1..365 },
                archived = v.archived, note = v.note.take(300),
                createdAtEpochMs = v.createdAtEpochMs, updatedAtEpochMs = v.updatedAtEpochMs,
            ))
            map[v.id] = id
            existing[k] = VialEntity(
                id = id, label = label, medicationId = null, medicationName = v.medicationName,
                concentrationMgPerMl = v.concentrationMgPerMl, totalVolumeMl = v.totalVolumeMl,
                openedAtEpochMs = v.openedAtEpochMs, createdAtEpochMs = v.createdAtEpochMs,
                updatedAtEpochMs = v.updatedAtEpochMs,
            )
            c.imported++
        }
        return map
    }

    private suspend fun importDays(file: BackupFile, mode: ImportMode, effectMap: Map<Long, Long>, c: ImportCounts) {
        file.days.forEach { d ->
            if (!BackupCodec.isValid(d)) { c.failed++; return@forEach }
            val local = if (mode == ImportMode.MERGE) days.record(d.date) else null
            val localEffects = if (local != null) days.sideEffectsFor(d.date) else emptyList()
            val record = DayRecordEntity(
                date = d.date,
                notes = local?.notes?.ifBlank { null } ?: d.notes.take(1000),
                caloriesKcal = local?.caloriesKcal ?: d.caloriesKcal,
                proteinG = local?.proteinG ?: d.proteinG,
                carbsG = local?.carbsG ?: d.carbsG,
                fatG = local?.fatG ?: d.fatG,
                fiberG = local?.fiberG ?: d.fiberG,
                waterMl = local?.waterMl ?: d.waterMl,
                weightKg = local?.weightKg ?: d.weightKg,
                updatedAtEpochMs = maxOf(local?.updatedAtEpochMs ?: 0, d.updatedAtEpochMs),
            )
            val names = localEffects.map { it.name.lowercase() }.toMutableSet()
            val effects = localEffects + d.sideEffects.filter { names.add(it.name.lowercase()) }.map {
                DaySideEffectEntity(date = d.date, sideEffectId = it.sideEffectId?.let { id -> effectMap[id] }, name = it.name, severity = it.severity)
            }
            if (local != null && record == local && effects.size == localEffects.size) { c.skipped++; return@forEach }
            days.saveDay(record, effects.map { it.copy(id = 0) })
            c.imported++
        }
    }
}
