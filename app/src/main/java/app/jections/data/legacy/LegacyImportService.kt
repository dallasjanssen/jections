package app.jections.data.legacy

import androidx.room.withTransaction
import app.jections.data.Catalog
import app.jections.data.CatalogRepository
import app.jections.data.DayEntry
import app.jections.data.DayRepository
import app.jections.data.SeedNames
import app.jections.data.ShotRepository
import app.jections.data.backup.ImportCounts
import app.jections.data.backup.ImportMode
import app.jections.data.backup.ImportSummary
import app.jections.data.db.DosageEntity
import app.jections.data.db.DaySideEffectEntity
import app.jections.data.db.InjectionSiteEntity
import app.jections.data.db.MedicationEntity
import app.jections.data.db.ShotEntity
import app.jections.data.db.SideEffectDefinitionEntity
import app.jections.data.db.JectionsDatabase
import app.jections.domain.Validators
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException

/**
 * What a legacy import did, beyond the shared [ImportSummary] counts.
 *
 * @property unmappedFields values present in the file that Jections has no field for, by name, with
 *   how many days carried one. Reported rather than silently dropped.
 * @property createdMedications names of medications created to hold imported shots.
 * @property createdSites names of injection sites created.
 * @property createdSideEffects names of side effects created.
 * @property addedDoses dose strengths added to a medication's presets.
 * @property timeZone the zone the file declared, used to interpret its day boundaries.
 */
data class LegacyImportReport(
    val summary: ImportSummary,
    val unmappedFields: Map<String, Int> = emptyMap(),
    val createdMedications: List<String> = emptyList(),
    val createdSites: List<String> = emptyList(),
    val createdSideEffects: List<String> = emptyList(),
    val addedDoses: List<String> = emptyList(),
    val timeZone: String? = null,
)

/**
 * Imports a [LegacyExport] by mapping its names onto Jections's own catalog, creating only what is
 * genuinely missing. The whole import runs in one transaction: a failure leaves nothing behind.
 *
 * Merge mode adds what is absent and never overwrites: a shot already recorded at the same instant,
 * medication and dose is skipped, and a day's field is filled only when empty, so anything typed in
 * Jections wins over the imported copy.
 */
