package app.jections.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Pharmacokinetic family. Built-in ids are stable strings ("tirzepatide", ...). */
@Entity(tableName = "medication_type")
data class MedicationTypeEntity(
    @PrimaryKey val id: String,
    val name: String,
    val bioavailability: Double,
    val tmaxHours: Double,
    val halfLifeHours: Double,
    /** Characteristic time points per molecule, comma-separated hours; informational only. */
    val timePointsHours: String,
    val note: String,
    val publicationTitle: String,
    val publicationUrl: String,
    val isBuiltIn: Boolean,
    /**
     * "BATEMAN" or "TWO_COMPARTMENT" — which model backs this type's estimate. Stored as text so a
     * future structure can be added without a schema change.
     */
    val pkStructure: String = "BATEMAN",
    /** Population PK estimates; all null unless [pkStructure] is "TWO_COMPARTMENT". */
    val popKaPerH: Double? = null,
    val popClearanceLPerH: Double? = null,
    val popInterCompartmentalLPerH: Double? = null,
    val popCentralVolumeL: Double? = null,
    val popPeripheralVolumeL: Double? = null,
    val popReferenceWeightKg: Double? = null,
    val popClearanceWeightExponent: Double? = null,
    val popVolumeWeightExponent: Double? = null,
)

@Entity(
    tableName = "medication",
    foreignKeys = [ForeignKey(
        entity = MedicationTypeEntity::class, parentColumns = ["id"], childColumns = ["typeId"],
        onDelete = ForeignKey.RESTRICT,
    )],
    indices = [Index("typeId")],
)
data class MedicationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val typeId: String,
    val visible: Boolean = true,
    val isBuiltIn: Boolean = false,
    val note: String = "",
    val sortOrder: Int = 0,
)

@Entity(
    tableName = "dosage",
    foreignKeys = [ForeignKey(
        entity = MedicationEntity::class, parentColumns = ["id"], childColumns = ["medicationId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index(value = ["medicationId", "strengthMg"], unique = true)],
)
data class DosageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val medicationId: Long,
    val strengthMg: Double,
    val colorHex: String,
    val sortOrder: Int = 0,
)

/**
 * A vial in use, or one that has been finished.
 *
 * Compounded medication is supplied as a vial whose strength changes between refills, so the
 * concentration belongs here rather than on the medication: a figure stored against the medication
 * would be one refill away from being silently wrong, and wrong here is a dosing error.
 *
 * How much is left is deliberately *not* a column. It is derived from the shots assigned to the
 * vial, so editing or deleting a shot corrects the remaining volume by itself; a stored counter
 * would drift apart from the history the moment either happened. See [app.jections.domain.Vials].
 */
@Entity(
    tableName = "vial",
    foreignKeys = [ForeignKey(
        entity = MedicationEntity::class, parentColumns = ["id"], childColumns = ["medicationId"],
        onDelete = ForeignKey.SET_NULL,
    )],
    indices = [Index("medicationId")],
)
data class VialEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** What the user calls it, e.g. "Tirzepatide 10 mg, opened 3 Dec". */
    val label: String,
    val medicationId: Long?,
    /** Snapshot, so a deleted medication does not blank the vial's history. */
    val medicationName: String,
    val concentrationMgPerMl: Double,
    /** Provenance when the strength was worked out rather than read off the label. */
    val powderMg: Double? = null,
    val diluentMl: Double? = null,
    /** Usable liquid in the vial when it was opened. */
    val totalVolumeMl: Double,
    val openedAtEpochMs: Long?,
    /**
     * Discard this many days after opening. Compounded vials carry a beyond-use date that is
     * usually far shorter than the medication's shelf life, and it is counted from first puncture,
     * which is a date only the user knows. Null when they would rather not be told about it.
     */
    val discardAfterDays: Int? = null,
    /** Finished or thrown away: kept for history, offered nowhere. */
    val archived: Boolean = false,
    val note: String = "",
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

@Entity(tableName = "injection_site", indices = [Index(value = ["name"], unique = true)])
data class InjectionSiteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
    val colorHex: String? = null,
    /** Body region group: "stomach", "arm", "thigh", "hip", "other". */
    val region: String = "other",
    val visible: Boolean = true,
    val isBuiltIn: Boolean = false,
    /** True for the "Unknown" placeholder, which is never recommended by rotation. */
    val isUnknown: Boolean = false,
    val sortOrder: Int = 0,
)

@Entity(tableName = "side_effect_definition", indices = [Index(value = ["name"], unique = true)])
data class SideEffectDefinitionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
    val visible: Boolean = true,
    val isBuiltIn: Boolean = false,
    val sortOrder: Int = 0,
    /** Worth raising with a prescriber rather than only recording. See [app.jections.data.Catalog]. */
    val isRedFlag: Boolean = false,
    /**
     * Needs attention the same day, not at the next appointment. A clinical reviewer pointed out
     * that one marker across the whole flagged set gave an injection-site lump and possible
     * pancreatitis identical treatment, which teaches the reader that the marker means nothing.
     * Stored rather than matched by name so that renaming a symptom cannot silently downgrade it.
     */
    val isUrgent: Boolean = false,
    /**
     * Needs help now rather than today. Anaphylaxis is the one risk in this class that is
     * time-critical in minutes, and thoughts of self-harm are not a thing to raise at the next
     * appointment either. Separated from [isUrgent] because "today" is the wrong instruction for
     * both, and because a single tier would have to recite throat swelling at someone who ticked
     * a vision change.
     */
    val isEmergency: Boolean = false,
)

