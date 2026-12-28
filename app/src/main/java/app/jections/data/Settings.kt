package app.jections.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.jections.domain.FluidUnit
import app.jections.domain.HeightUnit
import app.jections.domain.MaintenanceMode
import app.jections.domain.RotationMode
import app.jections.domain.WeightUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Accent seeds. SYSTEM uses Material You dynamic color on Android 12+, falling back to TIDE. */
enum class Accent { TIDE, OCEAN, VIOLET, ROSE, EMBER, MOSS, SYSTEM }

enum class SummarySection { TODAY, NEXT_SHOT, LEVELS, RESULTS, HISTORY }

enum class ResultsChart { WEIGHT, LEVELS, DOSAGE, SITES, SIDE_EFFECTS, CALORIES, MAINTENANCE }

enum class ResultsMetric { AVG_PER_WEEK, BMI, PERCENT, REMAINING }

enum class AppIcon { DEFAULT, NIGHT }

/**
 * Every user preference in one serializable value. Stored as JSON in a single DataStore key so
 * backups can include it verbatim and new fields can be added with defaults (unknown keys ignored).
 */
@Serializable
data class UserSettings(
    val daysBetweenShots: Int = 7,
    val weightUnit: WeightUnit = WeightUnit.LB,
    val heightUnit: HeightUnit = HeightUnit.FT,
    val fluidUnit: FluidUnit = FluidUnit.FL_OZ,
    val heightInches: Double? = null,
    val goalWeightKg: Double? = null,
    /** ISO local date. When null, the first recorded weight is the start. */
    val weightStartDate: String? = null,
    val weightStartKg: Double? = null,
    val maintenanceStartDate: String? = null,
    val maintenanceMode: MaintenanceMode = MaintenanceMode.PLUS_MINUS,
    val maintenanceDeltaKg: Double = 1.0,
    val maintenanceColorHex: String = "#6E9F2E",
    val hiddenCharts: Set<ResultsChart> = emptySet(),
    val hiddenMetrics: Set<ResultsMetric> = emptySet(),
    val showShotAnnotations: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accent: Accent = Accent.TIDE,
    val appIcon: AppIcon = AppIcon.DEFAULT,
    val widgetShowWeight: Boolean = true,
    val confetti: Boolean = true,
    val haptics: Boolean = true,
    val summaryOrder: List<SummarySection> = SummarySection.entries,
    val summaryHidden: Set<SummarySection> = emptySet(),
    val rotationMode: RotationMode = RotationMode.ORDERED,
    val onboardingDone: Boolean = false,
    val disclaimerAcceptedAtMs: Long? = null,
    val healthAutoImport: Boolean = false,
    val healthLastImportMs: Long? = null,
    /** Highest weight-loss milestone (in 5% steps) already celebrated, so confetti fires once. */
    val celebratedMilestone: Int = 0,
    val preferredMedicationId: Long? = null,
    val preferredDoseMg: Double? = null,
    /** When the last restore/import finished, and a plain-text copy of its result for the Data screen. */
    val lastImportAtMs: Long? = null,
    /**
     * When a full backup was last written.
     *
     * The app tracked when data last came in and not when it last went out, while telling people
     * on the same screen to export regularly. Nothing here reminds or schedules -- the point is
     * only that the screen asking for the habit can say how long it has been.
     */
    val lastExportAtMs: Long? = null,
    val lastImportText: String = "",
) {
    /** Summary sections in display order, including sections added in later versions. */
    fun orderedSummary(): List<SummarySection> =
        (summaryOrder + SummarySection.entries).distinct()
}

@Serializable
data class ReminderSettings(
    val enabled: Boolean = false,
    val leadTimeMinutes: Int = 60,
    /** Blank means "use the default localized text". */
    val title: String = "",
    val message: String = "",
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "jections_settings")

class SettingsRepository(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.dataStore)

    private val settingsKey = stringPreferencesKey("user_settings")
    private val reminderKey = stringPreferencesKey("reminder_settings")

    val settings: Flow<UserSettings> = store.data.map { decode(it[settingsKey]) { UserSettings() } }
    val reminder: Flow<ReminderSettings> = store.data.map { decode(it[reminderKey]) { ReminderSettings() } }

    suspend fun current(): UserSettings = settings.first()
    suspend fun currentReminder(): ReminderSettings = reminder.first()

    suspend fun update(transform: (UserSettings) -> UserSettings) {
        store.edit { p ->
            val now = decode(p[settingsKey]) { UserSettings() }
            p[settingsKey] = json.encodeToString(UserSettings.serializer(), transform(now))
        }
    }

    suspend fun updateReminder(transform: (ReminderSettings) -> ReminderSettings) {
        store.edit { p ->
            val now = decode(p[reminderKey]) { ReminderSettings() }
            p[reminderKey] = json.encodeToString(ReminderSettings.serializer(), transform(now))
        }
    }

    suspend fun replaceAll(settings: UserSettings, reminder: ReminderSettings) {
        store.edit { p ->
            p[settingsKey] = json.encodeToString(UserSettings.serializer(), settings)
            p[reminderKey] = json.encodeToString(ReminderSettings.serializer(), reminder)
        }
    }

    /**
     * Clears a pinned starting weight when importing history that predates it (e.g. an onboarding
     * weight recorded before importing older records), so the earliest imported weight becomes the
     * start. Preserves a custom start date when the user already had earlier weigh-ins before it.
     */
    suspend fun clearStaleStartWeightIfNeeded(
        earliestImportedWeightDate: java.time.LocalDate?,
        priorWeightDates: List<java.time.LocalDate>,
        replaced: Boolean = false,
    ) {
        update { s ->
            if (s.weightStartDate == null && s.weightStartKg == null) return@update s
            if (replaced) return@update s.copy(weightStartDate = null, weightStartKg = null)
            val startDate = s.weightStartDate?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
            val shouldClear = earliestImportedWeightDate != null &&
                (startDate == null ||
                    (earliestImportedWeightDate.isBefore(startDate) && priorWeightDates.none { it.isBefore(startDate) }))
            if (shouldClear) s.copy(weightStartDate = null, weightStartKg = null) else s
        }
    }

    private inline fun <reified T> decode(raw: String?, default: () -> T): T =
        raw?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() } ?: default()

    companion object {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
    }
}
