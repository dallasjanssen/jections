package app.jections.data.backup

import app.jections.data.ReminderSettings
import app.jections.data.UserSettings
import kotlinx.serialization.Serializable

/**
 * Backup file schema, version [BackupCodec.SCHEMA_VERSION]. These DTOs are deliberately separate from
 * Room entities so the database can evolve without silently changing the file format.
 * Units: kg, ml, mg, epoch milliseconds (UTC). Dates: ISO yyyy-MM-dd (local).
 */
@Serializable
data class BackupFile(
    val format: String = BackupCodec.FORMAT,
    val schemaVersion: Int = BackupCodec.SCHEMA_VERSION,
    val exportedAt: String,
    val appVersion: String,
    val settings: UserSettings,
    val reminder: ReminderSettings,
    val medicationTypes: List<BType> = emptyList(),
    val medications: List<BMedication> = emptyList(),
    val dosages: List<BDosage> = emptyList(),
    val injectionSites: List<BSite> = emptyList(),
    val sideEffectDefinitions: List<BSideEffectDef> = emptyList(),
    val shots: List<BShot> = emptyList(),
    val days: List<BDay> = emptyList(),
    // Added after schemaVersion 1 shipped; absent in older files, which still parse.
    val vials: List<BVial> = emptyList(),
)

@Serializable
data class BVial(
    val id: Long, val label: String, val medicationId: Long?, val medicationName: String,
    val concentrationMgPerMl: Double, val totalVolumeMl: Double, val openedAtEpochMs: Long?,
    val createdAtEpochMs: Long, val updatedAtEpochMs: Long,
    val powderMg: Double? = null, val diluentMl: Double? = null,
    val discardAfterDays: Int? = null, val archived: Boolean = false, val note: String = "",
)

@Serializable
data class BType(
    val id: String, val name: String, val bioavailability: Double, val tmaxHours: Double,
    val halfLifeHours: Double, val timePointsHours: String, val note: String,
    val publicationTitle: String, val publicationUrl: String, val isBuiltIn: Boolean,
)

@Serializable
data class BMedication(
    val id: Long, val name: String, val typeId: String, val visible: Boolean,
    val isBuiltIn: Boolean, val note: String, val sortOrder: Int,
)

@Serializable
data class BDosage(val id: Long, val medicationId: Long, val strengthMg: Double, val colorHex: String, val sortOrder: Int)

@Serializable
data class BSite(
    val id: Long, val name: String, val colorHex: String?, val region: String, val visible: Boolean,
    val isBuiltIn: Boolean, val isUnknown: Boolean, val sortOrder: Int,
)

@Serializable
data class BSideEffectDef(
    val id: Long,
    val name: String,
    val visible: Boolean,
    val isBuiltIn: Boolean,
    val sortOrder: Int,
    val isRedFlag: Boolean = false,
    val isUrgent: Boolean = false,
    val isEmergency: Boolean = false,
)

@Serializable
data class BShot(
    val id: Long, val occurredAtEpochMs: Long, val zoneId: String, val wasTaken: Boolean,
    val medicationId: Long?, val medicationName: String, val typeId: String,
    val dosageStrengthMg: Double, val dosageColorHex: String, val injectionSiteId: Long?,
    val siteName: String?, val painLevel: Int?, val notes: String,
    val createdAtEpochMs: Long, val updatedAtEpochMs: Long,
    // Added after schemaVersion 1 shipped; absent in older files, which still parse. A shot from
    // such a file belonged to no vial, which is the truth about it rather than a guess.
    val vialId: Long? = null, val concentrationMgPerMl: Double? = null,
)

@Serializable
data class BDaySideEffect(val sideEffectId: Long?, val name: String, val severity: Int)

@Serializable
data class BDay(
    val date: String, val notes: String = "", val caloriesKcal: Double? = null, val proteinG: Double? = null,
    val waterMl: Double? = null, val weightKg: Double? = null, val updatedAtEpochMs: Long = 0,
    val sideEffects: List<BDaySideEffect> = emptyList(),
    // Added after schemaVersion 1 shipped; absent in older files, which still parse.
    val carbsG: Double? = null, val fatG: Double? = null, val fiberG: Double? = null,
)
