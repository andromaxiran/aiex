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
        ClinoMeasurementEntity::class,
        MapFeatureEntity::class
    ],
    version = 5,
    exportSchema = true
)
abstract class GeoLayerDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun sectionDao(): SectionDao
    abstract fun boreholeDao(): BoreholeDao
    abstract fun geoCatalogDao(): GeoCatalogDao
    abstract fun clinoDao(): ClinoDao
    abstract fun fieldMapDao(): FieldMapDao

    companion object {
        @Volatile
        private var INSTANCE: GeoLayerDatabase? = null

        internal val MIGRATION_1_2 = object : Migration(1, 2) {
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

        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `map_features` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `projectId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `featureType` TEXT NOT NULL,
                        `colorHex` INTEGER NOT NULL,
                        `coordinatesJson` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        FOREIGN KEY(`projectId`) REFERENCES `projects`(`id`) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_map_features_projectId` ON `map_features` (`projectId`)")
            }
        }

        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `map_features` ADD COLUMN `photosJson` TEXT NOT NULL DEFAULT '[]'"
                )
            }
        }

        internal val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `clino_measurements` ADD COLUMN `latitude` REAL")
                db.execSQL("ALTER TABLE `clino_measurements` ADD COLUMN `longitude` REAL")
                db.execSQL("ALTER TABLE `clino_measurements` ADD COLUMN `altitudeM` REAL")
                db.execSQL("ALTER TABLE `clino_measurements` ADD COLUMN `gpsAccuracyM` REAL")
            }
        }

        fun getInstance(context: Context): GeoLayerDatabase {
            return INSTANCE ?: synchronized(this) {
                Room.databaseBuilder(
                    context.applicationContext,
                    GeoLayerDatabase::class.java,
                    "geolayer_offline.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
