package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.FaultAnalysisResult
import com.example.ai.FaultAnalysisUiState
import com.example.ai.FaultFieldClues
import com.example.ai.FaultOnlineAnalysisService
import com.example.ai.OfflineFaultOpenCvAnalyzer
import com.example.ai.OfflineRockProfile
import com.example.ai.OfflineRockVisionAnalyzer
import com.example.ai.RockAnalysisResult
import com.example.ai.RockAnalysisService
import com.example.ai.RockAnalysisUiState
import com.example.ai.RockFieldClues
import com.example.data.local.GeoLayerDatabase
import com.example.data.local.entity.ClinoMeasurementEntity
import com.example.data.local.entity.GeoCatalogItemEntity
import com.example.data.local.entity.ProjectEntity
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import com.example.data.repository.GeoRepository
import com.example.domain.calc.DemGrid
import com.example.domain.calc.DemTerrainParser
import com.example.domain.calc.GeoCalculator
import com.example.domain.calc.OfflineRoadAlignmentEngine
import com.example.domain.calc.RoadAlignmentResult
import com.example.domain.calc.RoadDesignConfig
import com.example.domain.model.*
import com.example.export.GeoExporter
import com.example.export.KmlKmzImporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

@OptIn(ExperimentalCoroutinesApi::class)
class GeoViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = GeoRepository(GeoLayerDatabase.getInstance(app))

    val projects: StateFlow<List<ProjectEntity>> = repo.observeProjects()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val catalogItems: StateFlow<List<GeoCatalogItemEntity>> = repo.observeCatalog()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _currentProjectId = MutableStateFlow(1L)
    val currentProjectId: StateFlow<Long> = _currentProjectId.asStateFlow()

    val currentProject: StateFlow<ProjectEntity?> = combine(projects, _currentProjectId) { list, id ->
        list.firstOrNull { it.id == id } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _layers = MutableStateFlow<List<GeoLayerItem>>(emptyList())
    val layers: StateFlow<List<GeoLayerItem>> = _layers.asStateFlow()

    private val _structures = MutableStateFlow<List<GeoStructureItem>>(emptyList())
    val structures: StateFlow<List<GeoStructureItem>> = _structures.asStateFlow()

    val boreholes: StateFlow<List<BoreholeData>> = _currentProjectId.flatMapLatest { pid ->
        repo.observeBoreholes(pid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val clinoMeasurements: StateFlow<List<ClinoMeasurementEntity>> = _currentProjectId.flatMapLatest { pid ->
        repo.observeClinoMeasurements(pid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val mapFeatures: StateFlow<List<FieldMapFeature>> = _currentProjectId.flatMapLatest { pid ->
        repo.observeMapFeatures(pid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val isTracking = MutableStateFlow(false)
    val isTrackPaused = MutableStateFlow(false)
    val trackPoints = MutableStateFlow<List<LatLonPoint>>(emptyList())
    val trackElapsedMillis = MutableStateFlow(0L)
    private var trackTimerJob: Job? = null
    private var lastTrackTickMillis: Long = 0L

    val pendingMapFocusPoint = MutableStateFlow<LatLonPoint?>(null)
    val pendingMapStatusMessage = MutableStateFlow<String?>(null)

    private val rockAnalysisService = RockAnalysisService()
    private val _rockAnalysisState = MutableStateFlow<RockAnalysisUiState>(RockAnalysisUiState.Idle)
    val rockAnalysisState: StateFlow<RockAnalysisUiState> = _rockAnalysisState.asStateFlow()

    private val faultOnlineService = FaultOnlineAnalysisService()
    private val _faultAnalysisState = MutableStateFlow<FaultAnalysisUiState>(FaultAnalysisUiState.Idle)
    val faultAnalysisState: StateFlow<FaultAnalysisUiState> = _faultAnalysisState.asStateFlow()

    private val _demGrid = MutableStateFlow<DemGrid?>(null)
    val demGrid: StateFlow<DemGrid?> = _demGrid.asStateFlow()

    private val _roadAlignmentResult = MutableStateFlow<RoadAlignmentResult?>(null)
    val roadAlignmentResult: StateFlow<RoadAlignmentResult?> = _roadAlignmentResult.asStateFlow()

    private val _roadComputing = MutableStateFlow(false)
    val roadComputing: StateFlow<Boolean> = _roadComputing.asStateFlow()

    private val _roadErrorMessage = MutableStateFlow<String?>(null)
    val roadErrorMessage: StateFlow<String?> = _roadErrorMessage.asStateFlow()

    val toolMode = MutableStateFlow(ToolMode.DRAW_LAYER)
    val selectedLayerId = MutableStateFlow<String?>(null)
    val activeRockName = MutableStateFlow("سنگ آهک")
    val activeColorHex = MutableStateFlow(0xFF64B5F6L)
    val activeHatch = MutableStateFlow(HatchPattern.BRICK)
    val activeDipDeg = MutableStateFlow(15f)
    val activeStrikeDeg = MutableStateFlow(90f)
    val activeThicknessM = MutableStateFlow(35f)
    val activeTopDepthM = MutableStateFlow(0f)
    val activeFaultKind = MutableStateFlow(StructureKind.NORMAL_FAULT)

    private val undoStack = ArrayDeque<SectionSnapshot>()
    private val redoStack = ArrayDeque<SectionSnapshot>()
    val canUndo = MutableStateFlow(false)
    val canRedo = MutableStateFlow(false)

    private var sectionCollectJob: Job? = null
    private var autoSaveJob: Job? = null

    init {
        viewModelScope.launch {
            repo.seedCatalogIfEmpty()
            val defaultId = repo.ensureDefaultSampleProject()
            selectProject(defaultId)
        }
    }

    fun selectProject(projectId: Long) {
        _currentProjectId.value = projectId
        undoStack.clear()
        redoStack.clear()
        refreshUndoState()
        sectionCollectJob?.cancel()
        sectionCollectJob = viewModelScope.launch {
            combine(
                repo.observeLayers(projectId),
                repo.observeStructures(projectId)
            ) { l, s -> l to s }.collectLatest { (l, s) ->
                _layers.value = l
                _structures.value = s
            }
        }
    }

    fun createProject(name: String, region: String, desc: String, scale: Int) {
        viewModelScope.launch {
            val id = repo.saveProject(
                ProjectEntity(
                    name = name.ifBlank { "پروژه جدید" },
                    regionName = region.ifBlank { "عمومی" },
                    description = desc,
                    scaleDenominator = scale.coerceAtLeast(100)
                )
            )
            selectProject(id)
        }
    }

    fun deleteProject(project: ProjectEntity) {
        viewModelScope.launch {
            repo.deleteProject(project)
        }
    }

    fun updateProjectScale(scale: Int) {
        val cur = currentProject.value ?: return
        viewModelScope.launch {
            repo.saveProject(cur.copy(scaleDenominator = scale.coerceAtLeast(50)))
        }
    }

    fun recordUndoSnapshot() {
        pushSnapshot()
    }

    private fun pushSnapshot() {
        undoStack.addLast(SectionSnapshot(_layers.value, _structures.value))
        if (undoStack.size > 40) undoStack.removeFirst()
        redoStack.clear()
        refreshUndoState()
    }

    private fun refreshUndoState() {
        canUndo.value = undoStack.isNotEmpty()
        canRedo.value = redoStack.isNotEmpty()
    }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(SectionSnapshot(_layers.value, _structures.value))
        _layers.value = prev.layers
        _structures.value = prev.structures
        refreshUndoState()
        scheduleAutoSave()
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(SectionSnapshot(_layers.value, _structures.value))
        _layers.value = next.layers
        _structures.value = next.structures
        refreshUndoState()
        scheduleAutoSave()
    }

    fun addLayerFromPoints(points: List<GeoPoint2D>) {
        pushSnapshot()
        val idx = _layers.value.size
        val newLayer = GeoLayerItem(
            name = "${activeRockName.value} #${idx + 1}",
            rockTypeName = activeRockName.value,
            colorHex = activeColorHex.value,
            hatchPattern = activeHatch.value,
            thicknessMeters = activeThicknessM.value,
            topDepthMeters = activeTopDepthM.value,
            dipAngleDeg = activeDipDeg.value,
            strikeAzimuthDeg = activeStrikeDeg.value,
            orderIndex = idx,
            points = points
        )
        _layers.value = _layers.value + newLayer
        selectedLayerId.value = newLayer.id
        scheduleAutoSave()
    }

    fun addStructureFromPoints(points: List<GeoPoint2D>, kind: StructureKind) {
        pushSnapshot()
        val effectiveKind = if (kind == StructureKind.NORMAL_FAULT) activeFaultKind.value else kind
        val color = when (effectiveKind) {
            StructureKind.NORMAL_FAULT, StructureKind.REVERSE_FAULT, StructureKind.STRIKE_SLIP_FAULT -> 0xFFD32F2F
            StructureKind.ANTICLINE, StructureKind.SYNCLINE -> 0xFF1565C0
            StructureKind.ALTERATION_ZONE -> 0xFFAB47BC
            StructureKind.MINERALIZATION_ZONE -> 0xFFFFB300
        }
        val st = GeoStructureItem(
            name = "${effectiveKind.titleFa} ${_structures.value.size + 1}",
            kind = effectiveKind,
            colorHex = color,
            dipAngleDeg = activeDipDeg.value,
            points = points
        )
        _structures.value = _structures.value + st
        scheduleAutoSave()
    }

    fun updateLayerVertex(layerId: String, vertexIdx: Int, newPoint: GeoPoint2D) {
        _layers.value = _layers.value.map { l ->
            if (l.id == layerId && vertexIdx in l.points.indices) {
                val updated = l.points.toMutableList().also { it[vertexIdx] = newPoint }
                l.copy(points = updated)
            } else l
        }
        scheduleAutoSave()
    }

    fun toggleLayerVisibility(layerId: String) {
        pushSnapshot()
        _layers.value = _layers.value.map { if (it.id == layerId) it.copy(isVisible = !it.isVisible) else it }
        scheduleAutoSave()
    }

    fun moveLayer(layerId: String, delta: Int) {
        val list = _layers.value.toMutableList()
        val idx = list.indexOfFirst { it.id == layerId }
        val target = idx + delta
        if (idx in list.indices && target in list.indices) {
            pushSnapshot()
            val item = list.removeAt(idx)
            list.add(target, item)
            _layers.value = list.mapIndexed { i, l -> l.copy(orderIndex = i) }
            scheduleAutoSave()
        }
    }

    fun deleteLayer(layerId: String) {
        pushSnapshot()
        _layers.value = _layers.value.filterNot { it.id == layerId }
        if (selectedLayerId.value == layerId) selectedLayerId.value = null
        scheduleAutoSave()
    }

    fun updateLayerProperties(updated: GeoLayerItem) {
        pushSnapshot()
        _layers.value = _layers.value.map { if (it.id == updated.id) updated else it }
        scheduleAutoSave()
    }

    fun deleteStructure(structureId: String) {
        pushSnapshot()
        _structures.value = _structures.value.filterNot { it.id == structureId }
        scheduleAutoSave()
    }

    fun saveNow() {
        autoSaveJob?.cancel()
        val pid = _currentProjectId.value
        viewModelScope.launch {
            repo.saveSection(pid, _layers.value, _structures.value)
        }
    }

    fun recordClinoMeasurement(
        label: String,
        dipDeg: Float,
        dipDirectionDeg: Float,
        strikeDeg: Float,
        applyToEditor: Boolean = true,
        latitude: Double? = null,
        longitude: Double? = null,
        altitudeM: Double? = null,
        gpsAccuracyM: Float? = null,
        alsoSaveOnMap: Boolean = false
    ) {
        val pid = _currentProjectId.value
        val resolvedLabel = label.ifBlank { activeRockName.value }
        val entity = ClinoMeasurementEntity(
            id = UUID.randomUUID().toString(),
            projectId = pid,
            label = resolvedLabel,
            dipDeg = dipDeg,
            dipDirectionDeg = dipDirectionDeg,
            strikeDeg = strikeDeg,
            latitude = latitude,
            longitude = longitude,
            altitudeM = altitudeM,
            gpsAccuracyM = gpsAccuracyM
        )
        viewModelScope.launch {
            repo.saveClinoMeasurement(entity)
            if (alsoSaveOnMap && latitude != null && longitude != null) {
                val mapNote = buildString {
                    append("شیب (Dip): ${"%.1f".format(dipDeg)}°\n")
                    append("امتداد (Strike): ${"%.0f".format(strikeDeg)}°\n")
                    append("جهت شیب (Dip Dir): ${"%.0f".format(dipDirectionDeg)}°")
                    altitudeM?.let { append("\nارتفاع: ${"%.0f".format(it)} متر") }
                    gpsAccuracyM?.let { append(" (دقت ±${"%.0f".format(it)}m)") }
                }
                repo.upsertMapFeature(
                    FieldMapFeature(
                        projectId = pid,
                        name = "$resolvedLabel (${"%.0f".format(strikeDeg)}°/${"%.0f".format(dipDeg)}°)",
                        type = MapFeatureType.POINT,
                        colorHex = 0xFFD84315L,
                        coordinates = listOf(LatLonPoint(latitude, longitude)),
                        notes = mapNote
                    )
                )
                pendingMapFocusPoint.value = LatLonPoint(latitude, longitude)
                pendingMapStatusMessage.value = "موقعیت لایه $resolvedLabel روی نقشه ثبت شد."
            }
        }
        if (applyToEditor) {
            applyClinoToEditor(dipDeg, strikeDeg)
        }
    }

    fun focusMapOnPoint(point: LatLonPoint, message: String? = null) {
        pendingMapFocusPoint.value = point
        if (!message.isNullOrBlank()) {
            pendingMapStatusMessage.value = message
        }
    }

    fun saveClinoMeasurementToMap(measurement: ClinoMeasurementEntity) {
        val lat = measurement.latitude ?: return
        val lon = measurement.longitude ?: return
        val pt = LatLonPoint(lat, lon)
        val pid = measurement.projectId
        viewModelScope.launch {
            val mapNote = buildString {
                append("شیب (Dip): ${"%.1f".format(measurement.dipDeg)}°\n")
                append("امتداد (Strike): ${"%.0f".format(measurement.strikeDeg)}°\n")
                append("جهت شیب: ${"%.0f".format(measurement.dipDirectionDeg)}°")
                measurement.altitudeM?.let { append("\nارتفاع: ${"%.0f".format(it)} متر") }
            }
            repo.upsertMapFeature(
                FieldMapFeature(
                    projectId = pid,
                    name = "${measurement.label} (${"%.0f".format(measurement.strikeDeg)}°/${"%.0f".format(measurement.dipDeg)}°)",
                    type = MapFeatureType.POINT,
                    colorHex = 0xFFD84315L,
                    coordinates = listOf(pt),
                    notes = mapNote
                )
            )
            pendingMapFocusPoint.value = pt
            pendingMapStatusMessage.value = "نقطه شیب و امتداد ${measurement.label} روی نقشه ثبت شد."
        }
    }

    fun applyClinoToEditor(dipDeg: Float, strikeDeg: Float) {
        activeDipDeg.value = dipDeg.coerceIn(0f, 90f)
        activeStrikeDeg.value = ((strikeDeg % 360f) + 360f) % 360f
        val selId = selectedLayerId.value
        if (selId != null) {
            val target = _layers.value.firstOrNull { it.id == selId }
            if (target != null) {
                updateLayerProperties(
                    target.copy(
                        dipAngleDeg = activeDipDeg.value,
                        strikeAzimuthDeg = activeStrikeDeg.value
                    )
                )
            }
        }
    }

    fun deleteClinoMeasurement(measurement: ClinoMeasurementEntity) {
        viewModelScope.launch { repo.deleteClinoMeasurement(measurement) }
    }

    fun saveMapFeature(
        name: String,
        type: MapFeatureType,
        colorHex: Long,
        coordinates: List<LatLonPoint>,
        notes: String = "",
        existingId: String? = null,
        photoPaths: List<String>? = null
    ) {
        if (coordinates.isEmpty()) return
        val pid = _currentProjectId.value
        val existing = existingId?.let { id -> mapFeatures.value.firstOrNull { it.id == id } }
        val fallbackName = when (type) {
            MapFeatureType.POINT -> "نقطه ${mapFeatures.value.count { it.type == MapFeatureType.POINT } + 1}"
            MapFeatureType.POLYLINE -> "مسیر ${mapFeatures.value.count { it.type == MapFeatureType.POLYLINE } + 1}"
            MapFeatureType.POLYGON -> "چندضلعی ${mapFeatures.value.count { it.type == MapFeatureType.POLYGON } + 1}"
            MapFeatureType.TRACK -> "ترک ${mapFeatures.value.count { it.type == MapFeatureType.TRACK } + 1}"
        }
        viewModelScope.launch {
            repo.upsertMapFeature(
                FieldMapFeature(
                    id = existingId ?: UUID.randomUUID().toString(),
                    projectId = existing?.projectId ?: pid,
                    name = name.ifBlank { fallbackName },
                    type = type,
                    colorHex = colorHex,
                    coordinates = coordinates,
                    notes = notes,
                    createdAtMillis = existing?.createdAtMillis ?: System.currentTimeMillis(),
                    photoPaths = photoPaths ?: existing?.photoPaths ?: emptyList()
                )
            )
        }
    }

    fun updateMapFeature(updated: FieldMapFeature) {
        if (updated.coordinates.isEmpty()) return
        viewModelScope.launch {
            repo.upsertMapFeature(updated)
        }
    }

    fun attachPhotoToMapFeature(
        context: Context,
        featureId: String,
        sourceUri: Uri,
        onDone: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            runCatching {
                val targetFeature = mapFeatures.value.firstOrNull { it.id == featureId }
                    ?: error("عارضه مورد نظر یافت نشد.")
                val savedPath = withContext(Dispatchers.IO) {
                    saveScaledPhotoToInternal(context, sourceUri)
                }
                repo.upsertMapFeature(
                    targetFeature.copy(photoPaths = targetFeature.photoPaths + savedPath)
                )
            }.onSuccess {
                onDone(true, "عکس به عارضه اضافه شد.")
            }.onFailure { err ->
                onDone(false, "خطا در افزودن عکس: ${err.localizedMessage ?: "ناموفق"}")
            }
        }
    }

    fun removePhotoFromMapFeature(featureId: String, photoPath: String) {
        viewModelScope.launch {
            val targetFeature = mapFeatures.value.firstOrNull { it.id == featureId } ?: return@launch
            val updated = targetFeature.copy(photoPaths = targetFeature.photoPaths.filterNot { it == photoPath })
            repo.upsertMapFeature(updated)
            withContext(Dispatchers.IO) {
                runCatching { File(photoPath).delete() }
            }
        }
    }

    private fun saveScaledPhotoToInternal(context: Context, uri: Uri): String {
        val dir = File(context.filesDir, "feature_photos").apply { if (!exists()) mkdirs() }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        } ?: error("تصویر قابل خواندن نیست.")

        val maxDim = 1600
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxDim || bounds.outHeight / sampleSize > maxDim) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bmp = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: error("خطا در پردازش تصویر.")

        val dest = File(dir, "photo_${UUID.randomUUID()}.jpg")
        FileOutputStream(dest).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 86, out)
        }
        bmp.recycle()
        return dest.absolutePath
    }

    fun deleteMapFeature(feature: FieldMapFeature) {
        viewModelScope.launch {
            repo.deleteMapFeature(feature)
            withContext(Dispatchers.IO) {
                feature.photoPaths.forEach { path -> runCatching { File(path).delete() } }
            }
        }
    }

    fun startTrack() {
        trackPoints.value = emptyList()
        trackElapsedMillis.value = 0L
        isTrackPaused.value = false
        isTracking.value = true
        startTrackTimer()
    }

    fun pauseOrResumeTrack() {
        if (!isTracking.value) return
        val pausing = !isTrackPaused.value
        isTrackPaused.value = pausing
        if (pausing) {
            trackTimerJob?.cancel()
        } else {
            startTrackTimer()
        }
    }

    fun appendTrackPoint(lat: Double, lon: Double, minStepMeters: Double = 3.0) {
        if (!isTracking.value || isTrackPaused.value) return
        val current = trackPoints.value
        val last = current.lastOrNull()
        if (last != null) {
            val dist = GeoCalculator.haversineMeters(last.lat, last.lon, lat, lon)
            if (dist < minStepMeters) return
        }
        trackPoints.value = current + LatLonPoint(lat, lon)
    }

    fun cancelTrack() {
        trackTimerJob?.cancel()
        isTracking.value = false
        isTrackPaused.value = false
        trackPoints.value = emptyList()
        trackElapsedMillis.value = 0L
    }

    fun finishAndSaveTrack(name: String, colorHex: Long, notes: String) {
        val pts = trackPoints.value
        if (pts.size >= 2) {
            saveMapFeature(
                name = name,
                type = MapFeatureType.TRACK,
                colorHex = colorHex,
                coordinates = pts,
                notes = notes
            )
        }
        cancelTrack()
    }

    private fun startTrackTimer() {
        trackTimerJob?.cancel()
        lastTrackTickMillis = System.currentTimeMillis()
        trackTimerJob = viewModelScope.launch {
            while (true) {
                delay(1000)
                val now = System.currentTimeMillis()
                if (isTracking.value && !isTrackPaused.value) {
                    trackElapsedMillis.value += (now - lastTrackTickMillis).coerceAtLeast(0L)
                }
                lastTrackTickMillis = now
            }
        }
    }

    private fun scheduleAutoSave() {
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            delay(650)
            repo.saveSection(_currentProjectId.value, _layers.value, _structures.value)
        }
    }

    fun saveBorehole(b: BoreholeData) {
        viewModelScope.launch {
            repo.upsertBorehole(b.copy(projectId = _currentProjectId.value))
        }
    }

    fun deleteBorehole(b: BoreholeData) {
        viewModelScope.launch { repo.deleteBorehole(b) }
    }

    fun addCatalogItem(item: GeoCatalogItemEntity) {
        viewModelScope.launch { repo.addCustomCatalogItem(item) }
    }

    fun deleteCatalogItem(item: GeoCatalogItemEntity) {
        viewModelScope.launch { repo.deleteCatalogItem(item) }
    }

    fun restoreProjectFromJsonUri(context: Context, uri: Uri, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("فایل قابل خواندن نیست")
                val root = JSONObject(raw)
                val newId = repo.saveProject(
                    ProjectEntity(
                        name = root.optString("projectName", "پروژه بازیابی‌شده"),
                        regionName = root.optString("regionName", "نامشخص"),
                        description = root.optString("description", ""),
                        scaleDenominator = root.optInt("scaleDenominator", 1000)
                    )
                )
                val layersArr = root.optJSONArray("layers")
                val loadedLayers = buildList {
                    if (layersArr != null) {
                        for (i in 0 until layersArr.length()) {
                            val o = layersArr.getJSONObject(i)
                            add(
                                GeoLayerItem(
                                    name = o.getString("name"),
                                    rockTypeName = o.getString("rock"),
                                    colorHex = o.getLong("color"),
                                    hatchPattern = runCatching { HatchPattern.valueOf(o.getString("hatch")) }.getOrDefault(HatchPattern.SOLID),
                                    thicknessMeters = o.getDouble("thickness").toFloat(),
                                    topDepthMeters = o.getDouble("topDepth").toFloat(),
                                    dipAngleDeg = o.getDouble("dip").toFloat(),
                                    strikeAzimuthDeg = o.getDouble("strike").toFloat(),
                                    orderIndex = i,
                                    points = GeoJsonCodec.decodePoints(o.getString("points"))
                                )
                            )
                        }
                    }
                }
                val stArr = root.optJSONArray("structures")
                val loadedStructures = buildList {
                    if (stArr != null) {
                        for (i in 0 until stArr.length()) {
                            val o = stArr.getJSONObject(i)
                            add(
                                GeoStructureItem(
                                    name = o.getString("name"),
                                    kind = runCatching { StructureKind.valueOf(o.getString("kind")) }.getOrDefault(StructureKind.NORMAL_FAULT),
                                    colorHex = o.getLong("color"),
                                    dipAngleDeg = o.getDouble("dip").toFloat(),
                                    points = GeoJsonCodec.decodePoints(o.getString("points"))
                                )
                            )
                        }
                    }
                }
                repo.saveSection(newId, loadedLayers, loadedStructures)

                val bhArr = root.optJSONArray("boreholes")
                if (bhArr != null) {
                    for (i in 0 until bhArr.length()) {
                        val o = bhArr.getJSONObject(i)
                        repo.upsertBorehole(
                            BoreholeData(
                                projectId = newId,
                                boreholeCode = o.getString("code"),
                                eastingX = o.getDouble("x"),
                                northingY = o.getDouble("y"),
                                elevationZ = o.getDouble("z"),
                                totalDepthM = o.getDouble("depth").toFloat(),
                                inclinationDeg = o.getDouble("inc").toFloat(),
                                azimuthDeg = o.getDouble("az").toFloat(),
                                intervals = GeoJsonCodec.decodeIntervals(o.optString("intervals", "")),
                                samples = GeoJsonCodec.decodeSamples(o.optString("samples", ""))
                            )
                        )
                    }
                }
                selectProject(newId)
            }.onSuccess {
                onDone(true, "پروژه با موفقیت بازیابی شد.")
            }.onFailure {
                onDone(false, "خطا در بازیابی: ${it.localizedMessage}")
            }
        }
    }

    fun consumePendingMapFocus() {
        pendingMapFocusPoint.value = null
    }

    fun consumePendingMapStatus() {
        pendingMapStatusMessage.value = null
    }

    fun importKmlOrKmzUri(
        context: Context,
        uri: Uri,
        onDone: ((Boolean, String, LatLonPoint?) -> Unit)? = null
    ) {
        viewModelScope.launch {
            runCatching {
                val pid = _currentProjectId.value.takeIf { it > 0L } ?: repo.ensureDefaultSampleProject()
                val imported = withContext(Dispatchers.IO) {
                    KmlKmzImporter.readFeaturesFromUri(context, uri, pid)
                }
                imported.forEach { repo.upsertMapFeature(it) }
                val firstPt = imported.firstOrNull()?.coordinates?.firstOrNull()
                val msg = "${imported.size} عارضه از فایل KML/KMZ با موفقیت وارد نقشه شد."
                pendingMapStatusMessage.value = msg
                if (firstPt != null) {
                    pendingMapFocusPoint.value = firstPt
                }
                msg to firstPt
            }.onSuccess { (msg, firstPt) ->
                onDone?.invoke(true, msg, firstPt)
            }.onFailure { err ->
                val msg = "خطا در باز کردن فایل KML/KMZ: ${err.localizedMessage ?: "فرمت نامعتبر"}"
                pendingMapStatusMessage.value = msg
                onDone?.invoke(false, msg, null)
            }
        }
    }

    fun resetRockAnalysisState() {
        _rockAnalysisState.value = RockAnalysisUiState.Idle
    }

    fun analyzeRockOffline(
        context: Context,
        uri: Uri?,
        fieldClues: RockFieldClues,
        fieldNotes: String
    ) {
        viewModelScope.launch {
            _rockAnalysisState.value = RockAnalysisUiState.Loading
            var scaledBitmap: Bitmap? = null
            try {
                if (uri != null) {
                    scaledBitmap = withContext(Dispatchers.IO) {
                        decodeScaledBitmapForAi(context, uri)
                    }
                }
                val result = withContext(Dispatchers.Default) {
                    OfflineRockVisionAnalyzer.analyzeOffline(
                        bitmap = scaledBitmap,
                        fieldClues = fieldClues,
                        fieldNotes = fieldNotes,
                        catalogItems = catalogItems.value
                    )
                }
                _rockAnalysisState.value = RockAnalysisUiState.Success(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("GeoViewModel", "Offline rock analysis failed", e)
                _rockAnalysisState.value = RockAnalysisUiState.Error(
                    e.localizedMessage ?: "خطا در پردازش آفلاین تصویر سنگ."
                )
            } finally {
                scaledBitmap?.recycle()
            }
        }
    }

    fun analyzeRockFromUri(
        context: Context,
        uri: Uri,
        fieldNotes: String,
        fieldClues: RockFieldClues = RockFieldClues()
    ) {
        viewModelScope.launch {
            _rockAnalysisState.value = RockAnalysisUiState.Loading
            var scaledBitmap: Bitmap? = null
            try {
                scaledBitmap = withContext(Dispatchers.IO) {
                    decodeScaledBitmapForAi(context, uri)
                }
                val result = rockAnalysisService.identifyRock(scaledBitmap, fieldNotes, fieldClues)
                _rockAnalysisState.value = RockAnalysisUiState.Success(result)
            } catch (e: TimeoutCancellationException) {
                Log.e("GeoViewModel", "Rock analysis timed out after fallback attempt", e)
                _rockAnalysisState.value = RockAnalysisUiState.Error(
                    "زمان تحلیل آنلاین به پایان رسید. در مناطق بدون اینترنت می‌توانید از دکمه «تحلیل آفلاین» استفاده کنید."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("GeoViewModel", "Rock analysis failed", e)
                _rockAnalysisState.value = RockAnalysisUiState.Error(
                    e.localizedMessage ?: "خطا در اتصال به سرویس آنلاین. از تحلیل آفلاین استفاده کنید."
                )
            } finally {
                scaledBitmap?.recycle()
            }
        }
    }

    fun applyIdentifiedRockToEditor(result: RockAnalysisResult) {
        activeRockName.value = result.rockNameFa
        activeColorHex.value = result.colorHex
        activeHatch.value = when (result.category) {
            "رسوبی" -> HatchPattern.BRICK
            "آذرین" -> HatchPattern.CROSSES
            "دگرگونی" -> HatchPattern.DIAGONAL
            "کانی یا رگه معدنی" -> HatchPattern.CROSS_HATCH
            else -> HatchPattern.SOLID
        }
    }

    fun applyOfflineProfileToEditor(profile: OfflineRockProfile) {
        activeRockName.value = profile.nameFa
        activeColorHex.value = profile.colorHex
        activeHatch.value = profile.hatchPattern
    }

    fun saveRockIdentificationToMap(
        context: Context,
        result: RockAnalysisResult,
        pointName: String,
        lat: Double,
        lon: Double,
        altitudeM: Double?,
        notes: String,
        attachPhotoUri: Uri?,
        focusOnMap: Boolean = true,
        onDone: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            runCatching {
                val pid = _currentProjectId.value.takeIf { it > 0L } ?: repo.ensureDefaultSampleProject()
                val photoList = if (attachPhotoUri != null) {
                    val savedPath = withContext(Dispatchers.IO) {
                        saveScaledPhotoToInternal(context, attachPhotoUri)
                    }
                    listOf(savedPath)
                } else {
                    emptyList()
                }
                val finalNotes = buildString {
                    append("${result.rockNameFa} (${result.rockNameEn}) • رده: ${result.category}")
                    if (result.dominantMinerals.isNotEmpty()) {
                        append("\nکانی‌ها: ${result.dominantMinerals.joinToString("، ")}")
                    }
                    altitudeM?.let { append("\nارتفاع: ${"%.0f".format(it)} متر") }
                    if (notes.isNotBlank()) {
                        append("\n$notes")
                    }
                }
                val pt = LatLonPoint(lat, lon)
                repo.upsertMapFeature(
                    FieldMapFeature(
                        projectId = pid,
                        name = pointName.ifBlank { result.rockNameFa },
                        type = MapFeatureType.POINT,
                        colorHex = result.colorHex,
                        coordinates = listOf(pt),
                        notes = finalNotes,
                        photoPaths = photoList
                    )
                )
                if (focusOnMap) {
                    pendingMapFocusPoint.value = pt
                    pendingMapStatusMessage.value = "موقعیت سنگ «${pointName.ifBlank { result.rockNameFa }}» روی نقشه ثبت شد."
                }
            }.onSuccess {
                onDone(true, "موقعیت سنگ با موفقیت روی نقشه ثبت شد.")
            }.onFailure { err ->
                onDone(false, "خطا در ثبت موقعیت روی نقشه: ${err.localizedMessage ?: "ناموفق"}")
            }
        }
    }

    fun saveIdentifiedRockToCatalog(result: RockAnalysisResult) {
        val cat = when (result.category) {
            "آذرین" -> GeoCatalogCategory.IGNEOUS.name
            "رسوبی" -> GeoCatalogCategory.SEDIMENTARY.name
            "دگرگونی" -> GeoCatalogCategory.METAMORPHIC.name
            else -> GeoCatalogCategory.MINERAL.name
        }
        val hatch = when (result.category) {
            "رسوبی" -> HatchPattern.BRICK.name
            "آذرین" -> HatchPattern.CROSSES.name
            "دگرگونی" -> HatchPattern.DIAGONAL.name
            else -> HatchPattern.CROSS_HATCH.name
        }
        addCatalogItem(
            GeoCatalogItemEntity(
                category = cat,
                nameFa = result.rockNameFa,
                nameEn = result.rockNameEn,
                colorHex = result.colorHex,
                hatchPattern = hatch,
                symbolCode = result.rockNameEn.take(4).uppercase().ifBlank { "ROCK" },
                description = buildString {
                    if (result.textureAndGrain.isNotBlank()) append("بافت: ${result.textureAndGrain}. ")
                    if (result.dominantMinerals.isNotEmpty()) append("کانی‌ها: ${result.dominantMinerals.joinToString("، ")}. ")
                    append(result.engineeringNotes)
                },
                isCustom = true
            )
        )
    }

    private fun decodeScaledBitmapForAi(context: Context, uri: Uri): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        } ?: error("تصویر انتخاب‌شده قابل خواندن نیست.")

        val maxDim = 1280
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxDim || bounds.outHeight / sampleSize > maxDim) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: error("خطا در بارگذاری تصویر.")
    }

    fun resetFaultAnalysisState() {
        _faultAnalysisState.value = FaultAnalysisUiState.Idle
    }

    fun analyzeFaultOffline(
        context: Context,
        uri: Uri?,
        fieldClues: FaultFieldClues,
        fieldNotes: String
    ) {
        viewModelScope.launch {
            _faultAnalysisState.value = FaultAnalysisUiState.Loading
            var scaledBitmap: Bitmap? = null
            try {
                if (uri != null) {
                    scaledBitmap = withContext(Dispatchers.IO) {
                        decodeScaledBitmapForAi(context, uri)
                    }
                }
                val result = withContext(Dispatchers.Default) {
                    OfflineFaultOpenCvAnalyzer.analyzeOffline(
                        bitmap = scaledBitmap,
                        fieldClues = fieldClues,
                        fieldNotes = fieldNotes
                    )
                }
                _faultAnalysisState.value = FaultAnalysisUiState.Success(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("GeoViewModel", "Offline fault OpenCV analysis failed", e)
                _faultAnalysisState.value = FaultAnalysisUiState.Error(
                    e.localizedMessage ?: "خطا در پردازش آفلاین OpenCV تصویر گسل."
                )
            } finally {
                scaledBitmap?.recycle()
            }
        }
    }

    fun analyzeFaultOnline(
        context: Context,
        uri: Uri,
        fieldNotes: String,
        fieldClues: FaultFieldClues = FaultFieldClues()
    ) {
        viewModelScope.launch {
            _faultAnalysisState.value = FaultAnalysisUiState.Loading
            var scaledBitmap: Bitmap? = null
            var overlayPreview: Bitmap? = null
            try {
                scaledBitmap = withContext(Dispatchers.IO) {
                    decodeScaledBitmapForAi(context, uri)
                }
                overlayPreview = withContext(Dispatchers.Default) {
                    OfflineFaultOpenCvAnalyzer.analyzeOffline(
                        bitmap = scaledBitmap,
                        fieldClues = fieldClues,
                        fieldNotes = fieldNotes
                    ).overlayBitmap
                }
                val result = faultOnlineService.identifyFault(
                    bitmap = scaledBitmap,
                    fieldNotes = fieldNotes,
                    fieldClues = fieldClues,
                    overlayBitmap = overlayPreview
                )
                overlayPreview = null
                _faultAnalysisState.value = FaultAnalysisUiState.Success(result)
            } catch (e: TimeoutCancellationException) {
                Log.e("GeoViewModel", "Online fault analysis timed out", e)
                _faultAnalysisState.value = FaultAnalysisUiState.Error(
                    "زمان تحلیل آنلاین به پایان رسید. از دکمه «تحلیل آفلاین با OpenCV» بدون نیاز به اینترنت استفاده کنید."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("GeoViewModel", "Online fault analysis failed", e)
                _faultAnalysisState.value = FaultAnalysisUiState.Error(
                    e.localizedMessage ?: "خطا در سرویس آنلاین. از تحلیل آفلاین OpenCV استفاده کنید."
                )
            } finally {
                overlayPreview?.recycle()
                scaledBitmap?.recycle()
            }
        }
    }

    fun applyIdentifiedFaultToEditor(result: FaultAnalysisResult) {
        toolMode.value = ToolMode.DRAW_FAULT
        activeDipDeg.value = result.measuredDipDeg
        activeFaultKind.value = result.structureKind
    }

    fun saveFaultIdentificationToMap(
        context: Context,
        result: FaultAnalysisResult,
        pointName: String,
        lat: Double,
        lon: Double,
        altitudeM: Double?,
        notes: String,
        attachPhotoUri: Uri?,
        focusOnMap: Boolean = true,
        onDone: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            runCatching {
                val pid = _currentProjectId.value.takeIf { it > 0L } ?: repo.ensureDefaultSampleProject()
                val photoList = if (attachPhotoUri != null) {
                    val savedPath = withContext(Dispatchers.IO) {
                        saveScaledPhotoToInternal(context, attachPhotoUri)
                    }
                    listOf(savedPath)
                } else {
                    emptyList()
                }
                val finalNotes = buildString {
                    append("${result.faultNameFa} (${result.faultNameEn})")
                    append("\nرژیم تکتونیکی: ${result.tectonicRegimeFa}")
                    append("\nشیب برآوردی صفحه گسل: ${"%.0f".format(result.measuredDipDeg)} درجه")
                    altitudeM?.let { append("\nارتفاع: ${"%.0f".format(it)} متر") }
                    if (result.displacementSummary.isNotBlank()) {
                        append("\n${result.displacementSummary}")
                    }
                    if (notes.isNotBlank()) {
                        append("\n$notes")
                    }
                }
                val pt = LatLonPoint(lat, lon)
                repo.upsertMapFeature(
                    FieldMapFeature(
                        projectId = pid,
                        name = pointName.ifBlank { result.faultNameFa },
                        type = MapFeatureType.POINT,
                        colorHex = result.colorHex,
                        coordinates = listOf(pt),
                        notes = finalNotes,
                        photoPaths = photoList
                    )
                )
                if (focusOnMap) {
                    pendingMapFocusPoint.value = pt
                    pendingMapStatusMessage.value = "موقعیت گسل «${pointName.ifBlank { result.faultNameFa }}» روی نقشه ثبت شد."
                }
            }.onSuccess {
                onDone(true, "موقعیت گسل با موفقیت روی نقشه ثبت شد.")
            }.onFailure { err ->
                onDone(false, "خطا در ثبت موقعیت گسل روی نقشه: ${err.localizedMessage ?: "ناموفق"}")
            }
        }
    }

    fun ensureCorridorDem(
        start: LatLonPoint,
        end: LatLonPoint,
        forceRegenerate: Boolean = false
    ) {
        val current = _demGrid.value
        if (!forceRegenerate && current != null && current.containsPoint(start) && current.containsPoint(end)) {
            return
        }
        if (!forceRegenerate && current?.isRealImportedDem == true) {
            return
        }
        val generated = DemTerrainParser.generateCorridorTerrainDem(
            start = start,
            end = end,
            clinoMeasurements = clinoMeasurements.value,
            mapFeatures = mapFeatures.value
        )
        _demGrid.value = generated
        _roadErrorMessage.value = null
    }

    fun resetToCorridorTerrainDem(start: LatLonPoint, end: LatLonPoint) {
        _demGrid.value = DemTerrainParser.generateCorridorTerrainDem(
            start = start,
            end = end,
            clinoMeasurements = clinoMeasurements.value,
            mapFeatures = mapFeatures.value
        )
        _roadAlignmentResult.value = null
        _roadErrorMessage.value = null
    }

    fun importDemFromUri(
        context: Context,
        uri: Uri,
        fileName: String,
        focusStart: LatLonPoint?,
        focusEnd: LatLonPoint?,
        onLoaded: (Boolean, String, DemGrid?) -> Unit
    ) {
        viewModelScope.launch {
            _roadComputing.value = true
            _roadErrorMessage.value = null
            runCatching {
                val bytes = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("فایل DEM قابل خواندن نیست.")
                }
                val refLon = focusStart?.lon ?: mapFeatures.value.firstOrNull()?.coordinates?.firstOrNull()?.lon ?: 55.87
                withContext(Dispatchers.Default) {
                    DemTerrainParser.parseDemBytes(
                        bytes = bytes,
                        fileName = fileName,
                        referenceCenterLon = refLon,
                        focusStart = focusStart,
                        focusEnd = focusEnd
                    )
                }
            }.onSuccess { grid ->
                _roadComputing.value = false
                _demGrid.value = grid
                _roadAlignmentResult.value = null
                onLoaded(true, "مدل DEM (${grid.sourceLabel}) با ابعاد ${grid.cols}×${grid.rows} بارگذاری شد.", grid)
            }.onFailure { err ->
                _roadComputing.value = false
                val msg = err.localizedMessage ?: "فرمت فایل DEM پشتیبانی نشد (.asc، .hgt، .csv/.xyz یا GeoTIFF بدون فشرده‌سازی)."
                _roadErrorMessage.value = msg
                onLoaded(false, msg, null)
            }
        }
    }

    fun computeRoadAlignment(
        start: LatLonPoint,
        end: LatLonPoint,
        config: RoadDesignConfig
    ) {
        viewModelScope.launch {
            _roadComputing.value = true
            _roadErrorMessage.value = null
            runCatching {
                val currentDem = _demGrid.value
                val activeDem = if (currentDem == null || (!currentDem.isRealImportedDem && (!currentDem.containsPoint(start) || !currentDem.containsPoint(end)))) {
                    DemTerrainParser.generateCorridorTerrainDem(
                        start = start,
                        end = end,
                        clinoMeasurements = clinoMeasurements.value,
                        mapFeatures = mapFeatures.value
                    ).also { _demGrid.value = it }
                } else {
                    currentDem
                }
                withContext(Dispatchers.Default) {
                    OfflineRoadAlignmentEngine.optimizeAlignment(
                        dem = activeDem,
                        start = start,
                        end = end,
                        config = config,
                        mapFeatures = mapFeatures.value
                    )
                }
            }.onSuccess { res ->
                _roadComputing.value = false
                _roadAlignmentResult.value = res
            }.onFailure { err ->
                _roadComputing.value = false
                _roadErrorMessage.value = err.localizedMessage ?: "خطا در محاسبه مسیر راهسازی."
            }
        }
    }

    fun saveRoadAlignmentToMap(
        routeName: String,
        result: RoadAlignmentResult,
        focusOnMap: Boolean = true,
        onDone: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            runCatching {
                val pid = _currentProjectId.value.takeIf { it > 0L } ?: repo.ensureDefaultSampleProject()
                val latLons = result.pathPoints.map { LatLonPoint(it.lat, it.lon) }
                require(latLons.size >= 2) { "مسیر معتبر برای ثبت روی نقشه وجود ندارد." }
                val cleanName = routeName.ifBlank { "مسیر بهینه راهسازی" }
                val notes = buildString {
                    append(result.aiEngineeringSummaryFa)
                    append("\nحداکثر شیب: ${"%.1f".format(result.maxGradePercent)}% | شیب میانگین: ${"%.1f".format(result.avgGradePercent)}%")
                    append("\nحجم تقریبی عملیات خاکی: ${"%.0f".format(result.estimatedEarthworkM3)} مترمکعب")
                    if (result.aiRecommendationsFa.isNotEmpty()) {
                        append("\nتوصیه AI: ${result.aiRecommendationsFa.first()}")
                    }
                }
                repo.upsertMapFeature(
                    FieldMapFeature(
                        projectId = pid,
                        name = "$cleanName (شروع A)",
                        type = MapFeatureType.POINT,
                        colorHex = 0xFF2E7D32L,
                        coordinates = listOf(latLons.first()),
                        notes = "شروع مسیر راهسازی • ارتفاع ${"%.0f".format(result.pathPoints.first().elevationM)} متر"
                    )
                )
                repo.upsertMapFeature(
                    FieldMapFeature(
                        projectId = pid,
                        name = "$cleanName (مقصد B)",
                        type = MapFeatureType.POINT,
                        colorHex = 0xFFC62828L,
                        coordinates = listOf(latLons.last()),
                        notes = "مقصد مسیر راهسازی • ارتفاع ${"%.0f".format(result.pathPoints.last().elevationM)} متر"
                    )
                )
                repo.upsertMapFeature(
                    FieldMapFeature(
                        projectId = pid,
                        name = cleanName,
                        type = MapFeatureType.POLYLINE,
                        colorHex = 0xFFFF6F00L,
                        coordinates = latLons,
                        notes = notes
                    )
                )
                if (focusOnMap) {
                    val mid = latLons[latLons.size / 2]
                    pendingMapFocusPoint.value = mid
                    pendingMapStatusMessage.value = "مسیر بهینه «$cleanName» با طول ${"%.0f".format(result.totalLength3DM)} متر روی نقشه ثبت شد."
                }
            }.onSuccess {
                onDone(true, "مسیر راهسازی روی نقشه ثبت شد.")
            }.onFailure { err ->
                onDone(false, "خطا در ثبت مسیر روی نقشه: ${err.localizedMessage ?: "ناموفق"}")
            }
        }
    }

    fun exportRoadAlignmentKml(
        context: Context,
        routeName: String,
        result: RoadAlignmentResult,
        shareAfterSave: Boolean,
        onDone: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            runCatching {
                val proj = currentProject.value ?: ProjectEntity(name = "زمین‌لایه", regionName = "کریدور", description = "")
                val file = withContext(Dispatchers.IO) {
                    GeoExporter.exportRoadAlignmentKml(context, proj, result, routeName)
                }
                if (shareAfterSave) {
                    GeoExporter.shareFile(context, file, "application/vnd.google-earth.kml+xml")
                }
                file
            }.onSuccess { file ->
                onDone(true, "فایل KML مسیر آماده شد: ${file.name}")
            }.onFailure { err ->
                onDone(false, "خطا در ایجاد فایل KML: ${err.localizedMessage ?: "ناموفق"}")
            }
        }
    }
}