/**
 * A taken or planned injection. Medication, type, dose, color and site name are *snapshotted* so
 * deleting a medication, dose or site later never changes or corrupts history; the foreign keys are
 * set to null instead.
 */
@Entity(
    tableName = "shot",
    foreignKeys = [
        ForeignKey(entity = MedicationEntity::class, parentColumns = ["id"], childColumns = ["medicationId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(entity = InjectionSiteEntity::class, parentColumns = ["id"], childColumns = ["injectionSiteId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(entity = VialEntity::class, parentColumns = ["id"], childColumns = ["vialId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("medicationId"), Index("injectionSiteId"), Index("occurredAtEpochMs"), Index("vialId")],
)
data class ShotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** UTC instant. */
    val occurredAtEpochMs: Long,
    /** Zone the shot was logged in, for faithful display after travel. */
    val zoneId: String,
    val wasTaken: Boolean,
    val medicationId: Long?,
    val medicationName: String,
    val typeId: String,
    val dosageStrengthMg: Double,
    val dosageColorHex: String,
    val injectionSiteId: Long?,
    val siteName: String?,
    val painLevel: Int?,
    val notes: String = "",
    /** Which vial this was drawn from, when the user said. Null for shots logged without one. */
    val vialId: Long? = null,
    /**
     * The vial's strength at the time of the shot, snapshotted like the dose and site above.
     * Without it, correcting a vial's concentration later would silently restate how much was
     * drawn for every shot already taken from it.
     */
    val concentrationMgPerMl: Double? = null,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

/** Daily metrics keyed by local date (ISO yyyy-MM-dd). All metric fields are optional. */
@Entity(tableName = "day_record")
data class DayRecordEntity(
    @PrimaryKey val date: String,
    val notes: String = "",
    val caloriesKcal: Double? = null,
    val proteinG: Double? = null,
    val carbsG: Double? = null,
    val fatG: Double? = null,
    val fiberG: Double? = null,
    val waterMl: Double? = null,
    val weightKg: Double? = null,
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "day_side_effect",
    foreignKeys = [
        ForeignKey(entity = DayRecordEntity::class, parentColumns = ["date"], childColumns = ["date"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = SideEffectDefinitionEntity::class, parentColumns = ["id"], childColumns = ["sideEffectId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index(value = ["date", "name"], unique = true), Index("sideEffectId")],
)
data class DaySideEffectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val sideEffectId: Long?,
    /** Name snapshot so history survives deleting a custom definition. */
    val name: String,
    val severity: Int,
)
