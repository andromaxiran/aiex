package com.example.ui.screens

import android.Manifest
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.calc.GeoCoordinateConverter
import com.example.domain.calc.RoadDesignConfig
import com.example.domain.calc.RoadOptimizationMode
import com.example.domain.model.FieldMapFeature
import com.example.domain.model.LatLonPoint
import com.example.location.FieldGpsHelper
import com.example.viewmodel.GeoViewModel
import java.util.Locale
import kotlin.math.roundToInt

private enum class EndpointTarget { START_A, END_B }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RoadRoutingScreen(
    vm: GeoViewModel,
    onBack: () -> Unit,
    onOpenMap: () -> Unit
) {
    val context = LocalContext.current
    val demGrid by vm.demGrid.collectAsStateWithLifecycle()
    val alignmentResult by vm.roadAlignmentResult.collectAsStateWithLifecycle()
    val isComputing by vm.roadComputing.collectAsStateWithLifecycle()
    val errorMessage by vm.roadErrorMessage.collectAsStateWithLifecycle()
    val mapFeatures by vm.mapFeatures.collectAsStateWithLifecycle()

    val pointFeatures = remember(mapFeatures) {
        mapFeatures.filter { it.coordinates.isNotEmpty() }
    }

    var startLatText by remember { mutableStateOf("29.9410") }
    var startLonText by remember { mutableStateOf("55.8590") }
    var endLatText by remember { mutableStateOf("29.9560") }
    var endLonText by remember { mutableStateOf("55.8810") }
    var routeName by remember { mutableStateOf("مسیر دسترسی بهینه") }

    var activeTapTarget by remember { mutableStateOf(EndpointTarget.START_A) }
    var mode by remember { mutableStateOf(RoadOptimizationMode.BALANCED) }
    var maxGradePercent by remember { mutableFloatStateOf(10f) }
    var roadWidthM by remember { mutableFloatStateOf(8f) }
    var avoidFaultZones by remember { mutableStateOf(true) }
    var allowSwitchbacks by remember { mutableStateOf(true) }

    var statusBanner by remember { mutableStateOf<String?>(null) }
    var pickMapFeatureFor by remember { mutableStateOf<EndpointTarget?>(null) }
    var pendingGpsTarget by remember { mutableStateOf<EndpointTarget?>(null) }

    val startPoint = remember(startLatText, startLonText) {
        LatLonPoint(
            lat = startLatText.replace(',', '.').toDoubleOrNull()?.coerceIn(-89.9, 89.9) ?: 29.9410,
            lon = startLonText.replace(',', '.').toDoubleOrNull()?.coerceIn(-179.9, 179.9) ?: 55.8590
        )
    }
    val endPoint = remember(endLatText, endLonText) {
        LatLonPoint(
            lat = endLatText.replace(',', '.').toDoubleOrNull()?.coerceIn(-89.9, 89.9) ?: 29.9560,
            lon = endLonText.replace(',', '.').toDoubleOrNull()?.coerceIn(-179.9, 179.9) ?: 55.8810
        )
    }

    LaunchedEffect(Unit) {
        vm.ensureCorridorDem(startPoint, endPoint)
    }

    fun applyEndpointCoords(target: EndpointTarget, pt: LatLonPoint) {
        val latS = String.format(Locale.US, "%.5f", pt.lat)
        val lonS = String.format(Locale.US, "%.5f", pt.lon)
        if (target == EndpointTarget.START_A) {
            startLatText = latS
            startLonText = lonS
        } else {
            endLatText = latS
            endLonText = lonS
        }
    }

    fun fetchGpsForTarget(target: EndpointTarget) {
        FieldGpsHelper.fetchCurrentGpsFix(context) { fix, err ->
            if (fix != null) {
                val pt = LatLonPoint(fix.lat, fix.lon)
                applyEndpointCoords(target, pt)
                vm.ensureCorridorDem(
                    if (target == EndpointTarget.START_A) pt else startPoint,
                    if (target == EndpointTarget.END_B) pt else endPoint
                )
                statusBanner = "نقطه ${if (target == EndpointTarget.START_A) "A" else "B"}: ${fix.formatStatusSummaryFa()}"
            } else if (!err.isNullOrBlank()) {
                statusBanner = err
            }
        }
    }

    val gpsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val ok = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        val t = pendingGpsTarget
        pendingGpsTarget = null
        if (ok && t != null) {
            fetchGpsForTarget(t)
        } else if (!ok) {
            statusBanner = "برای دریافت GPS دسترسی مکان لازم است؛ می‌توانید روی DEM ضربه بزنید یا مختصات وارد کنید."
        }
    }

    val demFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val fileName = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull() ?: uri.lastPathSegment ?: "terrain.asc"

            vm.importDemFromUri(
                context = context,
                uri = uri,
                fileName = fileName,
                focusStart = startPoint,
                focusEnd = endPoint
            ) { ok, msg, loadedGrid ->
                statusBanner = msg
                if (ok && loadedGrid != null && (!loadedGrid.containsPoint(startPoint) || !loadedGrid.containsPoint(endPoint))) {
                    // Place A and B cleanly inside the newly imported DEM area
                    val a = LatLonPoint(
                        loadedGrid.minLat + (loadedGrid.maxLat - loadedGrid.minLat) * 0.25,
                        loadedGrid.minLon + (loadedGrid.maxLon - loadedGrid.minLon) * 0.22
                    )
                    val b = LatLonPoint(
                        loadedGrid.minLat + (loadedGrid.maxLat - loadedGrid.minLat) * 0.78,
                        loadedGrid.minLon + (loadedGrid.maxLon - loadedGrid.minLon) * 0.78
                    )
                    applyEndpointCoords(EndpointTarget.START_A, a)
                    applyEndpointCoords(EndpointTarget.END_B, b)
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                    }
                },
                title = { Text("طراحی مسیر راهسازی (DEM)") },
                actions = {
                    IconButton(
                        onClick = { demFileLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.testTag("road_import_dem_button")
                    ) {
                        Icon(Icons.Default.Terrain, contentDescription = "ورود فایل DEM")
                    }
                    IconButton(
                        onClick = {
                            vm.resetToCorridorTerrainDem(startPoint, endPoint)
                            statusBanner = "مدل توپوگرافی کریدور بر اساس نقاط A و B بازتولید شد."
                        },
                        modifier = Modifier.testTag("road_reset_dem_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "بازتولید توپوگرافی کریدور")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // DEM Topographic Source & Interactive Tap Map
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "نقشه توپوگرافی ارتفاعی (DEM)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = demGrid?.sourceLabel ?: "در حال بارگذاری...",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        FilledTonalButton(
                            onClick = { demFileLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.testTag("road_import_dem_chip_button")
                        ) {
                            Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("فایل DEM")
                        }
                    }

                    DemTopographicCanvas(
                        dem = demGrid,
                        startPoint = startPoint,
                        endPoint = endPoint,
                        alignment = alignmentResult,
                        maxAllowedGradePct = maxGradePercent,
                        mapFeatures = mapFeatures,
                        onTapLocation = { tapped ->
                            applyEndpointCoords(activeTapTarget, tapped)
                            statusBanner = "موقعیت ${if (activeTapTarget == EndpointTarget.START_A) "نقطه شروع A" else "مقصد B"} روی نقشه DEM تنظیم شد."
                        }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = activeTapTarget == EndpointTarget.START_A,
                            onClick = { activeTapTarget = EndpointTarget.START_A },
                            label = { Text("لمس نقشه = شروع (A)") },
                            leadingIcon = {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFF2E7D32)))
                            },
                            modifier = Modifier.weight(1f).testTag("road_tap_mode_start")
                        )
                        FilterChip(
                            selected = activeTapTarget == EndpointTarget.END_B,
                            onClick = { activeTapTarget = EndpointTarget.END_B },
                            label = { Text("لمس نقشه = مقصد (B)") },
                            leadingIcon = {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFFC62828)))
                            },
                            modifier = Modifier.weight(1f).testTag("road_tap_mode_end")
                        )
                    }

                    Text(
                        "پشتیبانی آفلاین از فرمت‌های .asc (ESRI ASCII Grid)، .hgt (SRTM)، .csv/.xyz و GeoTIFF بدون فشرده‌سازی.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Endpoints A & B Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "مختصات مبدا (A) و مقصد (B)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )

                    EndpointRowBlock(
                        label = "نقطه شروع (A)",
                        badgeColor = Color(0xFF2E7D32),
                        latText = startLatText,
                        lonText = startLonText,
                        onLatChange = { startLatText = it },
                        onLonChange = { startLonText = it },
                        latTag = "road_start_lat_input",
                        lonTag = "road_start_lon_input",
                        gpsTag = "road_start_gps_button",
                        pickTag = "road_start_pick_button",
                        hasMapPoints = pointFeatures.isNotEmpty(),
                        onUseGps = {
                            if (FieldGpsHelper.hasLocationPermission(context)) {
                                fetchGpsForTarget(EndpointTarget.START_A)
                            } else {
                                pendingGpsTarget = EndpointTarget.START_A
                                gpsPermLauncher.launch(
                                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                                )
                            }
                        },
                        onPickFromMap = { pickMapFeatureFor = EndpointTarget.START_A }
                    )

                    HorizontalDivider()

                    EndpointRowBlock(
                        label = "نقطه مقصد (B)",
                        badgeColor = Color(0xFFC62828),
                        latText = endLatText,
                        lonText = endLonText,
                        onLatChange = { endLatText = it },
                        onLonChange = { endLonText = it },
                        latTag = "road_end_lat_input",
                        lonTag = "road_end_lon_input",
                        gpsTag = "road_end_gps_button",
                        pickTag = "road_end_pick_button",
                        hasMapPoints = pointFeatures.isNotEmpty(),
                        onUseGps = {
                            if (FieldGpsHelper.hasLocationPermission(context)) {
                                fetchGpsForTarget(EndpointTarget.END_B)
                            } else {
                                pendingGpsTarget = EndpointTarget.END_B
                                gpsPermLauncher.launch(
                                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                                )
                            }
                        },
                        onPickFromMap = { pickMapFeatureFor = EndpointTarget.END_B }
                    )
                }
            }

            // Offline AI Design Parameters Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "پارامترهای هوش مصنوعی مسیریابی آفلاین",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )

                    OutlinedTextField(
                        value = routeName,
                        onValueChange = { routeName = it },
                        label = { Text("نام مسیر برای نقشه و KML") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("road_name_input")
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        RoadOptimizationMode.entries.forEach { m ->
                            FilterChip(
                                selected = mode == m,
                                onClick = { mode = m },
                                label = { Text(m.titleFa, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("road_mode_${m.name.lowercase()}")
                            )
                        }
                    }

                    Text(
                        text = mode.subtitleFa,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Column {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("حداکثر شیب طولی مجاز جاده:", style = MaterialTheme.typography.bodySmall)
                            Text("${maxGradePercent.roundToInt()}%", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                        Slider(
                            value = maxGradePercent,
                            onValueChange = { maxGradePercent = it.roundToInt().toFloat() },
                            valueRange = 4f..18f,
                            steps = 13,
                            modifier = Modifier.testTag("road_max_grade_slider")
                        )
                    }

                    Column {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("عرض طراحی جاده (محاسبه برش/خاک‌برداری):", style = MaterialTheme.typography.bodySmall)
                            Text("${roadWidthM.roundToInt()} متر", fontWeight = FontWeight.Bold)
                        }
                        Slider(
                            value = roadWidthM,
                            onValueChange = { roadWidthM = it.roundToInt().toFloat() },
                            valueRange = 4f..16f,
                            steps = 11
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("پرهیز خودکار از گسل‌ها و زون‌های خردشده نقشه", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Switch(checked = avoidFaultZones, onCheckedChange = { avoidFaultZones = it })
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("اجازه طراحی پیچ‌های برگشتی (Switchback) در شیب تند", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Switch(checked = allowSwitchbacks, onCheckedChange = { allowSwitchbacks = it })
                    }
                }
            }

            Button(
                onClick = {
                    statusBanner = null
                    vm.computeRoadAlignment(
                        start = startPoint,
                        end = endPoint,
                        config = RoadDesignConfig(
                            mode = mode,
                            maxGradePercent = maxGradePercent,
                            roadWidthM = roadWidthM,
                            avoidFaultZones = avoidFaultZones,
                            allowSwitchbacks = allowSwitchbacks
                        )
                    )
                },
                enabled = !isComputing,
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("road_compute_button")
            ) {
                if (isComputing) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Icon(Icons.Default.Route, contentDescription = null)
                }
                Spacer(Modifier.width(8.dp))
                Text(if (isComputing) "در حال بهینه‌سازی مسیر روی DEM..." else "محاسبه بهترین مسیر با هوش مصنوعی آفلاین")
            }

            (errorMessage ?: statusBanner)?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (errorMessage != null) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (errorMessage != null) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            alignmentResult?.let { result ->
                RoadAlignmentResultCard(
                    result = result,
                    onExportKml = {
                        vm.exportRoadAlignmentKml(context, routeName, result, shareAfterSave = true) { _, msg ->
                            statusBanner = msg
                        }
                    },
                    onSaveAndShowOnMap = {
                        vm.saveRoadAlignmentToMap(routeName, result, focusOnMap = true) { ok, msg ->
                            statusBanner = msg
                            if (ok) onOpenMap()
                        }
                    },
                    onSaveOnly = {
                        vm.saveRoadAlignmentToMap(routeName, result, focusOnMap = false) { _, msg ->
                            statusBanner = msg
                        }
                    }
                )
            }

            Spacer(Modifier.navigationBarsPadding())
        }
    }

    pickMapFeatureFor?.let { target ->
        AlertDialog(
            onDismissRequest = { pickMapFeatureFor = null },
            title = { Text("انتخاب نقطه از عوارض نقشه") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    pointFeatures.forEach { feat ->
                        val firstPt = feat.coordinates.first()
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    applyEndpointCoords(target, firstPt)
                                    vm.ensureCorridorDem(
                                        if (target == EndpointTarget.START_A) firstPt else startPoint,
                                        if (target == EndpointTarget.END_B) firstPt else endPoint
                                    )
                                    pickMapFeatureFor = null
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(feat.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Text(
                                    String.format(Locale.US, "%.4f, %.4f", firstPt.lat, firstPt.lon),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pickMapFeatureFor = null }) { Text("بستن") }
            }
        )
    }
}

@Composable
private fun EndpointRowBlock(
    label: String,
    badgeColor: Color,
    latText: String,
    lonText: String,
    onLatChange: (String) -> Unit,
    onLonChange: (String) -> Unit,
    latTag: String,
    lonTag: String,
    gpsTag: String,
    pickTag: String,
    hasMapPoints: Boolean,
    onUseGps: () -> Unit,
    onPickFromMap: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(badgeColor))
                Text(label, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledTonalIconButton(onClick = onUseGps, modifier = Modifier.testTag(gpsTag)) {
                    Icon(Icons.Default.MyLocation, contentDescription = "مختصات GPS", modifier = Modifier.size(18.dp))
                }
                if (hasMapPoints) {
                    FilledTonalIconButton(onClick = onPickFromMap, modifier = Modifier.testTag(pickTag)) {
                        Icon(Icons.Default.Place, contentDescription = "انتخاب از نقشه", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = latText,
                onValueChange = onLatChange,
                label = { Text("عرض (Lat)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f).testTag(latTag)
            )
            OutlinedTextField(
                value = lonText,
                onValueChange = onLonChange,
                label = { Text("طول (Lon)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f).testTag(lonTag)
            )
        }
        val pLat = latText.replace(',', '.').toDoubleOrNull()
        val pLon = lonText.replace(',', '.').toDoubleOrNull()
        if (pLat != null && pLon != null && pLat in -80.0..84.0 && pLon in -180.0..180.0) {
            Text(
                text = GeoCoordinateConverter.latLonToUtm(pLat, pLon).formatCompact(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }
    }
}

@Composable
private fun RoadAlignmentResultCard(
    result: com.example.domain.calc.RoadAlignmentResult,
    onExportKml: () -> Unit,
    onSaveAndShowOnMap: () -> Unit,
    onSaveOnly: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("road_result_card"),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssistChip(
                    onClick = {},
                    leadingIcon = { Icon(Icons.Default.Memory, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("تحلیل هوش مصنوعی آفلاین DEM") }
                )
                AssistChip(
                    onClick = {},
                    label = { Text("امتیاز فنی ${result.suitabilityScorePercent}/100") }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RoadMetricTile(
                    title = "طول مسیر سه‌بعدی",
                    value = "${"%.0f".format(result.totalLength3DM)} m",
                    modifier = Modifier.weight(1f)
                )
                RoadMetricTile(
                    title = "حداکثر / میانگین شیب",
                    value = "${"%.1f".format(result.maxGradePercent)}% / ${"%.1f".format(result.avgGradePercent)}%",
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RoadMetricTile(
                    title = "صعود / نزول تجمعی",
                    value = "+${result.totalAscentM.toInt()}m / -${result.totalDescentM.toInt()}m",
                    modifier = Modifier.weight(1f)
                )
                RoadMetricTile(
                    title = "برآورد عملیات خاکی",
                    value = "${"%.0f".format(result.estimatedEarthworkM3)} m³",
                    modifier = Modifier.weight(1f)
                )
            }

            RoadElevationProfileCanvas(alignment = result)

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = result.aiEngineeringSummaryFa,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(10.dp)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("توصیه‌های مهندسی هوش مصنوعی:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                result.aiRecommendationsFa.forEach { rec ->
                    Text("• $rec", style = MaterialTheme.typography.bodySmall)
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onExportKml,
                    modifier = Modifier.weight(1f).testTag("road_export_kml_button")
                ) {
                    Icon(Icons.Default.IosShare, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("خروجی KML")
                }
                Button(
                    onClick = onSaveAndShowOnMap,
                    modifier = Modifier.weight(1f).testTag("road_show_on_map_button")
                ) {
                    Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("نمایش روی نقشه")
                }
            }

            FilledTonalButton(
                onClick = onSaveOnly,
                modifier = Modifier.fillMaxWidth().testTag("road_save_only_button")
            ) {
                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("ذخیره مسیر در لایه‌های نقشه پروژه")
            }
        }
    }
}

@Composable
private fun RoadMetricTile(
    title: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(2.dp))
            Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
    }
}
