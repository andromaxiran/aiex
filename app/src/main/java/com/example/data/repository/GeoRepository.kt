package com.example.data.repository

import com.example.data.local.GeoLayerDatabase
import com.example.data.local.entity.*
import com.example.domain.model.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class GeoRepository(private val db: GeoLayerDatabase) {

    fun observeProjects(): Flow<List<ProjectEntity>> = db.projectDao().observeAllProjects()

    suspend fun getProject(id: Long): ProjectEntity? = db.projectDao().getProjectById(id)

    suspend fun saveProject(project: ProjectEntity): Long {
        val stamped = project.copy(updatedAtMillis = System.currentTimeMillis())
        return if (stamped.id == 0L) {
            db.projectDao().insertProject(stamped)
        } else {
            db.projectDao().updateProject(stamped)
            stamped.id
        }
    }

    suspend fun deleteProject(project: ProjectEntity) = db.projectDao().deleteProject(project)

    fun observeLayers(projectId: Long): Flow<List<GeoLayerItem>> =
        db.sectionDao().observeLayers(projectId).map { entities ->
            entities.map { e ->
                GeoLayerItem(
                    id = e.id,
                    name = e.name,
                    rockTypeName = e.rockTypeName,
                    colorHex = e.colorHex,
                    hatchPattern = runCatching { HatchPattern.valueOf(e.hatchPattern) }.getOrDefault(HatchPattern.SOLID),
                    thicknessMeters = e.thicknessMeters,
                    topDepthMeters = e.topDepthMeters,
                    dipAngleDeg = e.dipAngleDeg,
                    strikeAzimuthDeg = e.strikeAzimuthDeg,
                    isVisible = e.isVisible,
                    orderIndex = e.orderIndex,
                    points = GeoJsonCodec.decodePoints(e.pointsJson),
                    notes = e.notes
                )
            }
        }

    fun observeStructures(projectId: Long): Flow<List<GeoStructureItem>> =
        db.sectionDao().observeStructures(projectId).map { entities ->
            entities.map { e ->
                GeoStructureItem(
                    id = e.id,
                    name = e.name,
                    kind = runCatching { StructureKind.valueOf(e.kind) }.getOrDefault(StructureKind.NORMAL_FAULT),
                    colorHex = e.colorHex,
                    dipAngleDeg = e.dipAngleDeg,
                    points = GeoJsonCodec.decodePoints(e.pointsJson),
                    isVisible = e.isVisible
                )
            }
        }

    suspend fun saveSection(
        projectId: Long,
        layers: List<GeoLayerItem>,
        structures: List<GeoStructureItem>
    ) {
        val layerEntities = layers.mapIndexed { idx, l ->
            LayerEntity(
                id = l.id,
                projectId = projectId,
                name = l.name,
                rockTypeName = l.rockTypeName,
                colorHex = l.colorHex,
                hatchPattern = l.hatchPattern.name,
                thicknessMeters = l.thicknessMeters,
                topDepthMeters = l.topDepthMeters,
                dipAngleDeg = l.dipAngleDeg,
                strikeAzimuthDeg = l.strikeAzimuthDeg,
                isVisible = l.isVisible,
                orderIndex = idx,
                pointsJson = GeoJsonCodec.encodePoints(l.points),
                notes = l.notes
            )
        }
        val structureEntities = structures.map { s ->
            StructureEntity(
                id = s.id,
                projectId = projectId,
                name = s.name,
                kind = s.kind.name,
                colorHex = s.colorHex,
                dipAngleDeg = s.dipAngleDeg,
                pointsJson = GeoJsonCodec.encodePoints(s.points),
                isVisible = s.isVisible
            )
        }
        db.sectionDao().replaceSection(projectId, layerEntities, structureEntities)
        db.projectDao().touchProject(projectId)
    }

    fun observeBoreholes(projectId: Long): Flow<List<BoreholeData>> =
        db.boreholeDao().observeBoreholes(projectId).map { list ->
            list.map { e ->
                BoreholeData(
                    id = e.id,
                    projectId = e.projectId,
                    boreholeCode = e.boreholeCode,
                    eastingX = e.eastingX,
                    northingY = e.northingY,
                    elevationZ = e.elevationZ,
                    totalDepthM = e.totalDepthM,
                    inclinationDeg = e.inclinationDeg,
                    azimuthDeg = e.azimuthDeg,
                    intervals = GeoJsonCodec.decodeIntervals(e.intervalsJson),
                    samples = GeoJsonCodec.decodeSamples(e.samplesJson)
                )
            }
        }

    suspend fun upsertBorehole(b: BoreholeData) {
        db.boreholeDao().upsertBorehole(
            BoreholeEntity(
                id = b.id,
                projectId = b.projectId,
                boreholeCode = b.boreholeCode,
                eastingX = b.eastingX,
                northingY = b.northingY,
                elevationZ = b.elevationZ,
                totalDepthM = b.totalDepthM,
                inclinationDeg = b.inclinationDeg,
                azimuthDeg = b.azimuthDeg,
                intervalsJson = GeoJsonCodec.encodeIntervals(b.intervals),
                samplesJson = GeoJsonCodec.encodeSamples(b.samples)
            )
        )
    }

    suspend fun deleteBorehole(b: BoreholeData) {
        db.boreholeDao().deleteBorehole(
            BoreholeEntity(
                id = b.id,
                projectId = b.projectId,
                boreholeCode = b.boreholeCode,
                eastingX = b.eastingX,
                northingY = b.northingY,
                elevationZ = b.elevationZ,
                totalDepthM = b.totalDepthM,
                inclinationDeg = b.inclinationDeg,
                azimuthDeg = b.azimuthDeg,
                intervalsJson = "",
                samplesJson = ""
            )
        )
    }

    fun observeCatalog(): Flow<List<GeoCatalogItemEntity>> = db.geoCatalogDao().observeAll()

    suspend fun seedCatalogIfEmpty() {
        if (db.geoCatalogDao().count() == 0) {
            db.geoCatalogDao().insertAll(GeoCatalogSeeder.defaultItems())
        }
    }

    suspend fun addCustomCatalogItem(item: GeoCatalogItemEntity) {
        db.geoCatalogDao().insert(item.copy(isCustom = true))
    }

    suspend fun deleteCatalogItem(item: GeoCatalogItemEntity) {
        db.geoCatalogDao().delete(item)
    }

    fun observeClinoMeasurements(projectId: Long): Flow<List<ClinoMeasurementEntity>> =
        db.clinoDao().observeByProject(projectId)

    suspend fun saveClinoMeasurement(measurement: ClinoMeasurementEntity) {
        db.clinoDao().insert(measurement)
    }

    suspend fun deleteClinoMeasurement(measurement: ClinoMeasurementEntity) {
        db.clinoDao().delete(measurement)
    }

    fun observeMapFeatures(projectId: Long): Flow<List<FieldMapFeature>> =
        db.fieldMapDao().observeByProject(projectId).map { list ->
            list.map { e ->
                FieldMapFeature(
                    id = e.id,
                    projectId = e.projectId,
                    name = e.name,
                    type = runCatching { MapFeatureType.valueOf(e.featureType) }.getOrDefault(MapFeatureType.POINT),
                    colorHex = e.colorHex,
                    coordinates = GeoJsonCodec.decodeLatLonPoints(e.coordinatesJson),
                    notes = e.notes,
                    createdAtMillis = e.createdAtMillis,
                    photoPaths = GeoJsonCodec.decodeStringList(e.photosJson)
                )
            }
        }

    suspend fun upsertMapFeature(feature: FieldMapFeature) {
        db.fieldMapDao().upsert(
            MapFeatureEntity(
                id = feature.id,
                projectId = feature.projectId,
                name = feature.name,
                featureType = feature.type.name,
                colorHex = feature.colorHex,
                coordinatesJson = GeoJsonCodec.encodeLatLonPoints(feature.coordinates),
                notes = feature.notes,
                createdAtMillis = feature.createdAtMillis,
                photosJson = GeoJsonCodec.encodeStringList(feature.photoPaths)
            )
        )
    }

    suspend fun deleteMapFeature(feature: FieldMapFeature) {
        db.fieldMapDao().delete(
            MapFeatureEntity(
                id = feature.id,
                projectId = feature.projectId,
                name = feature.name,
                featureType = feature.type.name,
                colorHex = feature.colorHex,
                coordinatesJson = "",
                notes = feature.notes,
                createdAtMillis = feature.createdAtMillis,
                photosJson = "[]"
            )
        )
    }

    suspend fun ensureDefaultSampleProject(): Long {
        val existingId = db.projectDao().getLatestProjectId()
        if (existingId != null) return existingId

        val id = saveProject(
            ProjectEntity(
                name = "مقطع اکتشافی مس سرچشمه (نمونه)",
                regionName = "پهنه کرمان",
                description = "مقطع زمین‌شناسی پایه شامل واحد آندزیتی، توده گرانودیوریتی و گسل راندگی",
                scaleDenominator = 1000
            )
        )
        val sampleLayers = listOf(
            GeoLayerItem(
                name = "آندزیت سطحی",
                rockTypeName = "آندزیت",
                colorHex = 0xFF78909C,
                hatchPattern = HatchPattern.CROSSES,
                thicknessMeters = 45f,
                topDepthMeters = 0f,
                dipAngleDeg = 12f,
                strikeAzimuthDeg = 85f,
                orderIndex = 0,
                points = listOf(
                    GeoPoint2D(40f, 120f), GeoPoint2D(360f, 100f), GeoPoint2D(760f, 130f),
                    GeoPoint2D(760f, 220f), GeoPoint2D(360f, 195f), GeoPoint2D(40f, 210f)
                )
            ),
            GeoLayerItem(
                name = "واحد آهکی میانی",
                rockTypeName = "سنگ آهک",
                colorHex = 0xFF64B5F6,
                hatchPattern = HatchPattern.BRICK,
                thicknessMeters = 60f,
                topDepthMeters = 45f,
                dipAngleDeg = 18f,
                strikeAzimuthDeg = 90f,
                orderIndex = 1,
                points = listOf(
                    GeoPoint2D(40f, 210f), GeoPoint2D(360f, 195f), GeoPoint2D(760f, 220f),
                    GeoPoint2D(760f, 340f), GeoPoint2D(360f, 310f), GeoPoint2D(40f, 330f)
                )
            ),
            GeoLayerItem(
                name = "توده نفوذی گرانیتی",
                rockTypeName = "گرانیت",
                colorHex = 0xFFE57373,
                hatchPattern = HatchPattern.CROSSES,
                thicknessMeters = 120f,
                topDepthMeters = 105f,
                dipAngleDeg = 30f,
                strikeAzimuthDeg = 110f,
                orderIndex = 2,
                points = listOf(
                    GeoPoint2D(40f, 330f), GeoPoint2D(360f, 310f), GeoPoint2D(760f, 340f),
                    GeoPoint2D(760f, 490f), GeoPoint2D(40f, 490f)
                )
            )
        )
        val sampleStructures = listOf(
            GeoStructureItem(
                name = "گسل اصلی F1",
                kind = StructureKind.REVERSE_FAULT,
                colorHex = 0xFFD32F2F,
                dipAngleDeg = 68f,
                points = listOf(GeoPoint2D(430f, 80f), GeoPoint2D(350f, 490f))
            ),
            GeoStructureItem(
                name = "زون کانه‌زایی Cu",
                kind = StructureKind.MINERALIZATION_ZONE,
                colorHex = 0xFFFFB300,
                dipAngleDeg = 45f,
                points = listOf(
                    GeoPoint2D(280f, 240f), GeoPoint2D(430f, 220f),
                    GeoPoint2D(450f, 360f), GeoPoint2D(270f, 370f)
                )
            )
        )
        saveSection(id, sampleLayers, sampleStructures)
        upsertBorehole(
            BoreholeData(
                projectId = id,
                boreholeCode = "BH-01",
                eastingX = 412520.0,
                northingY = 3314200.0,
                elevationZ = 2140.0,
                totalDepthM = 180f,
                inclinationDeg = 75f,
                azimuthDeg = 90f,
                intervals = listOf(
                    LithologyInterval(fromDepthM = 0f, toDepthM = 45f, rockName = "آندزیت", colorHex = 0xFF78909C, hatchPattern = HatchPattern.CROSSES, description = "آندزیت هوازده سطحی"),
                    LithologyInterval(fromDepthM = 45f, toDepthM = 110f, rockName = "سنگ آهک", colorHex = 0xFF64B5F6, hatchPattern = HatchPattern.BRICK, description = "آهک متبلور با رگچه کلسیت"),
                    LithologyInterval(fromDepthM = 110f, toDepthM = 180f, rockName = "گرانیت", colorHex = 0xFFE57373, hatchPattern = HatchPattern.CROSSES, description = "گرانیت دگرسان با پیریت و کالکوپیریت")
                ),
                samples = listOf(
                    AssaySample(sampleCode = "S-101", fromDepthM = 110f, toDepthM = 135f, elementName = "Cu (%)", gradeValue = 0.85f),
                    AssaySample(sampleCode = "S-102", fromDepthM = 135f, toDepthM = 160f, elementName = "Cu (%)", gradeValue = 1.42f),
                    AssaySample(sampleCode = "S-103", fromDepthM = 160f, toDepthM = 180f, elementName = "Cu (%)", gradeValue = 0.64f)
                )
            )
        )
        upsertMapFeature(
            FieldMapFeature(
                projectId = id,
                name = "رخنمون معدنی نمونه",
                type = MapFeatureType.POINT,
                colorHex = 0xFFFFB300,
                coordinates = listOf(LatLonPoint(29.9465, 55.8685)),
                notes = "نقطه برداشت صحرایی و موقعیت گمانه BH-01"
            )
        )
        upsertMapFeature(
            FieldMapFeature(
                projectId = id,
                name = "محدوده اکتشافی A1",
                type = MapFeatureType.POLYGON,
                colorHex = 0xFF00ACC1,
                coordinates = listOf(
                    LatLonPoint(29.9500, 55.8620),
                    LatLonPoint(29.9510, 55.8730),
                    LatLonPoint(29.9430, 55.8745),
                    LatLonPoint(29.9425, 55.8635)
                ),
                notes = "زون دگرسانی فیلیک و پتانسیل مس"
            )
        )
        return id
    }
}
