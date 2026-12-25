package app.jections

import android.content.Context
import app.jections.core.TrackerData
import app.jections.data.CatalogRepository
import app.jections.data.DayRepository
import app.jections.data.SettingsRepository
import app.jections.data.ShotRepository
import app.jections.data.VialRepository
import app.jections.data.backup.BackupService
import app.jections.data.legacy.LegacyImportService
import app.jections.data.db.JectionsDatabase
import app.jections.health.HealthImporter
import app.jections.reminders.ReminderScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** Manual dependency injection: one instance per process, created by [JectionsApp]. */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val db: JectionsDatabase = JectionsDatabase.build(appContext)
    val settings = SettingsRepository(appContext)
    val catalog = CatalogRepository(db)
    val shots = ShotRepository(db)
    val vials = VialRepository(db)
    val days = DayRepository(db)
    val backup = BackupService(db, settings, BuildConfig.VERSION_NAME)
    val legacyImport = LegacyImportService(db, catalog, shots, days, SeedStrings.names(appContext), settings)
    val reminders = ReminderScheduler(appContext, shots, settings)
    val health = HealthImporter(appContext, days, shots, settings)

    /** Single observable snapshot of all user data; recomputed when any table or setting changes. */
    val data: Flow<TrackerData> = combine(
        shots.shots, catalog.types, catalog.medications, catalog.dosages, catalog.sites,
        catalog.sideEffects, days.records, days.sideEffects, settings.settings, settings.reminder,
        vials.vials,
    ) { a ->
        @Suppress("UNCHECKED_CAST")
        TrackerData(
            shots = a[0] as List<app.jections.data.db.ShotEntity>,
            types = a[1] as List<app.jections.data.db.MedicationTypeEntity>,
            medications = a[2] as List<app.jections.data.db.MedicationEntity>,
            dosages = a[3] as List<app.jections.data.db.DosageEntity>,
            sites = a[4] as List<app.jections.data.db.InjectionSiteEntity>,
            sideEffectDefs = a[5] as List<app.jections.data.db.SideEffectDefinitionEntity>,
            records = a[6] as List<app.jections.data.db.DayRecordEntity>,
            daySideEffects = a[7] as List<app.jections.data.db.DaySideEffectEntity>,
            settings = a[8] as app.jections.data.UserSettings,
            reminder = a[9] as app.jections.data.ReminderSettings,
            vials = a[10] as List<app.jections.data.db.VialEntity>,
        )
    }
}
