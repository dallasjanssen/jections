package app.jections.data

import androidx.room.withTransaction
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
import app.jections.domain.pk.PkProfile
import app.jections.domain.pk.PkStructure
import app.jections.domain.pk.PopPkParameters
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.ZoneId

/** Resolves seed keys to localized names. Separated so tests can seed without resources. */
fun interface SeedNames {
    fun name(kind: String, key: String): String

}

class CatalogRepository(private val db: JectionsDatabase) {
    private val dao = db.catalogDao()

    val types: Flow<List<MedicationTypeEntity>> = dao.observeTypes()
    val medications: Flow<List<MedicationEntity>> = dao.observeMedications()
    val dosages: Flow<List<DosageEntity>> = dao.observeDosages()
    val sites: Flow<List<InjectionSiteEntity>> = dao.observeSites()
    val sideEffects: Flow<List<SideEffectDefinitionEntity>> = dao.observeSideEffects()

    /**
     * Seeds on first run and refreshes built-in PK values on every launch (except the user-editable
     * Custom type). Idempotent and transactional.
     */
    suspend fun ensureSeeded(names: SeedNames) = db.withTransaction {
        val existing = dao.types().associateBy { it.id }
        val newTypeIds = Catalog.types.map { it.id }.filter { it !in existing }.toSet()
        Catalog.types.forEach { t ->
            if (t.id != Catalog.CUSTOM || existing[t.id] == null) dao.upsertType(t)
        }
        if (dao.medications().isEmpty()) {
            Catalog.products.forEachIndexed { i, p ->
                val id = dao.insertMedication(
                    // Investigational molecules start switched off. Retatrutide is not approved
                    // anywhere, and shipping it enabled in the same list as Zepbound and Wegovy
                    // was read by a clinician and a product reviewer as the app endorsing it --
                    // complete with a 1-12 mg ladder that looks like dosing guidance. The
                    // confirmation already guarding the medication editor never covered the
                    // seeded entry, because that entry was never chosen by anyone.
                    MedicationEntity(name = p.name, typeId = p.typeId,
                        visible = p.typeId !in Catalog.investigationalTypeIds &&
                            p.name !in Catalog.genericProductNames,
                        isBuiltIn = true, sortOrder = i),
                )
                p.dosesMg.forEachIndexed { j, mg ->
                    dao.insertDosage(DosageEntity(medicationId = id, strengthMg = mg, colorHex = Catalog.colorForIndex(j), sortOrder = j))
                }
            }
        }
        if (dao.sites().isEmpty()) {
            Catalog.sites.forEachIndexed { i, s ->
                dao.insertSite(InjectionSiteEntity(
                    name = names.name("site", s.key), colorHex = s.colorHex, region = s.region,
                    visible = true, isBuiltIn = true, isUnknown = s.isUnknown, sortOrder = i,
                ))
            }
        }
        if (dao.sideEffects().isEmpty()) {
            val redFlags = Catalog.sideEffectsRedFlag.toSet()
            (Catalog.weaveRedFlags(Catalog.sideEffectsVisible).map { it to true } +
                Catalog.sideEffectsHidden.map { it to false })
                .forEachIndexed { i, (key, visible) ->
                    dao.insertSideEffect(SideEffectDefinitionEntity(
                        name = names.name("side_effect", key), visible = visible, isBuiltIn = true,
                        sortOrder = i, isRedFlag = key in redFlags,
                        isUrgent = key in Catalog.sideEffectsUrgent,
                        isEmergency = key in Catalog.sideEffectsEmergency,
                    ))
                }
        }
        // Topped up rather than seeded only on a fresh install: these were added after release, and
        // the people who most need them are the ones already a year into a medication. Matched by
        // name so a reinstall or a restored backup does not duplicate them.
        val existingEffects = dao.sideEffects().map { it.name.lowercase() }.toSet()
        var order = dao.sideEffects().maxOfOrNull { it.sortOrder } ?: 0
        Catalog.sideEffectsRedFlag.forEach { key ->
            val name = names.name("side_effect", key)
            if (name.lowercase() !in existingEffects) {
                dao.insertSideEffect(SideEffectDefinitionEntity(
                    name = name, visible = true, isBuiltIn = true, sortOrder = ++order, isRedFlag = true,
                    isUrgent = key in Catalog.sideEffectsUrgent,
                    isEmergency = key in Catalog.sideEffectsEmergency,
                ))
            }
        }
        placeRedFlags(names)
        markUrgent(names)
        hideUnusedInvestigational()
        addProductsForNewTypes(newTypeIds)
    }

