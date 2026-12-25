package app.jections.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.jections.AppContainer
import app.jections.JectionsApp
import app.jections.core.TrackerData
import app.jections.data.UserSettings
import app.jections.health.HealthImportResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Activity-scoped state shared by the list and dashboard screens. Form screens (shot editor, day
 * editor, medication editor, data management) have their own ViewModels.
 */
class MainViewModel(val container: AppContainer) : ViewModel() {
    val data: StateFlow<TrackerData?> = container.data
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val settings: StateFlow<UserSettings> = container.settings.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserSettings(onboardingDone = true))

    /** Settings have loaded from disk (avoids flashing onboarding for returning users). */
    val settingsLoaded: StateFlow<Boolean> = container.settings.settings.map { true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** Route requested by a notification or widget, consumed by the nav host. */
    val pendingDestination = MutableStateFlow<String?>(null)

    /** Event for confetti when a milestone is reached. */
    val celebrate = MutableStateFlow(false)

    fun updateSettings(transform: (UserSettings) -> UserSettings) {
        viewModelScope.launch { container.settings.update(transform) }
    }

    fun markTaken(shotId: Long) {
        viewModelScope.launch { container.shots.markTaken(shotId) }
    }

    fun saveVial(vial: app.jections.data.db.VialEntity, onDone: (Long) -> Unit = {}) {
        viewModelScope.launch { onDone(container.vials.save(vial)) }
    }

    fun deleteVial(vial: app.jections.data.db.VialEntity, onDone: () -> Unit = {}) {
        viewModelScope.launch { container.vials.delete(vial); onDone() }
    }

    fun deleteShots(ids: List<Long>) {
        viewModelScope.launch { container.shots.delete(ids) }
    }

    fun deleteDays(dates: List<String>) {
        viewModelScope.launch { container.days.deleteDays(dates) }
    }

    fun deleteDaySideEffects(ids: List<Long>) {
        viewModelScope.launch { container.days.deleteSideEffectIds(ids) }
    }

    /** Clears one group of fields on a day; used by All Records multi-select delete. */
    fun clearDayField(date: java.time.LocalDate, kind: String) {
        viewModelScope.launch {
            val entry = container.days.day(date)
            val r = entry.record
            val updated = when (kind) {
                "weight" -> r.copy(weightKg = null)
                "nutrition" -> r.copy(caloriesKcal = null, proteinG = null, carbsG = null, fatG = null, fiberG = null, waterMl = null)
                "notes" -> r.copy(notes = "")
                else -> r
            }
            container.days.save(entry.copy(record = updated))
        }
    }

    fun saveWeight(date: java.time.LocalDate, kg: Double?) {
        viewModelScope.launch {
            container.days.setWeight(date, kg)
            checkMilestone()
        }
    }

    /** Fires confetti once per new 5 % milestone or on first reaching the goal weight. */
    suspend fun checkMilestone() {
        val s = container.settings.current()
        if (!s.confetti) return
        val today = java.time.LocalDate.now()
        val weights = container.days.records()
            .filter { r -> runCatching { !java.time.LocalDate.parse(r.date).isAfter(today) }.getOrDefault(false) }
            .mapNotNull { r -> r.weightKg?.let { r.date to it } }
            .sortedBy { it.first }
        if (weights.size < 2) return
        val start = s.weightStartKg ?: weights.first().second
        if (start <= 0.0) return
        val current = weights.last().second
        val lostPct = (start - current) / start * 100
        val step = (lostPct / 5).toInt()
        val goalReached = s.goalWeightKg?.let { current <= it } == true
        val level = if (goalReached) maxOf(step, 1000) else step
        if (level > s.celebratedMilestone && level > 0) {
            container.settings.update { it.copy(celebratedMilestone = level) }
            celebrate.value = true
        }
    }

    /** Wipes all user data, re-seeds defaults, resets preferences (preserving onboarding/disclaimer), and refreshes reminders/widgets. */
    fun resetAllData(context: android.content.Context, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val prev = container.settings.current()
            container.db.wipeDao().wipeAll()
            runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { container.db.compact() } }
            // The shared PDF too. It is built into cacheDir/reports and was only ever cleared
            // when the NEXT report was built, so a report carrying name, date of birth and the
            // full shot history outlived "delete everything" -- the one action whose entire
            // promise is that nothing is left. The database was wiped and the record on disk
            // beside it was not.
            runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    java.io.File(context.cacheDir, "reports").deleteRecursively()
                }
            }
            container.catalog.ensureSeeded(app.jections.SeedStrings.names(context))
            container.settings.replaceAll(
                UserSettings(
                    onboardingDone = true,
                    disclaimerAcceptedAtMs = prev.disclaimerAcceptedAtMs,
                ),
                app.jections.data.ReminderSettings(),
            )
            container.reminders.reschedule()
            app.jections.widget.WidgetUpdater.updateAll(context)
            onDone()
        }
    }

    /** Called on every resume: optional automatic Health Connect import (at most every 6 hours). */
    fun onForeground() {
        viewModelScope.launch {
            val s = container.settings.current()
            val last = s.healthLastImportMs ?: 0
            if (s.healthAutoImport && System.currentTimeMillis() - last > 6 * 3_600_000L) {
                val from = if (last > 0) app.jections.ui.FmtUtil.dateOf(last).minusDays(2) else null
                val r = container.health.import(from = from)
                if (r is HealthImportResult.Success) checkMilestone()
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as JectionsApp
                MainViewModel(app.container)
            }
        }
    }
}

object FmtUtil {
    fun dateOf(ms: Long): java.time.LocalDate =
        java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
}

/** Collects user settings outside a ViewModel (used by the widget configuration activity). */
@androidx.compose.runtime.Composable
fun collectSettings(context: android.content.Context): androidx.compose.runtime.State<UserSettings> {
    val flow = app.jections.container(context).settings.settings
    return flow.collectAsStateWithLifecycle(UserSettings(onboardingDone = true))
}
