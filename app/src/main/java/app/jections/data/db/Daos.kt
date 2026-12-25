package app.jections.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface CatalogDao {
    @Query("SELECT * FROM medication_type ORDER BY isBuiltIn DESC, name")
    fun observeTypes(): Flow<List<MedicationTypeEntity>>

    @Query("SELECT * FROM medication_type")
    suspend fun types(): List<MedicationTypeEntity>

    @Upsert suspend fun upsertType(type: MedicationTypeEntity)

    @Query("SELECT * FROM medication ORDER BY sortOrder, id")
    fun observeMedications(): Flow<List<MedicationEntity>>

    @Query("SELECT * FROM medication ORDER BY sortOrder, id")
    suspend fun medications(): List<MedicationEntity>

    @Query("SELECT * FROM medication WHERE id = :id")
    suspend fun medication(id: Long): MedicationEntity?

    @Insert suspend fun insertMedication(m: MedicationEntity): Long
    @androidx.room.Update suspend fun updateMedication(m: MedicationEntity)
    @Delete suspend fun deleteMedication(m: MedicationEntity)

    @Query("SELECT COUNT(*) FROM medication WHERE visible = 1")
    suspend fun visibleMedicationCount(): Int

    @Query("SELECT * FROM dosage ORDER BY medicationId, strengthMg")
    fun observeDosages(): Flow<List<DosageEntity>>

    @Query("SELECT * FROM dosage ORDER BY medicationId, strengthMg")
    suspend fun dosages(): List<DosageEntity>

    @Query("SELECT * FROM dosage WHERE medicationId = :medicationId ORDER BY strengthMg")
    suspend fun dosagesFor(medicationId: Long): List<DosageEntity>

    @Insert suspend fun insertDosage(d: DosageEntity): Long
    @androidx.room.Update suspend fun updateDosage(d: DosageEntity)
    @Delete suspend fun deleteDosage(d: DosageEntity)

    @Query("SELECT * FROM injection_site ORDER BY sortOrder, id")
    fun observeSites(): Flow<List<InjectionSiteEntity>>

    @Query("SELECT * FROM injection_site ORDER BY sortOrder, id")
    suspend fun sites(): List<InjectionSiteEntity>

    @Insert suspend fun insertSite(s: InjectionSiteEntity): Long
    @androidx.room.Update suspend fun updateSites(s: List<InjectionSiteEntity>)
    @Delete suspend fun deleteSite(s: InjectionSiteEntity)

    @Query("SELECT * FROM side_effect_definition ORDER BY sortOrder, id")
    fun observeSideEffects(): Flow<List<SideEffectDefinitionEntity>>

    @Query("SELECT * FROM side_effect_definition ORDER BY sortOrder, id")
    suspend fun sideEffects(): List<SideEffectDefinitionEntity>

    @Insert suspend fun insertSideEffect(s: SideEffectDefinitionEntity): Long
    @androidx.room.Update suspend fun updateSideEffects(s: List<SideEffectDefinitionEntity>)
    @Delete suspend fun deleteSideEffect(s: SideEffectDefinitionEntity)

    @Query("SELECT COUNT(*) FROM shot WHERE medicationId = :medicationId")
    suspend fun shotCountForMedication(medicationId: Long): Int

    @Query("SELECT COUNT(*) FROM shot WHERE medicationId = :medicationId AND ABS(dosageStrengthMg - :mg) < 0.0005")
    suspend fun shotCountForDose(medicationId: Long, mg: Double): Int

    @Query("SELECT COUNT(*) FROM shot WHERE injectionSiteId = :siteId")
    suspend fun shotCountForSite(siteId: Long): Int

    @Query("SELECT COUNT(*) FROM day_side_effect WHERE sideEffectId = :id")
    suspend fun dayCountForSideEffect(id: Long): Int
}

@Dao
interface ShotDao {
    @Query("SELECT * FROM shot ORDER BY occurredAtEpochMs DESC, id DESC")
    fun observeAll(): Flow<List<ShotEntity>>

    @Query("SELECT * FROM shot ORDER BY occurredAtEpochMs DESC, id DESC")
    suspend fun all(): List<ShotEntity>

    @Query("SELECT * FROM shot WHERE id = :id")
    suspend fun byId(id: Long): ShotEntity?

    @Query("SELECT * FROM shot WHERE wasTaken = 1 ORDER BY occurredAtEpochMs DESC, id DESC LIMIT 1")
    suspend fun latestTaken(): ShotEntity?

