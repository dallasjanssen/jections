package app.jections.data.db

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
    version = 7,
    exportSchema = true,
)
abstract class JectionsDatabase : RoomDatabase() {
    abstract fun catalogDao(): CatalogDao
    abstract fun shotDao(): ShotDao
    abstract fun dayDao(): DayDao
    abstract fun wipeDao(): WipeDao

    /**
     * Reclaims freed pages after a bulk delete: checkpoints the WAL then VACUUMs, so deleted
     * health records do not linger in the database file. Must run outside a transaction.
     */
    fun compact() {
        val sdb = openHelper.writableDatabase
        sdb.query("PRAGMA secure_delete = ON").use { it.moveToFirst() }
        sdb.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        sdb.execSQL("VACUUM")
        sdb.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
    }

    companion object {
        const val NAME = "jections.db"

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

        /**
         * Marks a side effect as one to raise with a prescriber. Existing rows default to false;
         * the red-flag definitions themselves are added by seeding, which has the localised names.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE side_effect_definition ADD COLUMN isRedFlag INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * Fat, the one macro the day editor never collected. With protein, carbs and fibre but no
         * fat, the calories a user enters can never be reconciled against the macros beside them:
         * an analyst checking the Nutrition card found 594 of 1,658 kcal unaccounted for and no
         * field that could hold them.
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE day_record ADD COLUMN fatG REAL")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE side_effect_definition ADD COLUMN isUrgent INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE side_effect_definition ADD COLUMN isEmergency INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun build(context: Context): JectionsDatabase =
            Room.databaseBuilder(context, JectionsDatabase::class.java, NAME)
                // Future schema changes must ship explicit Migrations; never destructive fallback.
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6,
                    MIGRATION_6_7)
                .addCallback(SecureDeleteCallback)
                .build()

        /** Overwrites deleted content with zeros so "delete" really removes it from the file. */
        object SecureDeleteCallback : Callback() {
            override fun onOpen(db: SupportSQLiteDatabase) {
                db.query("PRAGMA secure_delete = ON").use { it.moveToFirst() }
            }
        }
    }
}