    /**
     * Adds the built-in products of a medication type that this database has not met before, on an
     * install that already has medications. A fresh install is seeded above and an existing one
     * would otherwise never see a product added after release.
     *
     * It is keyed to the type being new rather than to the product being absent, so a built-in
     * product the user has since deleted does not come back on every launch: the type row is
     * written the first time and is there from then on. Matched by name as well, so a restored
     * backup or a medication the user made by hand with the same name is not duplicated.
     */
    private suspend fun addProductsForNewTypes(newTypeIds: Set<String>) {
        if (newTypeIds.isEmpty()) return
        val meds = dao.medications()
        if (meds.isEmpty()) return
        val have = meds.map { it.name.lowercase() }.toSet()
        var order = meds.maxOf { it.sortOrder }
        Catalog.products.filter { it.typeId in newTypeIds && it.name.lowercase() !in have }.forEach { p ->
            val id = dao.insertMedication(MedicationEntity(name = p.name, typeId = p.typeId,
                visible = p.typeId !in Catalog.investigationalTypeIds && p.name !in Catalog.genericProductNames,
                isBuiltIn = true, sortOrder = ++order))
            p.dosesMg.forEachIndexed { j, mg ->
                dao.insertDosage(DosageEntity(medicationId = id, strengthMg = mg, colorHex = Catalog.colorForIndex(j), sortOrder = j))
            }
        }
    }

    /**
     * Moves the built-in red flags next to their anchors, once, on a catalogue that had them
     * appended to the end. See [Catalog.redFlagAfter] for why the position matters.
     *
     * It runs only while every flag still sits after every ordinary symptom, which is the state the
     * top-up above leaves and the state a fresh seed never produces, so it cannot repeat and cannot
     * undo a reordering the user has made afterwards. The one case it would disturb is a user who
     * has deliberately dragged all five flags to the bottom, and giving that person their order
     * back once is a smaller harm than leaving everyone else unable to find the symptom that
     * matters.
     */
    /**
     * Switches off a seeded investigational medication that the user has never logged a shot
     * with. Databases created before these were seeded hidden still carry Retatrutide enabled
     * beside the approved products, which reads as endorsement.
     *
     * A medication with shots against it is left alone: by then it is the user's record of what
     * they actually took, and hiding it would be the app overruling them about their own history.
     * Built-in only, so a medication the user created is never touched.
     */
    private suspend fun hideUnusedInvestigational() {
        // Also the bare molecule names. Both are "available but not advertised", and in both
        // cases an entry the user has actually injected is left visible -- hiding a medication
        // out from under someone's own history would be the app overruling a real decision.
        dao.medications()
            .filter {
                it.isBuiltIn && it.visible &&
                    (it.typeId in Catalog.investigationalTypeIds || it.name in Catalog.genericProductNames)
            }
            .forEach { if (dao.shotCountForMedication(it.id) == 0) dao.updateMedication(it.copy(visible = false)) }
    }

