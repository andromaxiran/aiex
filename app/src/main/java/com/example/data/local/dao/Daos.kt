package com.example.data.local.dao

import androidx.room.*
import com.example.data.local.entity.*
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY updatedAtMillis DESC")
    fun observeAllProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id")
    suspend fun getProjectById(id: Long): ProjectEntity?

    @Query("SELECT id FROM projects ORDER BY updatedAtMillis DESC LIMIT 1")
    suspend fun getLatestProjectId(): Long?

    @Insert
    suspend fun insertProject(project: ProjectEntity): Long

    @Update
    suspend fun updateProject(project: ProjectEntity)

    @Query("UPDATE projects SET updatedAtMillis = :updatedAtMillis WHERE id = :projectId")
    suspend fun touchProject(projectId: Long, updatedAtMillis: Long = System.currentTimeMillis())

    @Delete
    suspend fun deleteProject(project: ProjectEntity)
}

@Dao
interface SectionDao {
    @Query("SELECT * FROM layers WHERE projectId = :projectId ORDER BY orderIndex ASC")
    fun observeLayers(projectId: Long): Flow<List<LayerEntity>>

    @Query("SELECT * FROM structures WHERE projectId = :projectId")
    fun observeStructures(projectId: Long): Flow<List<StructureEntity>>

    @Query("DELETE FROM layers WHERE projectId = :projectId")
    suspend fun deleteLayersByProject(projectId: Long)

    @Query("DELETE FROM structures WHERE projectId = :projectId")
    suspend fun deleteStructuresByProject(projectId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLayers(layers: List<LayerEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStructures(structures: List<StructureEntity>)

    @Transaction
    suspend fun replaceSection(
        projectId: Long,
        layers: List<LayerEntity>,
        structures: List<StructureEntity>
    ) {
        deleteLayersByProject(projectId)
        deleteStructuresByProject(projectId)
        if (layers.isNotEmpty()) insertLayers(layers)
        if (structures.isNotEmpty()) insertStructures(structures)
    }
}

@Dao
interface BoreholeDao {
    @Query("SELECT * FROM boreholes WHERE projectId = :projectId ORDER BY boreholeCode ASC")
    fun observeBoreholes(projectId: Long): Flow<List<BoreholeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBorehole(borehole: BoreholeEntity)

    @Delete
    suspend fun deleteBorehole(borehole: BoreholeEntity)
}

@Dao
interface GeoCatalogDao {
    @Query("SELECT * FROM geo_catalog ORDER BY category ASC, isCustom DESC, id ASC")
    fun observeAll(): Flow<List<GeoCatalogItemEntity>>

    @Query("SELECT COUNT(*) FROM geo_catalog")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<GeoCatalogItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: GeoCatalogItemEntity): Long

    @Delete
    suspend fun delete(item: GeoCatalogItemEntity)
}

@Dao
interface ClinoDao {
    @Query("SELECT * FROM clino_measurements WHERE projectId = :projectId ORDER BY recordedAtMillis DESC")
    fun observeByProject(projectId: Long): Flow<List<ClinoMeasurementEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(measurement: ClinoMeasurementEntity)

    @Delete
    suspend fun delete(measurement: ClinoMeasurementEntity)
}

@Dao
interface FieldMapDao {
    @Query("SELECT * FROM map_features WHERE projectId = :projectId ORDER BY createdAtMillis DESC")
    fun observeByProject(projectId: Long): Flow<List<MapFeatureEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(feature: MapFeatureEntity)

    @Delete
    suspend fun delete(feature: MapFeatureEntity)
}
