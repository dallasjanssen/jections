package app.jections.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import app.jections.SeedStrings
import app.jections.JectionsApp
import app.jections.data.ReminderSettings
import app.jections.data.UserSettings
import app.jections.data.db.ShotEntity
import app.jections.domain.WeightUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class MainViewModelTest {

    private lateinit var app: JectionsApp
    private lateinit var store: ViewModelStore
    private lateinit var vm: MainViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Default)
        app = ApplicationProvider.getApplicationContext()
        runBlocking {
            app.appScope.coroutineContext[Job]?.cancelAndJoin()
            app.container.db.wipeDao().wipeAll()
            app.container.settings.replaceAll(UserSettings(), ReminderSettings())
        }
        store = ViewModelStore()
        vm = ViewModelProvider(
            store,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = MainViewModel(app.container) as T
            },
        )[MainViewModel::class.java]
    }

    @After
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
        app.container.db.close()
    }

    @Test
    fun `checkMilestone fires once per 5 percent milestone`() = runBlocking {
        val today = LocalDate.now()
        app.container.settings.update { it.copy(confetti = true) }
        app.container.days.setWeight(today.minusDays(14), 100.0)
        app.container.days.setWeight(today.minusDays(7), 94.5) // 5.5% loss -> step 1

        vm.checkMilestone()
        assertTrue(vm.celebrate.value)
        assertEquals(1, app.container.settings.current().celebratedMilestone)

        // Same milestone does not re-fire
        vm.celebrate.value = false
        vm.checkMilestone()
        assertFalse(vm.celebrate.value)

        // Crossing 10% triggers step 2
        app.container.days.setWeight(today, 89.0) // 11% loss -> step 2
        vm.checkMilestone()
        assertTrue(vm.celebrate.value)
        assertEquals(2, app.container.settings.current().celebratedMilestone)
    }

    @Test
    fun `checkMilestone fires goal milestone when goal weight is reached`() = runBlocking {
        val today = LocalDate.now()
        app.container.settings.update { it.copy(confetti = true, goalWeightKg = 92.0) }
        app.container.days.setWeight(today.minusDays(10), 100.0)
        app.container.days.setWeight(today, 91.5)

        vm.checkMilestone()
        assertTrue(vm.celebrate.value)
        assertEquals(1000, app.container.settings.current().celebratedMilestone)
    }

    @Test
    fun `checkMilestone guards non-positive start weight`() = runBlocking {
        val today = LocalDate.now()
        app.container.settings.update { it.copy(confetti = true, weightStartKg = 0.0) }
        app.container.days.setWeight(today.minusDays(5), 100.0)
        app.container.days.setWeight(today, 90.0)

        vm.checkMilestone()
        assertFalse(vm.celebrate.value)
        assertEquals(0, app.container.settings.current().celebratedMilestone)

        app.container.settings.update { it.copy(weightStartKg = -5.0) }
        vm.checkMilestone()
        assertFalse(vm.celebrate.value)
        assertEquals(0, app.container.settings.current().celebratedMilestone)
    }

    @Test
    fun `checkMilestone ignores future-dated weights`() = runBlocking {
        val today = LocalDate.now()
        app.container.settings.update { it.copy(confetti = true) }
        app.container.days.setWeight(today.minusDays(5), 100.0)
        app.container.days.setWeight(today, 99.0) // 1% loss
        app.container.days.setWeight(today.plusDays(1), 80.0) // future -> ignored

        vm.checkMilestone()
        assertFalse(vm.celebrate.value)
        assertEquals(0, app.container.settings.current().celebratedMilestone)
    }

    @Test
    fun `checkMilestone skips when confetti is disabled`() = runBlocking {
        val today = LocalDate.now()
        app.container.settings.update { it.copy(confetti = false) }
        app.container.days.setWeight(today.minusDays(10), 100.0)
        app.container.days.setWeight(today, 80.0)

        vm.checkMilestone()
        assertFalse(vm.celebrate.value)
        assertEquals(0, app.container.settings.current().celebratedMilestone)
    }

    @Test
    fun `resetAllData wipes user records, re-seeds catalog, and resets preferences preserving onboarding and disclaimer`() = runBlocking {
        app.container.catalog.ensureSeeded(SeedStrings.names(app))
        val med = app.container.catalog.medications().first()
        app.container.shots.save(
            ShotEntity(
                occurredAtEpochMs = 1_767_000_000_000L,
                zoneId = "UTC",
                wasTaken = true,
                medicationId = med.id,
                medicationName = med.name,
                typeId = med.typeId,
                dosageStrengthMg = 5.0,
                dosageColorHex = "#2BA59B",
                injectionSiteId = null,
                siteName = null,
                painLevel = null,
                notes = "test",
                createdAtEpochMs = 1L,
                updatedAtEpochMs = 1L,
            ),
        )
        app.container.days.setWeight(LocalDate.now(), 85.0)
        app.container.settings.replaceAll(
            UserSettings(
                onboardingDone = true,
                disclaimerAcceptedAtMs = 1_700_000_000_000L,
                weightUnit = WeightUnit.KG,
                goalWeightKg = 70.0,
                celebratedMilestone = 3,
            ),
            ReminderSettings(enabled = true, leadTimeMinutes = 120, title = "Custom"),
        )

        val done = CompletableDeferred<Unit>()
        vm.resetAllData(app) { done.complete(Unit) }
        withTimeout(10_000) { done.await() }

        assertTrue(app.container.shots.all().isEmpty())
        assertTrue(app.container.days.records().isEmpty())
        assertTrue(app.container.catalog.medications().isNotEmpty())
        assertTrue(app.container.catalog.sites().isNotEmpty())
        assertTrue(app.container.catalog.sideEffects().isNotEmpty())

        val afterSettings = app.container.settings.current()
        assertTrue(afterSettings.onboardingDone)
        assertEquals(1_700_000_000_000L, afterSettings.disclaimerAcceptedAtMs)
        assertEquals(WeightUnit.LB, afterSettings.weightUnit)
        assertNull(afterSettings.goalWeightKg)
        assertEquals(0, afterSettings.celebratedMilestone)
        assertEquals(ReminderSettings(), app.container.settings.currentReminder())
    }
}