    /**
     * Moves any built-in red flag that is sitting past the end of the ordinary list to its place
     * beside the symptom it qualifies.
     *
     * Only stranded flags are touched. An earlier version bailed as soon as one flag was already
     * in position, on the theory that the whole list had then been dealt with -- which was true
     * exactly once. When two more flags were added later, every existing install appended them to
     * the end, the guard saw the original five sitting correctly and returned, and the new pair
     * stayed stranded below the fold: the very fault the repair was written to fix, reintroduced
     * for the symptoms added afterwards.
     *
     * A flag the user has deliberately moved is left where they put it, because it is no longer
     * past the end of the list.
     */
    /**
     * Raises the urgent flags on an install that upgraded through the migration, where the new
     * column defaulted to 0 for every row. Matched by seeded name, and only on built-in rows the
     * user has not renamed, so a symptom someone has relabelled is left alone rather than being
     * quietly re-tiered under a name that no longer matches what it says.
     */
    private suspend fun markUrgent(names: SeedNames) {
        val redFlagNames = Catalog.sideEffectsRedFlag.map { names.name("side_effect", it).lowercase() }.toSet()
        val urgentNames = Catalog.sideEffectsUrgent.map { names.name("side_effect", it).lowercase() }.toSet()
        val emergencyNames = Catalog.sideEffectsEmergency.map { names.name("side_effect", it).lowercase() }.toSet()
        val toRaise = dao.sideEffects().filter { e ->
            val n = e.name.lowercase()
            e.isBuiltIn && (
                (n in redFlagNames && !e.isRedFlag) ||
                    (n in urgentNames && !e.isUrgent) ||
                    (n in emergencyNames && !e.isEmergency)
                )
        }
        if (toRaise.isNotEmpty()) {
            dao.updateSideEffects(toRaise.map {
                val n = it.name.lowercase()
                it.copy(
                    isRedFlag = it.isRedFlag || n in redFlagNames || n in urgentNames || n in emergencyNames,
                    isUrgent = it.isUrgent || n in urgentNames || n in emergencyNames,
                    isEmergency = it.isEmergency || n in emergencyNames,
                )
            })
        }

        // And lower what the catalog no longer calls urgent. This repair only ever raised a
        // tier, so when low blood sugar was demoted on clinical advice every existing install
        // would have kept its warning triangle for good: a new judgement that reached only
        // people installing for the first time. Built-in rows only -- a user who has marked
        // their own symptom urgent has made a decision the app does not overrule.
        val toLower = dao.sideEffects().filter { e ->
            val n = e.name.lowercase()
            e.isBuiltIn && ((e.isUrgent && n !in urgentNames) || (e.isEmergency && n !in emergencyNames))
        }
        if (toLower.isEmpty()) return
        dao.updateSideEffects(toLower.map {
            it.copy(
                isUrgent = it.name.lowercase() in urgentNames,
                isEmergency = it.name.lowercase() in emergencyNames,
            )
        })
    }

    private suspend fun placeRedFlags(names: SeedNames) {
        val all = dao.sideEffects().sortedBy { it.sortOrder }
        val lastOrdinary = all.filterNot { it.isRedFlag }.maxOfOrNull { it.sortOrder } ?: return
        val stranded = all.filter { it.isRedFlag && it.isBuiltIn && it.sortOrder > lastOrdinary }
        if (stranded.isEmpty()) return

        val placed = all.filterNot { e -> stranded.any { it.id == e.id } }.toMutableList()
        val byName = stranded.associateBy { it.name.lowercase() }
        Catalog.redFlagAfter.forEach { (anchorKey, flagKey) ->
            val flag = byName[names.name("side_effect", flagKey).lowercase()] ?: return@forEach
            val anchorName = names.name("side_effect", anchorKey).lowercase()
            val at = placed.indexOfFirst { it.name.lowercase() == anchorName }
            if (at >= 0) placed.add(at + 1, flag) else placed.add(flag)
        }
        stranded.filterNot { f -> placed.any { it.id == f.id } }.forEach { placed.add(it) }
        dao.updateSideEffects(placed.mapIndexed { i, e -> e.copy(sortOrder = i) })
    }

    suspend fun types() = dao.types()
    suspend fun medications() = dao.medications()
    suspend fun medication(id: Long) = dao.medication(id)
    suspend fun dosages() = dao.dosages()
    suspend fun dosagesFor(medicationId: Long) = dao.dosagesFor(medicationId)
    suspend fun sites() = dao.sites()
    suspend fun sideEffects() = dao.sideEffects()

