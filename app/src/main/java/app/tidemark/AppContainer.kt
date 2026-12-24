package app.tidemark

import android.content.Context
import app.tidemark.core.TrackerData
import app.tidemark.data.CatalogRepository
import app.tidemark.data.DayRepository
import app.tidemark.data.SettingsRepository
import app.tidemark.data.ShotRepository
import app.tidemark.data.backup.BackupService
import app.tidemark.data.legacy.LegacyImportService
import app.tidemark.data.db.TidemarkDatabase
import app.tidemark.health.HealthImporter
import app.tidemark.reminders.ReminderScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** Manual dependency injection: one instance per process, created by [TidemarkApp]. */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val db: TidemarkDatabase = TidemarkDatabase.build(appContext)
    val settings = SettingsRepository(appContext)
    val catalog = CatalogRepository(db)
    val shots = ShotRepository(db)
    val days = DayRepository(db)
    val backup = BackupService(db, settings, BuildConfig.VERSION_NAME)
    val legacyImport = LegacyImportService(db, catalog, shots, days, SeedStrings.names(appContext))
    val reminders = ReminderScheduler(appContext, shots, settings)
    val health = HealthImporter(appContext, days, shots, settings)

    /** Single observable snapshot of all user data; recomputed when any table or setting changes. */
    val data: Flow<TrackerData> = combine(
        shots.shots, catalog.types, catalog.medications, catalog.dosages, catalog.sites,
        catalog.sideEffects, days.records, days.sideEffects, settings.settings, settings.reminder,
    ) { a ->
        @Suppress("UNCHECKED_CAST")
        TrackerData(
            shots = a[0] as List<app.tidemark.data.db.ShotEntity>,
            types = a[1] as List<app.tidemark.data.db.MedicationTypeEntity>,
            medications = a[2] as List<app.tidemark.data.db.MedicationEntity>,
            dosages = a[3] as List<app.tidemark.data.db.DosageEntity>,
            sites = a[4] as List<app.tidemark.data.db.InjectionSiteEntity>,
            sideEffectDefs = a[5] as List<app.tidemark.data.db.SideEffectDefinitionEntity>,
            records = a[6] as List<app.tidemark.data.db.DayRecordEntity>,
            daySideEffects = a[7] as List<app.tidemark.data.db.DaySideEffectEntity>,
            settings = a[8] as app.tidemark.data.UserSettings,
            reminder = a[9] as app.tidemark.data.ReminderSettings,
        )
    }
}
