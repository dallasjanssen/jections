package app.jections.ui.screens.shots

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.jections.AppContainer
import app.jections.JectionsApp
import app.jections.core.TrackerData
import app.jections.data.Catalog
import app.jections.data.db.ShotEntity
import app.jections.domain.ValidationError
import app.jections.domain.Validators
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class ShotForm(
    val loaded: Boolean = false,
    val id: Long = 0,
    val date: LocalDate = LocalDate.now(),
    val time: LocalTime = LocalTime.now().truncatedTo(ChronoUnit.MINUTES),
    val wasTaken: Boolean = true,
    val medicationId: Long? = null,
    /** Selected preset dose, or null when entering a custom dose. */
    val presetMg: Double? = null,
    val customMg: String = "",
    val siteId: Long? = null,
    val recommendedSiteId: Long? = null,
    /** Vial the dose is drawn from, when the user says. */
    val vialId: Long? = null,
    val painLevel: Int? = null,
    val notes: String = "",
    val createdAt: Long = 0,
    /** Values kept from the original row when editing a shot whose medication was deleted. */
    val originalMedicationName: String? = null,
    val originalTypeId: String? = null,
    val originalColor: String? = null,
    val originalSiteName: String? = null,
    val originalVialId: Long? = null,
    val originalConcentrationMgPerMl: Double? = null,
    val originalZoneId: String? = null,
    val errors: Map<String, ValidationError> = emptyMap(),
    /** Counts refused saves, so the screen can bring the first error into view each time. */
    val failedSaves: Int = 0,
    val saving: Boolean = false,
    val saved: Boolean = false,
) {
    val doseMg: Double? get() = presetMg ?: Validators.parseDecimal(customMg)
}

class ShotEditViewModel(private val c: AppContainer) : ViewModel() {
    private val _form = MutableStateFlow(ShotForm())
    val form: StateFlow<ShotForm> = _form.asStateFlow()
    var data: TrackerData? = null
        private set

    private var initialized = false

    fun init(shotId: Long?, planned: Boolean, copyFrom: Long?, initialDate: LocalDate? = null) {
        if (initialized) return
        initialized = true
        viewModelScope.launch {
            val d = c.data.first()
            data = d
            val zone = ZoneId.systemDefault()
            val nowMs = System.currentTimeMillis()
            val recommended = d.recommendedSiteId()
            val existing = (shotId ?: copyFrom)?.let { c.shots.byId(it) }
            _form.value = when {
                existing != null && shotId != null -> {
                    val shotZone = runCatching { ZoneId.of(existing.zoneId) }.getOrDefault(zone)
                    val zdt = Instant.ofEpochMilli(existing.occurredAtEpochMs).atZone(shotZone)
                    val preset = existing.medicationId?.let { mid ->
                        d.dosesFor(mid).firstOrNull { kotlin.math.abs(it.strengthMg - existing.dosageStrengthMg) < 0.0005 }?.strengthMg
                    }
                    ShotForm(
                        loaded = true, id = existing.id, date = zdt.toLocalDate(), time = zdt.toLocalTime().truncatedTo(ChronoUnit.MINUTES),
                        wasTaken = existing.wasTaken, medicationId = existing.medicationId,
                        presetMg = preset, customMg = if (preset == null) plain(existing.dosageStrengthMg) else "",
                        siteId = existing.injectionSiteId, recommendedSiteId = recommended, painLevel = existing.painLevel,
                        notes = existing.notes, createdAt = existing.createdAtEpochMs,
                        originalMedicationName = existing.medicationName, originalTypeId = existing.typeId,
                        originalColor = existing.dosageColorHex, originalSiteName = existing.siteName.takeIf { existing.injectionSiteId == null },
                        originalVialId = existing.vialId, originalConcentrationMgPerMl = existing.concentrationMgPerMl,
                        originalZoneId = shotZone.id,
                        vialId = existing.vialId,
                    )
                }
                else -> {
                    val med = existing?.medicationId?.let { d.medicationsById[it] } ?: d.defaultMedication()
                    val lastDose = existing?.dosageStrengthMg
                        ?: d.taken.lastOrNull { it.medicationId == med?.id }?.dosageStrengthMg
                        ?: d.settings.preferredDoseMg.takeIf { med != null && med.id == d.settings.preferredMedicationId }
                    val doses = med?.let { d.dosesFor(it.id) }.orEmpty()
                    val preset = doses.firstOrNull { lastDose != null && kotlin.math.abs(it.strengthMg - lastDose) < 0.0005 }?.strengthMg
                        ?: if (lastDose == null) doses.firstOrNull()?.strengthMg else null
                    val dueMs = if (planned) planDefaultMs(d.nextShot(nowMs)?.dueAtEpochMs, d.taken.isNotEmpty(), d.settings.daysBetweenShots, nowMs) else nowMs
                    val zdt = Instant.ofEpochMilli(dueMs).atZone(zone)
                    ShotForm(
                        loaded = true, date = initialDate ?: zdt.toLocalDate(), time = zdt.toLocalTime().truncatedTo(ChronoUnit.MINUTES),
                        wasTaken = !planned, medicationId = med?.id, presetMg = preset,
                        customMg = if (preset == null && lastDose != null) plain(lastDose) else "",
                        siteId = if (planned) null else recommended, recommendedSiteId = recommended,
                        // Preselected for a shot being taken now, where the vial is in hand. A
                        // planned shot is for a future date, by which time the vial suggested
                        // today may be finished or past its discard date, so it is left unset
                        // rather than recording a guess as fact.
                        vialId = if (planned) null else d.suggestedVial(med?.id)?.vial?.id,
                    )
                }
            }
        }
    }