    suspend fun profiles(): List<PkProfile> = dao.types().map { it.toProfile() }

    suspend fun saveType(t: MedicationTypeEntity) = dao.upsertType(t)

    /** Creates or updates a medication together with its dose list in one transaction. */
    suspend fun saveMedication(m: MedicationEntity, doses: List<DosageEntity>): Long = db.withTransaction {
        val id = if (m.id == 0L) {
            dao.insertMedication(m.copy(sortOrder = (dao.medications().maxOfOrNull { it.sortOrder } ?: 0) + 1))
        } else {
            dao.updateMedication(m); m.id
        }
        val existing = dao.dosagesFor(id)
        val existingById = existing.associateBy { it.id }
        // Only keep rows in-place when both id and strengthMg match; removing rows whose strength
        // changed before inserting avoids UNIQUE(medicationId, strengthMg) collisions on swaps.
        val keepInPlaceIds = doses.mapNotNull { d ->
            val prev = existingById[d.id]
            if (d.id != 0L && prev != null && prev.strengthMg == d.strengthMg) d.id else null
        }.toSet()
        existing.filter { it.id !in keepInPlaceIds }.forEach { dao.deleteDosage(it) }
        doses.forEachIndexed { i, d ->
            if (d.id in keepInPlaceIds) {
                dao.updateDosage(d.copy(medicationId = id, sortOrder = i))
            } else {
                dao.insertDosage(d.copy(id = 0, medicationId = id, sortOrder = i))
            }
        }
        id
    }

    suspend fun setMedicationVisible(m: MedicationEntity, visible: Boolean): Boolean {
        if (!visible && m.visible && dao.visibleMedicationCount() <= 1) return false
        dao.updateMedication(m.copy(visible = visible))
        return true
    }

    suspend fun reorderMedications(ordered: List<MedicationEntity>) = db.withTransaction {
        ordered.forEachIndexed { i, m -> dao.updateMedication(m.copy(sortOrder = i)) }
    }

    /** Shots keep their snapshots; their medication link becomes null. */
    suspend fun deleteMedication(m: MedicationEntity): Boolean {
        if (m.visible && dao.visibleMedicationCount() <= 1) return false
        dao.deleteMedication(m); return true
    }

    suspend fun shotCountForMedication(id: Long) = dao.shotCountForMedication(id)
    suspend fun shotCountForDose(medicationId: Long, mg: Double) = dao.shotCountForDose(medicationId, mg)
    suspend fun shotCountForSite(id: Long) = dao.shotCountForSite(id)
    suspend fun dayCountForSideEffect(id: Long) = dao.dayCountForSideEffect(id)

    suspend fun addSite(name: String, colorHex: String?): Long =
        dao.insertSite(InjectionSiteEntity(name = name.trim(), colorHex = colorHex, region = "other",
            sortOrder = (dao.sites().maxOfOrNull { it.sortOrder } ?: 0) + 1))

    suspend fun updateSites(list: List<InjectionSiteEntity>) = dao.updateSites(list)
    suspend fun reorderSites(ordered: List<InjectionSiteEntity>) =
        dao.updateSites(ordered.mapIndexed { i, s -> s.copy(sortOrder = i) })
    suspend fun deleteSite(s: InjectionSiteEntity) = dao.deleteSite(s)

    suspend fun addSideEffect(name: String): Long =
        dao.insertSideEffect(SideEffectDefinitionEntity(name = name.trim(),
            sortOrder = (dao.sideEffects().maxOfOrNull { it.sortOrder } ?: 0) + 1))
    suspend fun updateSideEffects(list: List<SideEffectDefinitionEntity>) = dao.updateSideEffects(list)
    suspend fun reorderSideEffects(ordered: List<SideEffectDefinitionEntity>) =
        dao.updateSideEffects(ordered.mapIndexed { i, s -> s.copy(sortOrder = i) })
    suspend fun deleteSideEffect(s: SideEffectDefinitionEntity) = dao.deleteSideEffect(s)
}

