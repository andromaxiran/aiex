package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val regionName: String,
    val description: String,
    val scaleDenominator: Int = 1000,
    val sectionAzimuthDeg: Float = 90f,
    val gridSpacingMeters: Float = 20f,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "layers",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class LayerEntity(
    @PrimaryKey val id: String,
    val projectId: Long,
    val name: String,
    val rockTypeName: String,
    val colorHex: Long,
    val hatchPattern: String,
    val thicknessMeters: Float,
    val topDepthMeters: Float,
    val dipAngleDeg: Float,
    val strikeAzimuthDeg: Float,
    val isVisible: Boolean,
    val orderIndex: Int,
    val pointsJson: String,
    val notes: String
)

@Entity(
    tableName = "structures",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class StructureEntity(
    @PrimaryKey val id: String,
    val projectId: Long,
    val name: String,
    val kind: String,
    val colorHex: Long,
    val dipAngleDeg: Float,
    val pointsJson: String,
    val isVisible: Boolean
)

@Entity(
    tableName = "boreholes",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class BoreholeEntity(
    @PrimaryKey val id: String,
    val projectId: Long,
    val boreholeCode: String,
    val eastingX: Double,
    val northingY: Double,
    val elevationZ: Double,
    val totalDepthM: Float,
    val inclinationDeg: Float,
    val azimuthDeg: Float,
    val intervalsJson: String,
    val samplesJson: String
)

@Entity(tableName = "geo_catalog")
data class GeoCatalogItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val category: String,
    val nameFa: String,
    val nameEn: String,
    val colorHex: Long,
    val hatchPattern: String,
    val symbolCode: String,
    val description: String,
    val isCustom: Boolean = false
)

@Entity(
    tableName = "clino_measurements",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class ClinoMeasurementEntity(
    @PrimaryKey val id: String,
    val projectId: Long,
    val label: String,
    val dipDeg: Float,
    val dipDirectionDeg: Float,
    val strikeDeg: Float,
    val recordedAtMillis: Long = System.currentTimeMillis(),
    val latitude: Double? = null,
    val longitude: Double? = null,
    val altitudeM: Double? = null,
    val gpsAccuracyM: Float? = null
)

@Entity(
    tableName = "map_features",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class MapFeatureEntity(
    @PrimaryKey val id: String,
    val projectId: Long,
    val name: String,
    val featureType: String,
    val colorHex: Long,
    val coordinatesJson: String,
    val notes: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val photosJson: String = "[]"
)
