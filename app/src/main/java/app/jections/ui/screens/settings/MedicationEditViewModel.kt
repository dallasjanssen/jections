package app.jections.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.jections.AppContainer
import app.jections.JectionsApp
import app.jections.data.Catalog
import app.jections.data.db.DosageEntity
import app.jections.data.db.MedicationEntity
import app.jections.data.db.MedicationTypeEntity
import app.jections.domain.ValidationError
import app.jections.domain.Validators
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MedicationForm(
    val loaded: Boolean = false,
    val id: Long = 0,
    val name: String = "",
    val typeId: String = Catalog.TIRZEPATIDE,
    val note: String = "",
    val visible: Boolean = true,
    val isBuiltIn: Boolean = false,
    val sortOrder: Int = 0,
    val doses: List<DosageEntity> = emptyList(),
    val types: List<MedicationTypeEntity> = emptyList(),
    /** Scales the pharmacokinetic summary, so the editor quotes the same figures as the charts. */
    val latestWeightKg: Double? = null,
    val otherNames: List<String> = emptyList(),
    val errors: Map<String, ValidationError> = emptyMap(),
    val failedSaves: Int = 0,
    val saving: Boolean = false,
    val saved: Boolean = false,
) {
    /** Changing the type of a product with history would silently change past level estimates. */
    val canChangeType: Boolean get() = !isBuiltIn
}

class MedicationEditViewModel(private val c: AppContainer) : ViewModel() {
    private val _form = MutableStateFlow(MedicationForm())
    val form: StateFlow<MedicationForm> = _form.asStateFlow()
    private var initialized = false

    fun init(medicationId: Long?) {
        if (initialized) return
        initialized = true
        viewModelScope.launch {
            val types = c.catalog.types().sortedBy { it.name }
            val all = c.catalog.medications()
            val existing = medicationId?.let { id -> all.firstOrNull { it.id == id } }
            _form.value = MedicationForm(
                loaded = true,
                id = existing?.id ?: 0,
                name = existing?.name.orEmpty(),
                typeId = existing?.typeId ?: Catalog.TIRZEPATIDE,
                note = existing?.note.orEmpty(),
                visible = existing?.visible ?: true,
                isBuiltIn = existing?.isBuiltIn ?: false,
                sortOrder = existing?.sortOrder ?: 0,
                doses = existing?.let { c.catalog.dosagesFor(it.id) }.orEmpty(),
                types = types,
                latestWeightKg = c.days.latestWeightKg(),
                otherNames = all.filter { it.id != existing?.id }.map { it.name },
            )
        }
    }

    fun update(transform: (MedicationForm) -> MedicationForm) = _form.update { transform(it).copy(errors = emptyMap()) }

    fun addDose(mg: Double, colorHex: String) = _form.update { f ->
        f.copy(doses = f.doses + DosageEntity(medicationId = f.id, strengthMg = mg, colorHex = colorHex))
    }

    fun setDoseColor(dose: DosageEntity, colorHex: String) = _form.update { f ->
        f.copy(doses = f.doses.map { if (sameDose(it, dose)) it.copy(colorHex = colorHex) else it })
    }

    fun removeDose(dose: DosageEntity) = _form.update { f ->
        f.copy(doses = f.doses.filterNot { sameDose(it, dose) })
    }

    private fun sameDose(a: DosageEntity, b: DosageEntity) =
        if (a.id != 0L || b.id != 0L) a.id == b.id else kotlin.math.abs(a.strengthMg - b.strengthMg) < 0.0005

    suspend fun shotCountForDose(mg: Double): Int {
        val id = _form.value.id
        return if (id == 0L) 0 else c.catalog.shotCountForDose(id, mg)
    }

    fun save() {
        val f = _form.value
        if (f.saving) return
        Validators.name(f.name, f.otherNames)?.let { e ->
            _form.update { it.copy(errors = mapOf("name" to e), failedSaves = it.failedSaves + 1) }
            return
        }
        _form.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                c.catalog.saveMedication(
                    MedicationEntity(
                        id = f.id,
                        name = f.name.trim(),
                        typeId = f.typeId,
                        visible = f.visible,
                        isBuiltIn = f.isBuiltIn,
                        note = f.note.trim(),
                        sortOrder = f.sortOrder,
                    ),
                    f.doses,
                )
                _form.update { it.copy(saved = true) }
            } catch (t: Throwable) {
                _form.update { it.copy(saving = false) }
                throw t
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                MedicationEditViewModel((this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as JectionsApp).container)
            }
        }
    }
}
