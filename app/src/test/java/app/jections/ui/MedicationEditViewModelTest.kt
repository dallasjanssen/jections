package app.jections.ui

import androidx.test.core.app.ApplicationProvider
import app.jections.AppContainer
import app.jections.SeedStrings
import app.jections.JectionsApp
import app.jections.data.Catalog
import app.jections.domain.ValidationError
import app.jections.ui.screens.settings.MedicationEditViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class MedicationEditViewModelTest {

    private lateinit var app: JectionsApp
    private lateinit var container: AppContainer

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        app = ApplicationProvider.getApplicationContext()
        container = app.container
        runBlocking {
            container.catalog.ensureSeeded(SeedStrings.names(app))
        }
    }

    @After
    fun tearDown() {
        app.appScope.cancel()
        container.db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun `editing an existing medication preserves its sortOrder`() = runBlocking {
        val existing = container.catalog.medications().first { it.sortOrder > 0 }
        val vm = MedicationEditViewModel(container)
        vm.init(existing.id)
        val loaded = withTimeout(5_000) { vm.form.first { it.loaded } }
        assertEquals(existing.sortOrder, loaded.sortOrder)

        vm.update { it.copy(note = "Updated note") }
        vm.save()
        withTimeout(5_000) { vm.form.first { it.saved } }

        val reloaded = container.catalog.medication(existing.id)
        assertNotNull(reloaded)
        assertEquals(existing.sortOrder, reloaded!!.sortOrder)
        assertEquals("Updated note", reloaded.note)
    }

    @Test
    fun `blank and duplicate medication names fail validation`() = runBlocking {
        val existingName = container.catalog.medications().first().name
        val vm = MedicationEditViewModel(container)
        vm.init(null)
        withTimeout(5_000) { vm.form.first { it.loaded } }

        vm.update { it.copy(name = "   ") }
        vm.save()
        assertEquals(ValidationError.NAME_BLANK, vm.form.value.errors["name"])
        assertFalse(vm.form.value.saving)
        assertFalse(vm.form.value.saved)

        vm.update { it.copy(name = existingName.lowercase()) }
        vm.save()
        assertEquals(ValidationError.NAME_DUPLICATE, vm.form.value.errors["name"])
        assertFalse(vm.form.value.saving)
        assertFalse(vm.form.value.saved)
    }

    @Test
    fun `adding, recoloring and removing doses persists on save`() = runBlocking {
        val vm = MedicationEditViewModel(container)
        vm.init(null)
        withTimeout(5_000) { vm.form.first { it.loaded } }

        vm.update { it.copy(name = "  Custom Med  ", typeId = Catalog.SEMAGLUTIDE, note = "  Weekly  ") }
        vm.addDose(1.5, "#112233")
        vm.addDose(3.0, "#445566")

        val firstDose = vm.form.value.doses.first { it.strengthMg == 1.5 }
        val secondDose = vm.form.value.doses.first { it.strengthMg == 3.0 }
        vm.setDoseColor(firstDose, "#AABBCC")
        vm.removeDose(secondDose)

        assertEquals(1, vm.form.value.doses.size)
        assertEquals(1.5, vm.form.value.doses.first().strengthMg, 0.0001)
        assertEquals("#AABBCC", vm.form.value.doses.first().colorHex)

        vm.save()
        withTimeout(5_000) { vm.form.first { it.saved } }

        val created = container.catalog.medications().first { it.name == "Custom Med" }
        assertEquals(Catalog.SEMAGLUTIDE, created.typeId)
        assertEquals("Weekly", created.note)
        val savedDoses = container.catalog.dosagesFor(created.id)
        assertEquals(1, savedDoses.size)
        assertEquals(1.5, savedDoses.first().strengthMg, 0.0001)
        assertEquals("#AABBCC", savedDoses.first().colorHex)
    }

    @Test
    fun `editing existing doses updates color and removes deleted doses`() = runBlocking {
        val existing = container.catalog.medications().first { it.name == "Zepbound" }
        val originalDoses = container.catalog.dosagesFor(existing.id)
        assertTrue(originalDoses.size >= 2)

        val vm = MedicationEditViewModel(container)
        vm.init(existing.id)
        withTimeout(5_000) { vm.form.first { it.loaded } }

        val toRecolor = vm.form.value.doses.first()
        val toRemove = vm.form.value.doses[1]
        vm.setDoseColor(toRecolor, "#FF00AA")
        vm.removeDose(toRemove)
        vm.addDose(20.0, "#00FFAA")

        vm.save()
        withTimeout(5_000) { vm.form.first { it.saved } }

        val savedDoses = container.catalog.dosagesFor(existing.id)
        assertEquals(originalDoses.size, savedDoses.size)
        assertEquals("#FF00AA", savedDoses.first { it.strengthMg == toRecolor.strengthMg }.colorHex)
        assertFalse(savedDoses.any { it.strengthMg == toRemove.strengthMg })
        assertEquals("#00FFAA", savedDoses.first { it.strengthMg == 20.0 }.colorHex)
    }
}
