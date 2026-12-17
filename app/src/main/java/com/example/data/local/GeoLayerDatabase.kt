package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.local.dao.*
import com.example.data.local.entity.*

@Database(
    entities = [
        ProjectEntity::class,
        LayerEntity::class,
        StructureEntity::class,
        BoreholeEntity::class,
        GeoCatalogItemEntity::class,
        ClinoMeasurementEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class GeoLayerDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun sectionDao(): SectionDao
    abstract fun boreholeDao(): BoreholeDao
    abstract fun geoCatalogDao(): GeoCatalogDao
    abstract fun clinoDao(): ClinoDao

    companion object {
        @Volatile
        private var INSTANCE: GeoLayerDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `clino_measurements` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `projectId` INTEGER NOT NULL,
                        `label` TEXT NOT NULL,
                        `dipDeg` REAL NOT NULL,
                        `dipDirectionDeg` REAL NOT NULL,
                        `strikeDeg` REAL NOT NULL,
                        `recordedAtMillis` INTEGER NOT NULL,
                        FOREIGN KEY(`projectId`) REFERENCES `projects`(`id`) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_clino_measurements_projectId` ON `clino_measurements` (`projectId`)")
            }
        }

        fun getInstance(context: Context): GeoLayerDatabase {
            return INSTANCE ?: synchronized(this) {
                Room.databaseBuilder(
                    context.applicationContext,
                    GeoLayerDatabase::class.java,
                    "geolayer_offline.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
