package app.jections.ui

import androidx.test.core.app.ApplicationProvider
import app.jections.AppContainer
import app.jections.SeedStrings
import app.jections.JectionsApp
import app.jections.data.ReminderSettings
import app.jections.data.UserSettings
import app.jections.data.db.ShotEntity
import app.jections.data.db.VialEntity
import app.jections.domain.ValidationError
import app.jections.ui.screens.shots.ShotEditViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.LocalTime

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ShotEditViewModelTest {

    private lateinit var app: JectionsApp
    private lateinit var container: AppContainer

    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        app = ApplicationProvider.getApplicationContext()
        container = app.container
        container.catalog.ensureSeeded(SeedStrings.names(app))
        container.shots.delete(container.shots.all().map { it.id })
        container.settings.replaceAll(UserSettings(), ReminderSettings())
        withTimeout(5_000) {
            container.data.first {
                it.medications.isNotEmpty() && it.settings.preferredMedicationId == null && it.shots.isEmpty()
            }
        }
        Unit
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `init with initialDate pre-fills the chosen date`() = runBlocking {
        val chosen = LocalDate.now().minusDays(3)
        val vm = ShotEditViewModel(container)
        vm.init(shotId = null, planned = false, copyFrom = null, initialDate = chosen)

        val form = withTimeout(5_000) { vm.form.first { it.loaded } }
        assertEquals(chosen, form.date)
        assertTrue(form.wasTaken)
        assertFalse(form.saving)
        assertFalse(form.saved)
    }

    @Test
    fun `init applies preferred medication and dose when no prior shots exist`() = runBlocking {
        val ozempic = container.catalog.medications().first { it.name == "Ozempic" }
        container.settings.update { it.copy(preferredMedicationId = ozempic.id, preferredDoseMg = 1.0) }
        withTimeout(5_000) {
            container.data.first {
                it.settings.preferredMedicationId == ozempic.id && it.settings.preferredDoseMg == 1.0
            }
        }

        val vm = ShotEditViewModel(container)
        vm.init(shotId = null, planned = false, copyFrom = null)

        val form = withTimeout(5_000) { vm.form.first { it.loaded } }
        assertEquals(ozempic.id, form.medicationId)
        assertEquals(1.0, form.presetMg!!, 0.0005)
        assertEquals("", form.customMg)
    }

    @Test
    fun `save rejects future taken shots and keeps saving false`() = runBlocking {
        val vm = ShotEditViewModel(container)
        vm.init(shotId = null, planned = false, copyFrom = null)
        withTimeout(5_000) { vm.form.first { it.loaded } }

        vm.update { it.copy(date = LocalDate.now().plusDays(2), wasTaken = true) }
        vm.save()

        val form = vm.form.value
        assertEquals(ValidationError.TAKEN_IN_FUTURE, form.errors["time"])
        assertFalse(form.saving)
        assertFalse(form.saved)
        assertTrue(container.shots.all().isEmpty())
    }

    @Test
    fun `save rejects invalid doses`() = runBlocking {
        val vm = ShotEditViewModel(container)
        vm.init(shotId = null, planned = false, copyFrom = null)
        withTimeout(5_000) { vm.form.first { it.loaded } }

        vm.update { it.copy(presetMg = null, customMg = "0") }
        vm.save()
        assertEquals(ValidationError.DOSE_NOT_POSITIVE, vm.form.value.errors["dose"])
        assertFalse(vm.form.value.saving)
        assertFalse(vm.form.value.saved)

        vm.update { it.copy(presetMg = null, customMg = "1500") }
        vm.save()
        assertEquals(ValidationError.DOSE_TOO_LARGE, vm.form.value.errors["dose"])
        assertFalse(vm.form.value.saving)
        assertFalse(vm.form.value.saved)

        vm.update { it.copy(presetMg = null, customMg = "") }
        vm.save()
        assertEquals(ValidationError.NUMBER_INVALID, vm.form.value.errors["dose"])
        assertFalse(vm.form.value.saving)
        assertFalse(vm.form.value.saved)

        assertTrue(container.shots.all().isEmpty())
    }

    @Test
    fun `save persists a valid shot and marks the form saved`() = runBlocking {
        val chosen = LocalDate.now().minusDays(1)
        val vm = ShotEditViewModel(container)
        vm.init(shotId = null, planned = false, copyFrom = null, initialDate = chosen)
        withTimeout(5_000) { vm.form.first { it.loaded } }

        vm.update { it.copy(time = LocalTime.of(9, 30), notes = "  easy shot  ", painLevel = 2) }
        vm.save()

        val form = withTimeout(5_000) { vm.form.first { it.saved } }
        assertTrue(form.saved)
        assertTrue(form.errors.isEmpty())

        val savedShots = container.shots.all()
        assertEquals(1, savedShots.size)
        val shot = savedShots.single()
        assertEquals("easy shot", shot.notes)
        assertEquals(2, shot.painLevel)
        assertTrue(shot.wasTaken)
        assertEquals(form.doseMg!!, shot.dosageStrengthMg, 0.0005)
    }

    @Test
    fun `rapid double-tap on save inserts only one shot`() = runBlocking {
        val vm = ShotEditViewModel(container)
        vm.init(shotId = null, planned = false, copyFrom = null, initialDate = LocalDate.now().minusDays(1))
        withTimeout(5_000) { vm.form.first { it.loaded } }

        vm.save()
        assertTrue(vm.form.value.saving)
        vm.save()
        vm.save()

        withTimeout(5_000) { vm.form.first { it.saved } }
        assertEquals(1, container.shots.all().size)
    }

    @Test
    fun `plan a future shot with no prior shot defaults to now not plus a week`() = runBlocking {
        val vm = ShotEditViewModel(container)
        vm.init(shotId = null, planned = true, copyFrom = null)
        val form = withTimeout(5_000) { vm.form.first { it.loaded } }
        assertEquals(LocalDate.now(), form.date)
        assertFalse(form.wasTaken)
    }

    @Test
    fun `planDefaultMs extrapolates only when there is history`() {
        val now = 1_000_000_000_000L
        val day = 86_400_000L
        assertEquals(now, ShotEditViewModel.planDefaultMs(null, false, 7, now))
        assertEquals(now + 7 * day, ShotEditViewModel.planDefaultMs(null, true, 7, now))
        assertEquals(now + 2 * day, ShotEditViewModel.planDefaultMs(now + 2 * day, true, 7, now))
        assertEquals(now + 7 * day, ShotEditViewModel.planDefaultMs(now - day, true, 7, now))
    }

    @Test
    fun `marking a future planned shot taken moves it to now`() = runBlocking {
        val vm = ShotEditViewModel(container)
        vm.init(shotId = null, planned = true, copyFrom = null)
        withTimeout(5_000) { vm.form.first { it.loaded } }
        vm.update { it.copy(date = LocalDate.now().plusDays(5)) }
        vm.setTaken(true)
        val form = vm.form.value
        assertTrue(form.wasTaken)
        assertEquals(LocalDate.now(), form.date)
        vm.save()
        assertTrue(vm.form.value.errors.isEmpty())
    }

    @Test
    fun `editing a shot preserves its snapshotted concentration and logged timezone`() = runBlocking {
        val med = container.catalog.medications().first { it.name == "Zepbound" }
        val vialId = container.vials.save(VialEntity(
            label = "Vial 1", medicationId = med.id, medicationName = med.name,
            concentrationMgPerMl = 5.0, totalVolumeMl = 2.0,
            openedAtEpochMs = System.currentTimeMillis() - 86_400_000L,
            createdAtEpochMs = 1, updatedAtEpochMs = 1,
        ))
        val shotId = container.shots.save(ShotEntity(
            occurredAtEpochMs = System.currentTimeMillis() - 3_600_000L, zoneId = "Pacific/Honolulu",
            wasTaken = true, medicationId = med.id, medicationName = med.name, typeId = med.typeId,
            dosageStrengthMg = 2.5, dosageColorHex = "#2BA59B", injectionSiteId = null, siteName = null,
            painLevel = 1, notes = "initial", vialId = vialId, concentrationMgPerMl = 5.0,
            createdAtEpochMs = 1, updatedAtEpochMs = 1,
        ))
        // User later corrects the vial's concentration to 10 mg/mL.
        val updatedVial = container.vials.byId(vialId)!!.copy(concentrationMgPerMl = 10.0)
        container.vials.save(updatedVial)
        withTimeout(5_000) {
            container.data.first { it.vialsById[vialId]?.concentrationMgPerMl == 10.0 }
        }

        val vm = ShotEditViewModel(container)
        vm.init(shotId = shotId, planned = false, copyFrom = null)
        withTimeout(5_000) { vm.form.first { it.loaded } }
        vm.update { it.copy(notes = "edited note") }
        vm.save()
        withTimeout(5_000) { vm.form.first { it.saved } }

        val saved = container.shots.byId(shotId)!!
        assertEquals("edited note", saved.notes)
        assertEquals(5.0, saved.concentrationMgPerMl!!, 1e-12)
        assertEquals("Pacific/Honolulu", saved.zoneId)
    }

    @Test
    fun `switching medication clears or updates the preselected vial`() = runBlocking {
        val zep = container.catalog.medications().first { it.name == "Zepbound" }
        val weg = container.catalog.medications().first { it.name == "Wegovy" }
        val zepVialId = container.vials.save(VialEntity(
            label = "Zep vial", medicationId = zep.id, medicationName = zep.name,
            concentrationMgPerMl = 5.0, totalVolumeMl = 2.0,
            openedAtEpochMs = System.currentTimeMillis() - 86_400_000L,
            createdAtEpochMs = 1, updatedAtEpochMs = 1,
        ))
        container.settings.update { it.copy(preferredMedicationId = zep.id) }
        withTimeout(5_000) {
            container.data.first { it.vialsById[zepVialId] != null && it.settings.preferredMedicationId == zep.id }
        }

        val vm = ShotEditViewModel(container)
        vm.init(shotId = null, planned = false, copyFrom = null)
        val initial = withTimeout(5_000) { vm.form.first { it.loaded } }
        assertEquals(zepVialId, initial.vialId)

        vm.selectMedication(weg.id)
        assertEquals(null, vm.form.value.vialId)
    }
}
