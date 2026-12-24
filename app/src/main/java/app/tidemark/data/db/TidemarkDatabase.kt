package app.tidemark.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MedicationTypeEntity::class, MedicationEntity::class, DosageEntity::class,
        InjectionSiteEntity::class, SideEffectDefinitionEntity::class, ShotEntity::class,
        DayRecordEntity::class, DaySideEffectEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class TidemarkDatabase : RoomDatabase() {
    abstract fun catalogDao(): CatalogDao
    abstract fun shotDao(): ShotDao
    abstract fun dayDao(): DayDao
    abstract fun wipeDao(): WipeDao

    companion object {
        const val NAME = "tidemark.db"

        /**
         * Adds the population PK columns to `medication_type`. Existing rows keep the Bateman model
         * (the column default) until the next launch reseeds the built-in types with their published
         * parameters, so no estimate is ever left without a model.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE medication_type ADD COLUMN pkStructure TEXT NOT NULL DEFAULT 'BATEMAN'")
                listOf(
                    "popKaPerH", "popClearanceLPerH", "popInterCompartmentalLPerH",
                    "popCentralVolumeL", "popPeripheralVolumeL", "popReferenceWeightKg",
                    "popClearanceWeightExponent", "popVolumeWeightExponent",
                ).forEach { db.execSQL("ALTER TABLE medication_type ADD COLUMN $it REAL") }
            }
        }

        /** Adds carbohydrate and fibre to the daily record. Existing days keep null for both. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE day_record ADD COLUMN carbsG REAL")
                db.execSQL("ALTER TABLE day_record ADD COLUMN fiberG REAL")
            }
        }

        fun build(context: Context): TidemarkDatabase =
            Room.databaseBuilder(context, TidemarkDatabase::class.java, NAME)
                // Future schema changes must ship explicit Migrations; never destructive fallback.
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
    }
}