/**
 * Maps a stored type to the model inputs. A type claiming "TWO_COMPARTMENT" without a complete set
 * of population PK parameters falls back to the Bateman model rather than failing, so a partially
 * written row (from a hand-edited backup, say) still produces a usable estimate.
 */
fun MedicationTypeEntity.toProfile(): PkProfile {
    val pop = if (pkStructure == PkStructure.TWO_COMPARTMENT.name) {
        val ka = popKaPerH; val cl = popClearanceLPerH; val q = popInterCompartmentalLPerH
        val vc = popCentralVolumeL; val vp = popPeripheralVolumeL; val ref = popReferenceWeightKg
        val clExp = popClearanceWeightExponent ?: 1.0
        val volExp = popVolumeWeightExponent ?: 1.0
        if (ka != null && cl != null && q != null && vc != null && vp != null && ref != null &&
            ka.isFinite() && ka > 0 && cl.isFinite() && cl > 0 && q.isFinite() && q > 0 &&
            vc.isFinite() && vc > 0 && vp.isFinite() && vp > 0 && ref.isFinite() && ref > 0 &&
            clExp.isFinite() && volExp.isFinite()
        ) {
            PopPkParameters(
                absorptionRatePerH = ka, clearanceLPerH = cl, interCompartmentalLPerH = q,
                centralVolumeL = vc, peripheralVolumeL = vp, referenceWeightKg = ref,
                clearanceWeightExponent = clExp,
                volumeWeightExponent = volExp,
            )
        } else null
    } else null
    val safeBioavailability = bioavailability.takeIf { it.isFinite() && it > 0.0 && it <= 1.0 } ?: 1.0
    val safeTmaxHours = tmaxHours.takeIf { it.isFinite() && it > 0.0 } ?: 24.0
    val safeHalfLifeHours = halfLifeHours.takeIf { it.isFinite() && it > 0.0 } ?: 120.0
    return PkProfile(
        typeId = id,
        bioavailability = safeBioavailability,
        tmaxHours = safeTmaxHours,
        halfLifeHours = safeHalfLifeHours,
        structure = if (pop != null) PkStructure.TWO_COMPARTMENT else PkStructure.BATEMAN,
        popPk = pop,
    )
}

fun MedicationTypeEntity.timePoints(): List<Int> =
    timePointsHours.split(',').mapNotNull { it.trim().toIntOrNull() }

class ShotRepository(private val db: JectionsDatabase) {
    private val dao = db.shotDao()
    val shots: Flow<List<ShotEntity>> = dao.observeAll()

    suspend fun all() = dao.all()
    suspend fun byId(id: Long) = dao.byId(id)
    suspend fun latestTaken() = dao.latestTaken()
    suspend fun earliestPlanned() = dao.earliestPlanned()

    suspend fun save(shot: ShotEntity): Long =
        if (shot.id == 0L) dao.insert(shot) else { dao.update(shot); shot.id }

    suspend fun delete(ids: List<Long>) {
        if (ids.isEmpty()) return
        db.withTransaction { ids.chunked(500).forEach { dao.deleteIds(it) } }
    }

    suspend fun markTaken(id: Long, nowMs: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()) =
        dao.markTaken(id, nowMs, zone.id)
}

/**
 * Vials in use and finished. There is no "remaining" to keep here: it is derived from the shots
 * assigned to each vial, in [app.jections.domain.Vials].
 */
class VialRepository(private val db: JectionsDatabase) {
    private val dao = db.vialDao()
    val vials: Flow<List<VialEntity>> = dao.observeAll()

    suspend fun all() = dao.all()
    suspend fun byId(id: Long) = dao.byId(id)

    suspend fun save(vial: VialEntity): Long =
        if (vial.id == 0L) dao.insert(vial) else { dao.update(vial); vial.id }

