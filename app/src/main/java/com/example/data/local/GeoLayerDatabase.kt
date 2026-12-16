package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.local.dao.*
import com.example.data.local.entity.*

@Database(
    entities = [
        ProjectEntity::class,
        LayerEntity::class,
        StructureEntity::class,
        BoreholeEntity::class,
        GeoCatalogItemEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class GeoLayerDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun sectionDao(): SectionDao
    abstract fun boreholeDao(): BoreholeDao
    abstract fun geoCatalogDao(): GeoCatalogDao

    companion object {
        @Volatile
        private var INSTANCE: GeoLayerDatabase? = null

        fun getInstance(context: Context): GeoLayerDatabase {
            return INSTANCE ?: synchronized(this) {
                Room.databaseBuilder(
                    context.applicationContext,
                    GeoLayerDatabase::class.java,
                    "geolayer_offline.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