class LegacyImportService(
    private val db: JectionsDatabase,
    private val catalog: CatalogRepository,
    private val shots: ShotRepository,
    private val days: DayRepository,
    private val seedNames: SeedNames = SeedNames { _, key -> key.replace('_', ' ').replaceFirstChar { it.uppercase() } },
    private val settings: app.jections.data.SettingsRepository? = null,
) {

    suspend fun import(
        export: LegacyExport,
        mode: ImportMode,
        nowMs: Long = System.currentTimeMillis(),
    ): LegacyImportReport {
        val priorWeightDates = if (mode == ImportMode.MERGE) {
            days.records().mapNotNull { r ->
                if (r.weightKg != null) runCatching { LocalDate.parse(r.date) }.getOrNull() else null
            }
        } else emptyList()
        var earliestImportedWeightDate: LocalDate? = null
        val report = db.withTransaction {
        if (mode == ImportMode.REPLACE) {
            db.wipeDao().wipeAll()
            catalog.ensureSeeded(seedNames)
        }

        val summary = ImportSummary()
        val unmapped = mutableMapOf<String, Int>()
        val createdMeds = mutableListOf<String>()
        val createdSites = mutableListOf<String>()
        val createdEffects = mutableListOf<String>()
        val addedDoses = mutableListOf<String>()
        // Existing catalog entries the file's names resolved to; reported as "already there" so a
        // successful match is never shown as zero.
        val matchedMeds = mutableSetOf<Long>()
        val matchedSites = mutableSetOf<Long>()
        val matchedEffects = mutableSetOf<Long>()
        val matchedDoses = mutableSetOf<String>()

        val zone = runCatching { ZoneId.of(export.timeZone ?: "") }.getOrElse { ZoneId.systemDefault() }

        // Existing catalog, refreshed as the import creates entries.
        val types = catalog.types()
        var medications = catalog.medications().toMutableList()
        var sites = catalog.sites().toMutableList()
        var effects = catalog.sideEffects().toMutableList()
        var dosages = catalog.dosages().toMutableList()
        val existingShots = shots.all()

        /** A key that identifies the same shot across imports. */
        fun shotKey(atMs: Long, medName: String, mg: Double, taken: Boolean) =
            "$atMs|${medName.lowercase()}|${normaliseDose(mg)}|$taken"

        val seenShots = existingShots
            .map { shotKey(it.occurredAtEpochMs, it.medicationName, it.dosageStrengthMg, it.wasTaken) }
            .toMutableSet()

        suspend fun resolveMedication(rawName: String?): MedicationEntity? {
            val name = rawName?.trim().orEmpty()
            if (name.isEmpty()) return null
            LegacyNames.match(name, medications) { it.name }?.let { matchedMeds += it.id; return it }
            // No medication by that name: find the type it names, else fall back to Custom.
            val typeId = LegacyNames.match(name, types) { it.name }?.id ?: Catalog.CUSTOM
            val id = catalog.saveMedication(
                MedicationEntity(
                    name = name,
                    typeId = typeId,
                    visible = true,
                    isBuiltIn = false,
                    sortOrder = medications.size,
                ),
                emptyList(),
            )
            val created = catalog.medication(id) ?: return null
            medications = catalog.medications().toMutableList()
            createdMeds += created.name
            summary.medications.imported++
            return created
        }

        suspend fun resolveSite(rawName: String?): InjectionSiteEntity? {
            val name = rawName?.trim().orEmpty()
            if (name.isEmpty()) return null
            LegacyNames.match(name, sites) { it.name }?.let { matchedSites += it.id; return it }
            if (Validators.siteName(name, sites.map { it.name }) != null) {
                summary.sites.failed++
                return null
            }
            catalog.addSite(name, null)
            sites = catalog.sites().toMutableList()
            createdSites += name
            summary.sites.imported++
            return sites.firstOrNull { it.name.equals(name, ignoreCase = true) }
        }

        suspend fun resolveSideEffect(rawName: String?): SideEffectDefinitionEntity? {
            val name = rawName?.trim().orEmpty()
            if (name.isEmpty()) return null
            LegacyNames.match(name, effects) { it.name }?.let { matchedEffects += it.id; return it }
            catalog.addSideEffect(name)
            effects = catalog.sideEffects().toMutableList()
            createdEffects += name
            summary.sideEffects.imported++
            return effects.firstOrNull { it.name.equals(name, ignoreCase = true) }
        }

        /** Makes sure an imported strength is also offered as a preset for that medication. */
        suspend fun ensureDose(med: MedicationEntity, mg: Double, colorHex: String?): String {
            val existing = dosages.filter { it.medicationId == med.id }
            existing.firstOrNull { it.strengthMg == mg }?.let { matchedDoses += "${med.id}|$mg"; return it.colorHex }
            val color = colorHex?.takeIf { HEX.matches(it) } ?: Catalog.colorForIndex(existing.size)
            catalog.saveMedication(med, existing + DosageEntity(medicationId = med.id, strengthMg = mg, colorHex = color, sortOrder = existing.size))
            dosages = catalog.dosages().toMutableList()
            addedDoses += "${med.name} ${mg} mg"
            summary.dosages.imported++
            return color
        }

        for (entry in export.days) {
            for ((_, day) in entry) {
                val date = day.localDate?.let {
                    runCatching { LocalDate.parse(it) }.getOrNull()
                }
                if (date == null && day.shots.isEmpty()) {
                    summary.days.failed++
                    continue
                }

                // --- shots -------------------------------------------------------------------
                for (s in day.shots) {
                    val atMs = s.timestamp?.let { it * 1000L }
                    val med = resolveMedication(s.medicationName)
                    val mgRaw = s.dosageStrength
                    if (atMs == null || med == null || mgRaw == null || mgRaw <= 0) {
                        summary.shots.failed++
                        continue
                    }
                    val mg = normaliseDose(mgRaw)
                    if (Validators.dose(mg) != null) {
                        summary.shots.failed++
                        continue
                    }
                    val key = shotKey(atMs, med.name, mg, s.taken)
                    if (key in seenShots) {
                        summary.shots.skipped++
                        continue
                    }
                    val site = resolveSite(s.injectionSite)
                    val color = ensureDose(med, mg, s.dosageColor)
                    val note = s.notes.orEmpty().take(Validators.MAX_NOTE_LENGTH)
                    shots.save(
                        ShotEntity(
                            occurredAtEpochMs = atMs,
                            zoneId = zone.id,
                            wasTaken = s.taken,
                            medicationId = med.id,
                            medicationName = med.name,
                            typeId = med.typeId,
                            dosageStrengthMg = mg,
                            dosageColorHex = color,
                            injectionSiteId = site?.id,
                            siteName = site?.name,
                            painLevel = s.painLevel?.coerceIn(0, 10),
                            notes = note,
                            createdAtEpochMs = nowMs,
                            updatedAtEpochMs = nowMs,
                        ),
                    )
                    seenShots += key
                    summary.shots.imported++
                }

                if (date == null) continue

                // --- daily metrics -----------------------------------------------------------
                // Only the SI measures are read; see LegacyExport for why the display twins are not.
                val weightKg = LegacyUnits.kilograms(day.weight)?.takeIf { it.isFinite() && it > 0 }
                if (weightKg != null) {
                    earliestImportedWeightDate = earliestImportedWeightDate?.let { minOf(it, date) } ?: date
                }
                val caloriesKcal = LegacyUnits.kilocalories(day.calories)?.takeIf { it.isFinite() && it >= 0 }
                val proteinG = LegacyUnits.grams(day.protein)?.takeIf { it.isFinite() && it >= 0 }
                val waterMl = LegacyUnits.millilitres(day.water)?.takeIf { it.isFinite() && it >= 0 }

                // A measure present in the file but unreadable -- a unit this app does not know,
                // or none stated -- is dropped rather than guessed at, which is right, and until
                // now was dropped in silence, which was not. The documentation said these were
                // "skipped and counted" and nothing counted them, so a file using a unit outside
                // the known set would lose every weight in it and report a clean import. The
                // counter is what makes the refusal to guess honest instead of merely safe.
                countDropped(unmapped, DROPPED_WEIGHT, day.weight, weightKg)
                countDropped(unmapped, DROPPED_CALORIES, day.calories, caloriesKcal)
                countDropped(unmapped, DROPPED_PROTEIN, day.protein, proteinG)
                countDropped(unmapped, DROPPED_WATER, day.water, waterMl)

                // Carbs and fibre are plain numbers with no unit stated, unlike the measures above.
                // Grams is the only reading consistent with the calorie and protein figures beside
                // them, and with their range; see docs/LEGACY_IMPORT.md.
                val carbsG = day.carbs?.takeIf { it.isFinite() && it >= 0 }
                val fiberG = day.fiber?.takeIf { it.isFinite() && it >= 0 }
                // Exercise is deliberately not imported: the file states no unit for it and Jections
                // has no exercise field. Counted so the user is told rather than left to notice.
                day.exercise?.let { unmapped["Exercise"] = (unmapped["Exercise"] ?: 0) + 1 }

                val effectRows = mutableListOf<DaySideEffectEntity>()
                val seenEffectNames = mutableSetOf<String>()
                for ((rawName, severity) in day.sideEffects) {
                    if (rawName.isBlank()) continue
                    val def = resolveSideEffect(rawName)
                    val resolvedName = def?.name ?: rawName.trim()
                    if (!seenEffectNames.add(resolvedName.lowercase())) continue
                    val value = severity.toInt().coerceIn(1, 10)
                    effectRows += DaySideEffectEntity(
                        date = date.toString(),
                        sideEffectId = def?.id,
                        name = resolvedName,
                        severity = value,
                    )
                }

                val hasAnything = weightKg != null || caloriesKcal != null || proteinG != null ||
                    carbsG != null || fiberG != null || waterMl != null || effectRows.isNotEmpty() ||
                    !day.notes.isNullOrBlank()
                if (!hasAnything) continue

                val current = days.day(date)
                val record = current.record
                val merged = record.copy(
                    // An existing value always wins, so anything typed in Jections is preserved.
                    weightKg = record.weightKg ?: weightKg,
                    caloriesKcal = record.caloriesKcal ?: caloriesKcal,
                    proteinG = record.proteinG ?: proteinG,
                    carbsG = record.carbsG ?: carbsG,
                    fiberG = record.fiberG ?: fiberG,
                    waterMl = record.waterMl ?: waterMl,
                    notes = record.notes.ifBlank { day.notes.orEmpty().take(Validators.MAX_NOTE_LENGTH) },
                )
                val keptEffects = current.sideEffects
                val newEffects = effectRows.filterNot { row ->
                    keptEffects.any { it.name.equals(row.name, ignoreCase = true) }
                }
                if (merged != record || newEffects.isNotEmpty()) {
                    days.save(
                        DayEntry(record = merged, sideEffects = keptEffects + newEffects),
                        nowMs,
                    )
                    summary.days.imported++
                } else {
                    summary.days.skipped++
                }
            }
        }

        summary.medications.skipped += matchedMeds.size
        summary.sites.skipped += matchedSites.size
        summary.sideEffects.skipped += matchedEffects.size
        summary.dosages.skipped += matchedDoses.size

        LegacyImportReport(
            summary = summary,
            unmappedFields = unmapped,
            createdMedications = createdMeds.distinct(),
            createdSites = createdSites.distinct(),
            createdSideEffects = createdEffects.distinct(),
            addedDoses = addedDoses.distinct(),
            timeZone = export.timeZone,
        )
        }
        settings?.clearStaleStartWeightIfNeeded(
            earliestImportedWeightDate = earliestImportedWeightDate,
            priorWeightDates = priorWeightDates,
            replaced = mode == ImportMode.REPLACE,
        )
        return report
    }

    private companion object {
        val HEX = Regex("^#[0-9A-Fa-f]{6}$")
    }
}

/** Names the dropped-measure counters appear under in the import report. */
private const val DROPPED_WEIGHT = "Weight (unit not recognised)"
private const val DROPPED_CALORIES = "Calories (unit not recognised)"
private const val DROPPED_PROTEIN = "Protein (unit not recognised)"
private const val DROPPED_WATER = "Water (unit not recognised)"

/**
 * Counts a measure that the file supplied and this app could not read.
 *
 * Present-but-unreadable is the case worth reporting: a measure simply absent from the file is not
 * a loss, and a measure converted is not either. Only the middle case -- there in the export,
 * refused here because its unit could not be trusted -- leaves a hole the user would otherwise
 * find months later in a chart.
 */
private fun countDropped(
    into: MutableMap<String, Int>,
    name: String,
    source: LegacyMeasure?,
    converted: Double?,
) {
    if (source?.value == null || converted != null) return
    into[name] = (into[name] ?: 0) + 1
}