    fun update(transform: (ShotForm) -> ShotForm) = _form.update { transform(it).copy(errors = emptyMap()) }

    /**
     * Switches between taken and planned. A planned shot marked taken stops being in the future:
     * its date and time move to now, matching "Mark taken" elsewhere in the app.
     */
    fun setTaken(taken: Boolean, nowMs: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()) = update { f ->
        val shotZone = f.originalZoneId?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: zone
        val atMs = f.date.atTime(f.time).atZone(shotZone).toInstant().toEpochMilli()
        if (taken && !f.wasTaken && atMs > nowMs) {
            val z = Instant.ofEpochMilli(nowMs).atZone(zone)
            f.copy(wasTaken = true, date = z.toLocalDate(), time = z.toLocalTime().truncatedTo(ChronoUnit.MINUTES), originalZoneId = zone.id)
        } else f.copy(wasTaken = taken)
    }

    fun selectMedication(id: Long) {
        val doses = data?.dosesFor(id).orEmpty()
        update { f ->
            val keep = doses.firstOrNull { d -> f.doseMg?.let { kotlin.math.abs(d.strengthMg - it) < 0.0005 } == true }
            val nextVialId = if (f.wasTaken) data?.suggestedVial(id)?.vial?.id else null
            f.copy(
                medicationId = id,
                presetMg = keep?.strengthMg ?: doses.firstOrNull()?.strengthMg,
                customMg = if (keep == null && doses.isEmpty()) f.customMg else "",
                vialId = nextVialId,
            )
        }
    }

    fun setVial(id: Long?) = update { it.copy(vialId = id) }