    @Query("SELECT * FROM shot WHERE wasTaken = 0 ORDER BY occurredAtEpochMs ASC, id ASC LIMIT 1")
    suspend fun earliestPlanned(): ShotEntity?

    @Insert suspend fun insert(shot: ShotEntity): Long
    @androidx.room.Update suspend fun update(shot: ShotEntity)

    @Query("DELETE FROM shot WHERE id IN (:ids)")
    suspend fun deleteIds(ids: List<Long>)

    @Query("UPDATE shot SET wasTaken = 1, occurredAtEpochMs = :atMs, zoneId = :zone, updatedAtEpochMs = :atMs WHERE id = :id")
    suspend fun markTaken(id: Long, atMs: Long, zone: String)
}

@Dao
interface VialDao {
    @Query("SELECT * FROM vial ORDER BY archived, COALESCE(openedAtEpochMs, createdAtEpochMs) DESC, id DESC")
    fun observeAll(): Flow<List<VialEntity>>

    @Query("SELECT * FROM vial ORDER BY archived, COALESCE(openedAtEpochMs, createdAtEpochMs) DESC, id DESC")
    suspend fun all(): List<VialEntity>

    @Query("SELECT * FROM vial WHERE id = :id")
    suspend fun byId(id: Long): VialEntity?

    @Insert suspend fun insert(vial: VialEntity): Long
    @androidx.room.Update suspend fun update(vial: VialEntity)
    @Delete suspend fun delete(vial: VialEntity)
}

@Dao
interface DayDao {
    @Query("SELECT * FROM day_record ORDER BY date")
    fun observeRecords(): Flow<List<DayRecordEntity>>

    @Query("SELECT * FROM day_record ORDER BY date")
    suspend fun records(): List<DayRecordEntity>

    @Query("SELECT * FROM day_record WHERE date = :date")
    suspend fun record(date: String): DayRecordEntity?

    @Query("SELECT * FROM day_side_effect ORDER BY date, name")
    fun observeSideEffects(): Flow<List<DaySideEffectEntity>>

    @Query("SELECT * FROM day_side_effect ORDER BY date, name")
    suspend fun sideEffects(): List<DaySideEffectEntity>

    @Query("SELECT * FROM day_side_effect WHERE date = :date ORDER BY name")
    suspend fun sideEffectsFor(date: String): List<DaySideEffectEntity>

    @Upsert suspend fun upsertRecord(r: DayRecordEntity)

    @Query("DELETE FROM day_side_effect WHERE date = :date")
    suspend fun clearSideEffects(date: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSideEffects(list: List<DaySideEffectEntity>)

    @Query("DELETE FROM day_record WHERE date IN (:dates)")
    suspend fun deleteRecords(dates: List<String>)

    @Query("DELETE FROM day_side_effect WHERE id IN (:ids)")
    suspend fun deleteSideEffectIds(ids: List<Long>)

    /** Replaces one day atomically: the record and its full side-effect list. */
    @Transaction
    suspend fun saveDay(record: DayRecordEntity, effects: List<DaySideEffectEntity>) {
        upsertRecord(record)
        clearSideEffects(record.date)
        if (effects.isNotEmpty()) insertSideEffects(effects)
    }
}

/** Bulk deletion used by "replace" restores and "delete all data". Children first. */
@Dao
interface WipeDao {
    @Query("DELETE FROM day_side_effect") suspend fun daySideEffects()
    @Query("DELETE FROM day_record") suspend fun dayRecords()
    @Query("DELETE FROM shot") suspend fun shots()
    @Query("DELETE FROM vial") suspend fun vials()
    @Query("DELETE FROM dosage") suspend fun dosages()
    @Query("DELETE FROM medication") suspend fun medications()
    @Query("DELETE FROM injection_site") suspend fun sites()
    @Query("DELETE FROM side_effect_definition") suspend fun sideEffectDefinitions()
    @Query("DELETE FROM medication_type WHERE isBuiltIn = 0") suspend fun customTypes()

    @Transaction
    suspend fun wipeAll() {
        // Vials after shots: a shot references a vial, so clearing them the other way round
        // would either be refused or silently null out the links on rows about to be deleted.
        daySideEffects(); dayRecords(); shots(); vials(); dosages(); medications(); sites()
        sideEffectDefinitions(); customTypes()
    }
}
