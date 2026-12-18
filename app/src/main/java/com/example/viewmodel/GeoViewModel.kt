package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.GeoLayerDatabase
import com.example.data.local.entity.ClinoMeasurementEntity
import com.example.data.local.entity.GeoCatalogItemEntity
import com.example.data.local.entity.ProjectEntity
import java.util.UUID
import com.example.data.repository.GeoRepository
import com.example.domain.calc.GeoCalculator
import com.example.domain.model.*
import com.example.export.KmlKmzImporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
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

    val toolMode = MutableStateFlow(ToolMode.DRAW_LAYER)
    val selectedLayerId = MutableStateFlow<String?>(null)
    val activeRockName = MutableStateFlow("سنگ آهک")
    val activeColorHex = MutableStateFlow(0xFF64B5F6L)
    val activeHatch = MutableStateFlow(HatchPattern.BRICK)
    val activeDipDeg = MutableStateFlow(15f)
    val activeStrikeDeg = MutableStateFlow(90f)
    val activeThicknessM = MutableStateFlow(35f)
    val activeTopDepthM = MutableStateFlow(0f)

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
        val color = when (kind) {
            StructureKind.NORMAL_FAULT, StructureKind.REVERSE_FAULT, StructureKind.STRIKE_SLIP_FAULT -> 0xFFD32F2F
            StructureKind.ANTICLINE, StructureKind.SYNCLINE -> 0xFF1565C0
            StructureKind.ALTERATION_ZONE -> 0xFFAB47BC
            StructureKind.MINERALIZATION_ZONE -> 0xFFFFB300
        }
        val st = GeoStructureItem(
            name = "${kind.titleFa} ${_structures.value.size + 1}",
            kind = kind,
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

    fun recordClinoMeasurement(label: String, dipDeg: Float, dipDirectionDeg: Float, strikeDeg: Float, applyToEditor: Boolean = true) {
        val pid = _currentProjectId.value
        viewModelScope.launch {
            repo.saveClinoMeasurement(
                ClinoMeasurementEntity(
                    id = UUID.randomUUID().toString(),
                    projectId = pid,
                    label = label.ifBlank { activeRockName.value },
                    dipDeg = dipDeg,
                    dipDirectionDeg = dipDirectionDeg,
                    strikeDeg = strikeDeg
                )
            )
        }
        if (applyToEditor) {
            applyClinoToEditor(dipDeg, strikeDeg)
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
        existingId: String? = null
    ) {
        if (coordinates.isEmpty()) return
        val pid = _currentProjectId.value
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
                    projectId = pid,
                    name = name.ifBlank { fallbackName },
                    type = type,
                    colorHex = colorHex,
                    coordinates = coordinates,
                    notes = notes
                )
            )
        }
    }

    fun deleteMapFeature(feature: FieldMapFeature) {
        viewModelScope.launch { repo.deleteMapFeature(feature) }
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
}