    /**
     * Deletes a vial. Shots drawn from it keep their own snapshotted concentration, so the volume
     * each one took is still known; they simply stop belonging to a vial.
     */
    suspend fun delete(vial: VialEntity) = dao.delete(vial)
}

/** A day with its side effects, as edited in the day editor. */
data class DayEntry(val record: DayRecordEntity, val sideEffects: List<DaySideEffectEntity>) {
    val isEmpty: Boolean
        get() = record.notes.isBlank() && record.caloriesKcal == null && record.proteinG == null &&
            record.carbsG == null && record.fatG == null && record.fiberG == null &&
            record.waterMl == null && record.weightKg == null && sideEffects.isEmpty()
}

class DayRepository(private val db: JectionsDatabase) {
    private val dao = db.dayDao()
    val records: Flow<List<DayRecordEntity>> = dao.observeRecords()
    val sideEffects: Flow<List<DaySideEffectEntity>> = dao.observeSideEffects()

    suspend fun records() = dao.records()
    suspend fun sideEffects() = dao.sideEffects()

    /** The most recent recorded weight, which is what the population models are scaled by. */
    suspend fun latestWeightKg(): Double? =
        dao.records().filter { it.weightKg != null }.maxByOrNull { it.date }?.weightKg

    suspend fun day(date: LocalDate): DayEntry {
        val key = date.toString()
        val rec = dao.record(key) ?: DayRecordEntity(date = key, updatedAtEpochMs = 0)
        return DayEntry(rec, dao.sideEffectsFor(key))
    }

    /** Saves a day; a day with nothing in it is deleted so empty days never linger as records. */
    suspend fun save(entry: DayEntry, nowMs: Long = System.currentTimeMillis()) {
        if (entry.isEmpty) {
            dao.deleteRecords(listOf(entry.record.date))
        } else {
            dao.saveDay(entry.record.copy(updatedAtEpochMs = nowMs), entry.sideEffects.map { it.copy(id = 0, date = entry.record.date) })
        }
    }

    /** Sets only the weight of a day, keeping its other fields. */
    suspend fun setWeight(date: LocalDate, kg: Double?, nowMs: Long = System.currentTimeMillis()) {
        val d = day(date)
        save(d.copy(record = d.record.copy(weightKg = kg)), nowMs)
    }

    suspend fun deleteDays(dates: List<String>) {
        if (dates.isEmpty()) return
        db.withTransaction { dates.chunked(500).forEach { dao.deleteRecords(it) } }
    }

    suspend fun deleteSideEffectIds(ids: List<Long>) {
        if (ids.isEmpty()) return
        db.withTransaction { ids.chunked(500).forEach { dao.deleteSideEffectIds(it) } }
    }

    /**
     * Imported values fill only fields that are empty for that day, so a manual entry always wins
     * over an imported one. Returns the number of days changed.
     */
    suspend fun mergeImported(values: Map<LocalDate, ImportedDay>, nowMs: Long): Int = db.withTransaction {
        var changed = 0
        values.forEach { (date, v) ->
            val d = day(date)
            val r = d.record
            val merged = r.copy(
                caloriesKcal = r.caloriesKcal ?: v.caloriesKcal,
                proteinG = r.proteinG ?: v.proteinG,
                carbsG = r.carbsG ?: v.carbsG,
                fatG = r.fatG ?: v.fatG,
                fiberG = r.fiberG ?: v.fiberG,
                waterMl = r.waterMl ?: v.waterMl,
                weightKg = r.weightKg ?: v.weightKg,
            )
            if (merged != r) { save(d.copy(record = merged), nowMs); changed++ }
        }
        changed
    }
}

data class ImportedDay(
    val caloriesKcal: Double? = null,
    val proteinG: Double? = null,
    val carbsG: Double? = null,
    val fatG: Double? = null,
    val fiberG: Double? = null,
    val waterMl: Double? = null,
    val weightKg: Double? = null,
)