    fun save() {
        val f = _form.value
        if (f.saving || f.saved) return
        val d = data ?: return
        val zone = f.originalZoneId?.takeIf { f.id != 0L }?.let { runCatching { ZoneId.of(it) }.getOrNull() }
            ?: ZoneId.systemDefault()
        val atMs = f.date.atTime(f.time).atZone(zone).toInstant().toEpochMilli()
        val errors = buildMap {
            Validators.dose(f.doseMg)?.let { put("dose", it) }
            Validators.note(f.notes)?.let { put("notes", it) }
            Validators.pain(f.painLevel)?.let { put("pain", it) }
            Validators.shotTime(atMs, f.wasTaken, System.currentTimeMillis())?.let { put("time", it) }
            if (f.siteId != null && d.sitesById[f.siteId] == null) put("site", ValidationError.SITE_MISSING)
        }
        if (errors.isNotEmpty()) {
            _form.update { it.copy(errors = errors, failedSaves = it.failedSaves + 1, saving = false) }
            return
        }
        val med = f.medicationId?.let { d.medicationsById[it] }
        val mg = f.doseMg!!
        val color = med?.let { m -> d.dosesFor(m.id).firstOrNull { kotlin.math.abs(it.strengthMg - mg) < 0.0005 }?.colorHex }
            ?: f.originalColor?.takeIf { med == null }
            ?: Catalog.colorForIndex(med?.let { d.dosesFor(it.id).size } ?: 0)
        val site = f.siteId?.let { d.sitesById[it] }
        val medName = med?.name ?: f.originalMedicationName ?: ""
        if (medName.isBlank()) {
            _form.update { it.copy(errors = mapOf("medication" to ValidationError.NAME_BLANK), failedSaves = it.failedSaves + 1, saving = false) }
            return
        }
        _form.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                // Re-resolve foreign keys against live DB so a vial, medication or site deleted
                // while the form was open cannot leave a dangling reference.
                val liveMed = med?.id?.let { c.catalog.medication(it) }
                val liveSite = site?.id?.let { id -> c.catalog.sites().firstOrNull { it.id == id } }
                val liveVial = f.vialId?.let { c.vials.byId(it) }
                // Preserve the snapshotted concentration when editing an existing shot whose vial
                // selection did not change; only re-snapshot when a different vial is chosen.
                val concentration = if (f.id != 0L && f.vialId == f.originalVialId) {
                    f.originalConcentrationMgPerMl ?: liveVial?.concentrationMgPerMl
                } else {
                    liveVial?.concentrationMgPerMl
                }
                val now = System.currentTimeMillis()
                val shot = ShotEntity(
                    id = f.id, occurredAtEpochMs = atMs, zoneId = zone.id, wasTaken = f.wasTaken,
                    medicationId = liveMed?.id, medicationName = liveMed?.name ?: medName,
                    typeId = liveMed?.typeId ?: med?.typeId ?: f.originalTypeId ?: Catalog.CUSTOM,
                    dosageStrengthMg = mg, dosageColorHex = color,
                    injectionSiteId = liveSite?.id, siteName = liveSite?.name ?: site?.name ?: f.originalSiteName.takeIf { f.siteId == null && f.id != 0L },
                    painLevel = if (f.wasTaken) f.painLevel else null, notes = f.notes.trim(),
                    vialId = liveVial?.id,
                    concentrationMgPerMl = concentration,
                    createdAtEpochMs = if (f.id == 0L) now else f.createdAt, updatedAtEpochMs = now,
                )
                c.shots.save(shot)
                _form.update { it.copy(saved = true) }
            } catch (t: Throwable) {
                _form.update { it.copy(saving = false) }
                throw t
            }
        }
    }

    fun delete() {
        val f = _form.value
        if (f.saving || f.saved || f.id == 0L) return
        val id = f.id
        _form.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                c.shots.delete(listOf(id))
                _form.update { it.copy(saved = true) }
            } catch (t: Throwable) {
                _form.update { it.copy(saving = false) }
                throw t
            }
        }
    }

    companion object {
        /**
         * Default time for a new planned shot: the predicted next shot if it is still ahead,
         * otherwise one interval from now when the user has history, otherwise now (no prior shot
         * means no cadence to extrapolate).
         */
        fun planDefaultMs(predictedDueMs: Long?, hasTakenShot: Boolean, daysBetween: Int, nowMs: Long): Long =
            predictedDueMs?.takeIf { it > nowMs }
                ?: if (hasTakenShot) nowMs + daysBetween * 86_400_000L else nowMs

        fun plain(v: Double) = String.format(java.util.Locale.ROOT, "%.3f", v).trimEnd('0').trimEnd('.')

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ShotEditViewModel((this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as JectionsApp).container)
            }
        }
    }
}
