package app.tidemark.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        MedicationTypeEntity::class, MedicationEntity::class, DosageEntity::class,
        InjectionSiteEntity::class, SideEffectDefinitionEntity::class, ShotEntity::class,
        DayRecordEntity::class, DaySideEffectEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class TidemarkDatabase : RoomDatabase() {
    abstract fun catalogDao(): CatalogDao
    abstract fun shotDao(): ShotDao
    abstract fun dayDao(): DayDao
    abstract fun wipeDao(): WipeDao

    companion object {
        const val NAME = "tidemark.db"

        fun build(context: Context): TidemarkDatabase =
            Room.databaseBuilder(context, TidemarkDatabase::class.java, NAME)
                // Future schema changes must ship explicit Migrations; never destructive fallback.
                .build()
    }
}
