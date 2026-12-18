package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.calc.GeoCalculator
import com.example.domain.calc.GeoCoordinateConverter
import com.example.domain.model.FieldMapFeature
import com.example.domain.model.LatLonPoint
import com.example.domain.model.MapFeatureType
import com.example.export.GeoExporter
import com.example.location.FieldGpsHelper
import com.example.location.GpsFix
import com.example.viewmodel.GeoViewModel
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Locale

private enum class BaseMapStyle(val key: String, val titleFa: String) {
    HYBRID("hybrid", "ماهواره‌ای + برچسب"),
    SATELLITE("satellite", "ماهواره‌ای خالص"),
    SENTINEL("sentinel", "Sentinel-2 رایگان"),
    ESRI("esri", "Esri ماهواره‌ای"),
    TOPO("topo", "توپوگرافی (Topo)"),
    OSM("osm", "نقشه معابر (OSM)")
}

private enum class MapDrawMode(val titleFa: String) {
    VIEW("مشاهده"),
    POINT("نقطه"),
    POLYLINE("خط / مسیر"),
    POLYGON("چندضلعی")
}

private class FieldMapJsBridge(
    private val onTap: (Double, Double) -> Unit,
    private val onFeatureTap: (String) -> Unit,
    private val onCenter: (Double, Double, Int) -> Unit,
    private val onTileError: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onMapTap(lat: Double, lon: Double) {
        mainHandler.post { onTap(lat, lon) }
    }

    @JavascriptInterface
    fun onFeatureClick(featureId: String) {
        mainHandler.post { onFeatureTap(featureId) }
    }

    @JavascriptInterface
    fun onCenterChanged(lat: Double, lon: Double, zoom: Int) {
        mainHandler.post { onCenter(lat, lon, zoom) }
    }

    @JavascriptInterface
    fun onTileError(mode: String) {
        mainHandler.post { onTileError(mode) }
    }
}

private fun formatGeoLength(meters: Double): String {
    return if (meters >= 1000.0) {
        String.format(Locale.US, "%.2f کیلومتر", meters / 1000.0)
    } else {
        String.format(Locale.US, "%.1f متر", meters)
    }
}

private fun formatGeoArea(sqMeters: Double): String {
    return if (sqMeters >= 10000.0) {
        String.format(Locale.US, "%.2f هکتار", sqMeters / 10000.0)
    } else {
        String.format(Locale.US, "%.0f مترمربع", sqMeters)
    }
}

private fun formatColorHexCss(colorHex: Long): String =
    String.format(Locale.US, "#%06X", 0xFFFFFF and colorHex.toInt())

private fun formatDurationMmSs(millis: Long): String {
    val totalSec = (millis / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

private fun featuresToJsJson(features: List<FieldMapFeature>): String {
    val arr = JSONArray()
    features.forEach { f ->
        val metric = when (f.type) {
            MapFeatureType.POINT -> f.coordinates.firstOrNull()?.let {
                String.format(Locale.US, "%.5f, %.5f", it.lat, it.lon)
            }.orEmpty()
            MapFeatureType.POLYLINE -> "طول: ${formatGeoLength(GeoCalculator.polylineLengthMeters(f.coordinates))}"
            MapFeatureType.TRACK -> "طول ترک: ${formatGeoLength(GeoCalculator.polylineLengthMeters(f.coordinates))} (${f.coordinates.size} نقطه)"
            MapFeatureType.POLYGON -> {
                val area = GeoCalculator.geographicPolygonAreaSqMeters(f.coordinates)
                val perim = GeoCalculator.polylineLengthMeters(f.coordinates + f.coordinates.firstOrNull().let { if (it != null) listOf(it) else emptyList() })
                "مساحت: ${formatGeoArea(area)} | محیط: ${formatGeoLength(perim)}"
            }
        }
        val coords = JSONArray().apply {
            f.coordinates.forEach { p ->
                put(JSONObject().apply {
                    put("lat", p.lat)
                    put("lon", p.lon)
                })
            }
        }
        arr.put(JSONObject().apply {
            put("id", f.id)
            put("name", f.name)
            put("type", f.type.name)
            put("color", formatColorHexCss(f.colorHex))
            put("metric", metric)
            put("notes", f.notes)
            put("coords", coords)
        })
    }
    return arr.toString()
}

private fun latLonListToJsJson(points: List<LatLonPoint>): String {
    val arr = JSONArray()
    points.forEach { p ->
        arr.put(JSONObject().apply {
            put("lat", p.lat)
            put("lon", p.lon)
        })
    }
    return arr.toString()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FieldMapScreen(
    vm: GeoViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val project by vm.currentProject.collectAsStateWithLifecycle()
    val features by vm.mapFeatures.collectAsStateWithLifecycle()
    val isTracking by vm.isTracking.collectAsStateWithLifecycle()
    val isTrackPaused by vm.isTrackPaused.collectAsStateWithLifecycle()
    val trackPoints by vm.trackPoints.collectAsStateWithLifecycle()
    val trackElapsedMillis by vm.trackElapsedMillis.collectAsStateWithLifecycle()
    val pendingFocusPoint by vm.pendingMapFocusPoint.collectAsStateWithLifecycle()
    val pendingStatusMsg by vm.pendingMapStatusMessage.collectAsStateWithLifecycle()

    var baseMap by remember { mutableStateOf(BaseMapStyle.HYBRID) }
    var drawMode by remember { mutableStateOf(MapDrawMode.VIEW) }
    var selectedColor by remember { mutableLongStateOf(0xFFFFB300L) }
    var draftPoints by remember { mutableStateOf<List<LatLonPoint>>(emptyList()) }

    var centerLat by remember { mutableDoubleStateOf(29.9465) }
    var centerLon by remember { mutableDoubleStateOf(55.8685) }
    var currentZoom by remember { mutableIntStateOf(14) }
    var mapReady by remember { mutableStateOf(false) }
    var hasAutoFocused by remember { mutableStateOf(false) }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var webViewReloadKey by remember { mutableIntStateOf(0) }
    var useSoftwareLayer by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var gpsLoading by remember { mutableStateOf(false) }
    var lastGpsPoint by remember { mutableStateOf<LatLonPoint?>(null) }
    var lastGpsFix by remember { mutableStateOf<GpsFix?>(null) }
    var pendingStartTrackAfterPerm by remember { mutableStateOf(false) }

    var pendingSaveType by remember { mutableStateOf<MapFeatureType?>(null) }
    var pendingSavePoints by remember { mutableStateOf<List<LatLonPoint>>(emptyList()) }
    var showFeaturesSheet by remember { mutableStateOf(false) }
    var showCoordDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var exportTargetFeature by remember { mutableStateOf<FieldMapFeature?>(null) }
    var selectedFeatureIdForPopup by remember { mutableStateOf<String?>(null) }
    var editingFeature by remember { mutableStateOf<FieldMapFeature?>(null) }
    var previewPhotoPath by remember { mutableStateOf<String?>(null) }
    var pendingCameraPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var pendingPhotoTargetFeatureId by remember { mutableStateOf<String?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, webViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> runCatching { webViewRef?.onResume() }
                Lifecycle.Event.ON_PAUSE -> runCatching { webViewRef?.onPause() }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val mapPalette = remember {
        listOf(
            0xFFFFB300L, // Amber
            0xFF00ACC1L, // Cyan
            0xFFE53935L, // Crimson
            0xFF43A047L, // Emerald
            0xFF3949ABL, // Indigo
            0xFF8E24AAL  // Violet
        )
    }

    val latestDrawMode by rememberUpdatedState(drawMode)
    val latestFeatures by rememberUpdatedState(features)

    fun evalMapJs(script: String) {
        val wv = webViewRef ?: return
        if (!mapReady) return
        runCatching { wv.evaluateJavascript(script, null) }
    }

    fun pushFeaturesToMap() {
        val json = JSONObject.quote(featuresToJsJson(latestFeatures))
        evalMapJs("setFeaturesJson($json);")
    }

    fun pushDraftToMap(mode: MapDrawMode, color: Long, pts: List<LatLonPoint>) {
        val typeName = when (mode) {
            MapDrawMode.POLYGON -> "POLYGON"
            else -> "POLYLINE"
        }
        val json = JSONObject.quote(latLonListToJsJson(pts))
        evalMapJs("setDraftJson('$typeName', '${formatColorHexCss(color)}', $json);")
    }

    fun handleMapPointInput(lat: Double, lon: Double) {
        when (latestDrawMode) {
            MapDrawMode.VIEW -> Unit
            MapDrawMode.POINT -> {
                pendingSaveType = MapFeatureType.POINT
                pendingSavePoints = listOf(LatLonPoint(lat, lon))
            }
            MapDrawMode.POLYLINE, MapDrawMode.POLYGON -> {
                draftPoints = draftPoints + LatLonPoint(lat, lon)
            }
        }
    }

    LaunchedEffect(mapReady, baseMap) {
        if (mapReady) {
            evalMapJs("setBaseLayer('${baseMap.key}');")
            if (webViewReloadKey > 0) {
                evalMapJs("panToPoint($centerLat, $centerLon, $currentZoom);")
            }
        }
    }

    LaunchedEffect(mapReady, features) {
        if (mapReady) {
            pushFeaturesToMap()
            if (!hasAutoFocused) {
                val firstPt = features.firstOrNull()?.coordinates?.firstOrNull()
                if (firstPt != null) {
                    evalMapJs("panToPoint(${firstPt.lat}, ${firstPt.lon}, 15);")
                }
                hasAutoFocused = true
            }
        }
    }

    LaunchedEffect(mapReady, pendingFocusPoint) {
        val pt = pendingFocusPoint ?: return@LaunchedEffect
        if (mapReady) {
            hasAutoFocused = true
            webViewRef?.evaluateJavascript("panToPoint(${pt.lat}, ${pt.lon}, 14);", null)
            vm.consumePendingMapFocus()
        }
    }

    LaunchedEffect(pendingStatusMsg) {
        val msg = pendingStatusMsg ?: return@LaunchedEffect
        statusMessage = msg
        vm.consumePendingMapStatus()
    }

    val kmlKmzLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            vm.importKmlOrKmzUri(context, uri) { ok, msg, firstPt ->
                statusMessage = msg
                if (ok && firstPt != null && mapReady) {
                    evalMapJs("panToPoint(${firstPt.lat}, ${firstPt.lon}, 14);")
                    vm.consumePendingMapFocus()
                }
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val fid = pendingPhotoTargetFeatureId
        pendingPhotoTargetFeatureId = null
        if (uri != null && fid != null) {
            vm.attachPhotoToMapFeature(context, fid, uri) { _, msg ->
                statusMessage = msg
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { captured ->
        val uri = pendingCameraPhotoUri
        val fid = pendingPhotoTargetFeatureId
        pendingCameraPhotoUri = null
        pendingPhotoTargetFeatureId = null
        if (captured && uri != null && fid != null) {
            vm.attachPhotoToMapFeature(context, fid, uri) { _, msg ->
                statusMessage = msg
            }
        }
    }

    fun launchCameraForFeature(featureId: String) {
        runCatching {
            val tmpFile = File(context.cacheDir, "cam_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tmpFile)
            pendingPhotoTargetFeatureId = featureId
            pendingCameraPhotoUri = uri
            cameraLauncher.launch(uri)
        }.onFailure {
            pendingPhotoTargetFeatureId = null
            pendingCameraPhotoUri = null
            statusMessage = "دوربین در این دستگاه در دسترس نیست."
        }
    }

    LaunchedEffect(mapReady, drawMode, selectedColor, draftPoints) {
        if (mapReady) {
            evalMapJs("setDrawMode('${drawMode.name}');")
            pushDraftToMap(drawMode, selectedColor, draftPoints)
        }
    }

    LaunchedEffect(mapReady, trackPoints, selectedColor) {
        if (mapReady) {
            val json = JSONObject.quote(latLonListToJsJson(trackPoints))
            webViewRef?.evaluateJavascript(
                "setActiveTrackJson('${formatColorHexCss(selectedColor)}', $json);",
                null
            )
        }
    }

    DisposableEffect(isTracking, isTrackPaused) {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!isTracking || isTrackPaused || lm == null || (!fine && !coarse)) {
            onDispose { }
        } else {
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    val fix = FieldGpsHelper.locationToFix(location, isCached = false)
                    lastGpsFix = fix
                    lastGpsPoint = LatLonPoint(location.latitude, location.longitude)
                    vm.appendTrackPoint(location.latitude, location.longitude)
                    if (mapReady) {
                        webViewRef?.evaluateJavascript(
                            "setUserLocation(${location.latitude}, ${location.longitude}, ${location.accuracy});",
                            null
                        )
                    }
                }
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
            }
            runCatching {
                if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000L, 3f, listener, Looper.getMainLooper())
                }
                if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 4000L, 5f, listener, Looper.getMainLooper())
                }
            }
            onDispose {
                runCatching { lm.removeUpdates(listener) }
            }
        }
    }

    fun fetchAndCenterGps(ctx: Context) {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (lm == null) {
            statusMessage = "سرویس مکان‌یاب در دسترس نیست."
            return
        }
        val fineGranted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fineGranted && !coarseGranted) return

        gpsLoading = true
        val provider = when {
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> null
        }
        if (provider == null) {
            gpsLoading = false
            statusMessage = "GPS یا مکان‌یاب گوشی خاموش است."
            return
        }

        val lastLoc: Location? = runCatching {
            lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        }.getOrNull()
        if (lastLoc != null) {
            val cachedFix = FieldGpsHelper.locationToFix(lastLoc, isCached = true)
            lastGpsFix = cachedFix
            lastGpsPoint = LatLonPoint(lastLoc.latitude, lastLoc.longitude)
            statusMessage = cachedFix.formatStatusSummaryFa()
            if (mapReady) {
                if (isTracking && !isTrackPaused) {
                    vm.appendTrackPoint(lastLoc.latitude, lastLoc.longitude, minStepMeters = 0.0)
                }
                webViewRef?.evaluateJavascript(
                    "setUserLocation(${lastLoc.latitude}, ${lastLoc.longitude}, ${lastLoc.accuracy}); panToPoint(${lastLoc.latitude}, ${lastLoc.longitude}, 16);",
                    null
                )
            }
        }

        val cancelSignal = CancellationSignal()
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                lm.getCurrentLocation(provider, cancelSignal, ContextCompat.getMainExecutor(ctx)) { loc ->
                    gpsLoading = false
                    if (loc != null) {
                        val liveFix = FieldGpsHelper.locationToFix(loc, isCached = false)
                        lastGpsFix = liveFix
                        lastGpsPoint = LatLonPoint(loc.latitude, loc.longitude)
                        if (isTracking && !isTrackPaused) {
                            vm.appendTrackPoint(loc.latitude, loc.longitude, minStepMeters = 0.0)
                        }
                        if (mapReady) {
                            webViewRef?.evaluateJavascript(
                                "setUserLocation(${loc.latitude}, ${loc.longitude}, ${loc.accuracy}); panToPoint(${loc.latitude}, ${loc.longitude}, 16);",
                                null
                            )
                        }
                        statusMessage = "${liveFix.formatStatusSummaryFa()} • ${String.format(Locale.US, "%.5f, %.5f", loc.latitude, loc.longitude)}"
                    } else if (lastLoc == null) {
                        statusMessage = "دریافت موقعیت GPS زمان‌بر شد؛ در فضای باز مجدد تلاش کنید."
                    }
                }
            } else {
                gpsLoading = false
                if (lastLoc == null) {
                    statusMessage = "دریافت موقعیت GPS زمان‌بر شد؛ در فضای باز مجدد تلاش کنید."
                }
            }
        }.onFailure {
            gpsLoading = false
            statusMessage = "خطا در دریافت موقعیت GPS."
        }
    }

    val locationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val ok = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (ok) {
            if (pendingStartTrackAfterPerm) {
                pendingStartTrackAfterPerm = false
                vm.startTrack()
            }
            fetchAndCenterGps(context)
        } else {
            pendingStartTrackAfterPerm = false
            statusMessage = "برای نمایش موقعیت و ثبت ترک GPS، دسترسی مکان لازم است."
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
                title = { Text("نقشه ماهواره‌ای و ترسیم") },
                actions = {
                    IconButton(
                        onClick = { kmlKmzLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.testTag("map_import_button")
                    ) {
                        Icon(Icons.Default.FileOpen, contentDescription = "ورود فایل KML و KMZ")
                    }
                    IconButton(
                        onClick = { showCoordDialog = true },
                        modifier = Modifier.testTag("map_goto_coords_button")
                    ) {
                        Icon(Icons.Default.Search, contentDescription = "رفتن به مختصات")
                    }
                    IconButton(
                        onClick = {
                            exportTargetFeature = null
                            showExportDialog = true
                        },
                        modifier = Modifier.testTag("map_export_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "خروجی و اشتراک‌گذاری")
                    }
                    IconButton(
                        onClick = { showFeaturesSheet = true },
                        modifier = Modifier.testTag("map_features_list_button")
                    ) {
                        BadgedBox(
                            badge = {
                                if (features.isNotEmpty()) {
                                    Badge { Text("${features.size}") }
                                }
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.FormatListBulleted, contentDescription = "فهرست عوارض نقشه")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            // Base map layer selector (Satellite / Hybrid / Topo / OSM)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BaseMapStyle.entries.forEach { style ->
                    FilterChip(
                        selected = baseMap == style,
                        onClick = { baseMap = style },
                        label = { Text(style.titleFa) },
                        modifier = Modifier.testTag("basemap_${style.key}")
                    )
                }
            }

            // Leaflet WebView Map + AlpineQuest-style HUD overlays
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                key(webViewReloadKey) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                if (useSoftwareLayer) {
                                    setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                                }
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
                                }
                                @SuppressLint("SetJavaScriptEnabled")
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.loadsImagesAutomatically = true
                                settings.blockNetworkImage = false
                                settings.setSupportZoom(false)
                                settings.builtInZoomControls = false
                                settings.displayZoomControls = false
                                settings.cacheMode = WebSettings.LOAD_DEFAULT
                                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                settings.userAgentString =
                                    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

                                addJavascriptInterface(
                                    FieldMapJsBridge(
                                        onTap = { lat, lon -> handleMapPointInput(lat, lon) },
                                        onFeatureTap = { fid -> selectedFeatureIdForPopup = fid },
                                        onCenter = { lat, lon, zoom ->
                                            centerLat = lat
                                            centerLon = lon
                                            currentZoom = zoom
                                        },
                                        onTileError = { mode ->
                                            when (mode) {
                                                "hybrid", "satellite", "esri" -> {
                                                    baseMap = BaseMapStyle.SENTINEL
                                                    statusMessage = "لایه ماهواره‌ای قبلی پاسخ نداد؛ به نقشه ماهواره‌ای رایگان Sentinel-2 تغییر یافت."
                                                }
                                                "sentinel" -> {
                                                    baseMap = BaseMapStyle.OSM
                                                    statusMessage = "تصاویر Sentinel-2 بارگذاری نشد؛ به نقشه معابر OSM تغییر یافت."
                                                }
                                                else -> {
                                                    statusMessage = "عدم دسترسی به اینترنت برای بارگذاری کاشی‌های نقشه (حالت شبکه آفلاین فعال است)."
                                                }
                                            }
                                        }
                                    ),
                                    "AndroidBridge"
                                )
                                webChromeClient = WebChromeClient()
                                webViewClient = object : WebViewClient() {
                                    override fun shouldInterceptRequest(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): WebResourceResponse? {
                                        val url = request?.url ?: return null
                                        if (url.host == "appassets.androidplatform.net") {
                                            val rawPath = url.path.orEmpty()
                                            if (rawPath.endsWith("favicon.ico")) {
                                                return WebResourceResponse(
                                                    "image/x-icon",
                                                    "UTF-8",
                                                    204,
                                                    "No Content",
                                                    emptyMap(),
                                                    ByteArrayInputStream(ByteArray(0))
                                                )
                                            }
                                            val assetPath = rawPath.removePrefix("/assets/").removePrefix("/")
                                            if (assetPath.isBlank()) return null
                                            val mime = when {
                                                assetPath.endsWith(".html") -> "text/html"
                                                assetPath.endsWith(".js") -> "application/javascript"
                                                assetPath.endsWith(".css") -> "text/css"
                                                assetPath.endsWith(".png") -> "image/png"
                                                else -> "application/octet-stream"
                                            }
                                            return runCatching {
                                                WebResourceResponse(
                                                    mime,
                                                    "UTF-8",
                                                    200,
                                                    "OK",
                                                    mapOf(
                                                        "Access-Control-Allow-Origin" to "*",
                                                        "Cache-Control" to "no-cache"
                                                    ),
                                                    ctx.assets.open(assetPath)
                                                )
                                            }.getOrNull()
                                        }
                                        return super.shouldInterceptRequest(view, request)
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        mapReady = true
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?
                                    ) {
                                        if (request?.isForMainFrame == true) {
                                            statusMessage = "خطا در بارگذاری صفحه نقشه: ${error?.description}"
                                        }
                                    }

                                    override fun onRenderProcessGone(
                                        view: WebView?,
                                        detail: RenderProcessGoneDetail?
                                    ): Boolean {
                                        if (view === webViewRef) {
                                            webViewRef = null
                                        }
                                        mapReady = false
                                        runCatching {
                                            view?.stopLoading()
                                            view?.removeJavascriptInterface("AndroidBridge")
                                            (view?.parent as? ViewGroup)?.removeView(view)
                                            view?.destroy()
                                        }
                                        useSoftwareLayer = true
                                        webViewReloadKey += 1
                                        statusMessage = "نمایشگر نقشه به‌صورت خودکار بازیابی شد."
                                        return true
                                    }
                                }
                                loadUrl("https://appassets.androidplatform.net/assets/leaflet/field_map.html")
                                webViewRef = this
                            }
                        },
                        onRelease = { wv ->
                            if (webViewRef === wv) {
                                webViewRef = null
                            }
                            mapReady = false
                            runCatching {
                                wv.stopLoading()
                                wv.loadUrl("about:blank")
                                wv.clearHistory()
                                wv.removeJavascriptInterface("AndroidBridge")
                                (wv.parent as? ViewGroup)?.removeView(wv)
                                wv.destroy()
                            }
                        }
                    )
                }

                // Top-start coordinate & zoom HUD
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xCC0F172A),
                    contentColor = Color.White
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                        val centerUtm = GeoCoordinateConverter.latLonToUtm(centerLat, centerLon)
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                text = String.format(Locale.US, "%.5f, %.5f", centerLat, centerLon),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = centerUtm.formatCompact(),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF93C5FD)
                            )
                        }
                        Text(
                            text = "بزرگ‌نمایی Z$currentZoom | ${features.size} عارضه",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                        lastGpsFix?.let { fix ->
                            Text(
                                text = fix.formatStatusSummaryFa(),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (fix.isCached) Color(0xFFFDE047) else Color(0xFF86EFAC)
                            )
                        }
                    }
                }

                // Top-end zoom & GPS column
                Column(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = { webViewRef?.evaluateJavascript("zoomIn();", null) },
                        modifier = Modifier.testTag("map_zoom_in")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "بزرگ‌نمایی")
                    }
                    FilledTonalIconButton(
                        onClick = { webViewRef?.evaluateJavascript("zoomOut();", null) },
                        modifier = Modifier.testTag("map_zoom_out")
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = "کوچک‌نمایی")
                    }
                    FilledIconButton(
                        onClick = {
                            val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                            val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                            if (fine || coarse) {
                                fetchAndCenterGps(context)
                            } else {
                                locationPermLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            }
                        },
                        modifier = Modifier.testTag("map_gps_button")
                    ) {
                        if (gpsLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(Icons.Default.MyLocation, contentDescription = "موقعیت GPS من")
                        }
                    }
                }

                // Bottom active drawing HUD / crosshair action bar
                if (drawMode != MapDrawMode.VIEW) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(10.dp)
                            .fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                        tonalElevation = 4.dp,
                        shadowElevation = 4.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val liveSummary = when (drawMode) {
                                MapDrawMode.POINT -> "روی نقشه لمس کنید یا با مرکز هدف نقطه ثبت کنید"
                                MapDrawMode.POLYLINE -> {
                                    val len = GeoCalculator.polylineLengthMeters(draftPoints)
                                    "تعداد گره: ${draftPoints.size} | طول مسیر: ${formatGeoLength(len)}"
                                }
                                MapDrawMode.POLYGON -> {
                                    val area = GeoCalculator.geographicPolygonAreaSqMeters(draftPoints)
                                    "تعداد گره: ${draftPoints.size} | مساحت: ${formatGeoArea(area)}"
                                }
                                MapDrawMode.VIEW -> ""
                            }
                            Text(liveSummary, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilledTonalButton(
                                    onClick = { handleMapPointInput(centerLat, centerLon) },
                                    modifier = Modifier.weight(1f).testTag("map_add_center_vertex")
                                ) {
                                    Icon(Icons.Default.GpsFixed, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (drawMode == MapDrawMode.POINT) "ثبت در مرکز" else "+ گره در مرکز")
                                }

                                if (drawMode != MapDrawMode.POINT && draftPoints.isNotEmpty()) {
                                    IconButton(
                                        onClick = { draftPoints = draftPoints.dropLast(1) },
                                        modifier = Modifier.testTag("map_undo_vertex")
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "حذف آخرین گره")
                                    }
                                    IconButton(
                                        onClick = { draftPoints = emptyList() },
                                        modifier = Modifier.testTag("map_clear_draft")
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "لغو ترسیم")
                                    }
                                    val minPts = if (drawMode == MapDrawMode.POLYGON) 3 else 2
                                    Button(
                                        onClick = {
                                            pendingSaveType = if (drawMode == MapDrawMode.POLYGON) MapFeatureType.POLYGON else MapFeatureType.POLYLINE
                                            pendingSavePoints = draftPoints
                                        },
                                        enabled = draftPoints.size >= minPts,
                                        modifier = Modifier.testTag("map_finish_shape_button")
                                    ) {
                                        Text("ذخیره")
                                    }
                                }
                            }
                        }
                    }
                }

                statusMessage?.let { msg ->
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = if (drawMode != MapDrawMode.VIEW) 110.dp else 12.dp, start = 16.dp, end = 16.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xDD1E293B),
                        contentColor = Color.White
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f, fill = false))
                            IconButton(
                                onClick = { statusMessage = null },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "بستن پیام", tint = Color.White)
                            }
                        }
                    }
                }
            }

            // Live GPS Track Recorder panel (shown while recording)
            if (isTracking) {
                val trackDistance = GeoCalculator.polylineLengthMeters(trackPoints)
                Surface(
                    color = if (isTrackPaused) Color(0xFFFFF8E1) else Color(0xFFFFEBEE),
                    tonalElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(if (isTrackPaused) Color(0xFFF57C00) else Color(0xFFD32F2F))
                                )
                                Text(
                                    text = if (isTrackPaused) "ثبت ترک متوقف است" else "در حال ثبت ترک GPS...",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isTrackPaused) Color(0xFFE65100) else Color(0xFFB71C1C)
                                )
                            }
                            Text(
                                text = "${formatGeoLength(trackDistance)}  •  ${formatDurationMmSs(trackElapsedMillis)}  •  ${trackPoints.size} نقطه",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF1E293B)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { vm.pauseOrResumeTrack() },
                                modifier = Modifier.weight(1f).testTag("map_pause_track_button")
                            ) {
                                Icon(
                                    if (isTrackPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (isTrackPaused) "ادامه" else "مکث")
                            }
                            FilledTonalButton(
                                onClick = {
                                    val pt = lastGpsPoint ?: LatLonPoint(centerLat, centerLon)
                                    vm.appendTrackPoint(pt.lat, pt.lon, minStepMeters = 0.0)
                                },
                                modifier = Modifier.testTag("map_track_add_point_button")
                            ) {
                                Text("+ نقطه")
                            }
                            Button(
                                onClick = {
                                    if (trackPoints.size >= 2) {
                                        pendingSaveType = MapFeatureType.TRACK
                                        pendingSavePoints = trackPoints
                                    } else {
                                        statusMessage = "برای ذخیره ترک حداقل ۲ نقطه لازم است (حرکت کنید یا + نقطه بزنید)."
                                    }
                                },
                                modifier = Modifier.testTag("map_save_track_button")
                            ) {
                                Text("ذخیره ترک")
                            }
                            IconButton(
                                onClick = { vm.cancelTrack() },
                                modifier = Modifier.testTag("map_discard_track_button")
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "لغو ترک", tint = Color(0xFFC62828))
                            }
                        }
                    }
                }
            }

            // Bottom AlpineQuest mode & color palette bar
            Surface(
                tonalElevation = 6.dp,
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!isTracking) {
                            FilledTonalButton(
                                onClick = {
                                    val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                    val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                    if (fine || coarse) {
                                        vm.startTrack()
                                        fetchAndCenterGps(context)
                                    } else {
                                        pendingStartTrackAfterPerm = true
                                        locationPermLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                Manifest.permission.ACCESS_COARSE_LOCATION
                                            )
                                        )
                                    }
                                },
                                modifier = Modifier.testTag("map_start_track_button")
                            ) {
                                Icon(Icons.Default.FiberManualRecord, contentDescription = null, tint = Color(0xFFD32F2F), modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("ثبت ترک (Track)")
                            }
                        }

                        MapDrawMode.entries.forEach { mode ->
                            val icon = when (mode) {
                                MapDrawMode.VIEW -> Icons.Default.PanTool
                                MapDrawMode.POINT -> Icons.Default.Place
                                MapDrawMode.POLYLINE -> Icons.Default.Timeline
                                MapDrawMode.POLYGON -> Icons.Default.Pentagon
                            }
                            FilterChip(
                                selected = drawMode == mode,
                                onClick = {
                                    if (drawMode != mode) {
                                        draftPoints = emptyList()
                                        drawMode = mode
                                    }
                                },
                                leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                label = { Text(mode.titleFa) },
                                modifier = Modifier.testTag("map_mode_${mode.name.lowercase()}")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("رنگ ترسیم:", style = MaterialTheme.typography.labelMedium)
                        mapPalette.forEach { colorHex ->
                            val isSelected = selectedColor == colorHex
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(if (isSelected) 32.dp else 26.dp)
                                    .clip(CircleShape)
                                    .background(Color(colorHex))
                                    .border(
                                        width = if (isSelected) 3.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.White.copy(alpha = 0.7f),
                                        shape = CircleShape
                                    )
                                    .clickable { selectedColor = colorHex }
                            )
                        }
                    }
                }
            }
        }
    }

    // Save Point / Polyline / Polygon Dialog
    pendingSaveType?.let { type ->
        val defaultCount = features.count { it.type == type } + 1
        val prefix = when (type) {
            MapFeatureType.POINT -> "نقطه P-$defaultCount"
            MapFeatureType.POLYLINE -> "مسیر L-$defaultCount"
            MapFeatureType.POLYGON -> "محدوده A-$defaultCount"
            MapFeatureType.TRACK -> "ترک GPS T-$defaultCount"
        }
        var name by remember(type, pendingSavePoints) { mutableStateOf(prefix) }
        var notes by remember(type, pendingSavePoints) {
            mutableStateOf(
                if (type == MapFeatureType.TRACK) "مدت پیمایش: ${formatDurationMmSs(trackElapsedMillis)}" else ""
            )
        }
        var dialogColor by remember(type, pendingSavePoints) { mutableLongStateOf(selectedColor) }

        val metricInfo = when (type) {
            MapFeatureType.POINT -> pendingSavePoints.firstOrNull()?.let {
                String.format(Locale.US, "مختصات: %.5f, %.5f", it.lat, it.lon)
            }.orEmpty()
            MapFeatureType.POLYLINE -> "طول کل: ${formatGeoLength(GeoCalculator.polylineLengthMeters(pendingSavePoints))} (${pendingSavePoints.size} گره)"
            MapFeatureType.TRACK -> "طول ترک: ${formatGeoLength(GeoCalculator.polylineLengthMeters(pendingSavePoints))} | زمان: ${formatDurationMmSs(trackElapsedMillis)} (${pendingSavePoints.size} نقطه)"
            MapFeatureType.POLYGON -> "مساحت: ${formatGeoArea(GeoCalculator.geographicPolygonAreaSqMeters(pendingSavePoints))} (${pendingSavePoints.size} راس)"
        }

        AlertDialog(
            onDismissRequest = { pendingSaveType = null },
            title = { Text("ذخیره ${type.titleFa} روی نقشه") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(metricInfo, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("نام عارضه") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("map_feature_name_input")
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("یادداشت زمین‌شناسی / صحرایی") },
                        modifier = Modifier.fillMaxWidth().testTag("map_feature_notes_input")
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        mapPalette.forEach { hex ->
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(hex))
                                    .border(
                                        width = if (dialogColor == hex) 3.dp else 1.dp,
                                        color = if (dialogColor == hex) MaterialTheme.colorScheme.onSurface else Color.Gray,
                                        shape = CircleShape
                                    )
                                    .clickable { dialogColor = hex }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (type == MapFeatureType.TRACK) {
                            vm.finishAndSaveTrack(name = name, colorHex = dialogColor, notes = notes)
                        } else {
                            vm.saveMapFeature(
                                name = name,
                                type = type,
                                colorHex = dialogColor,
                                coordinates = pendingSavePoints,
                                notes = notes
                            )
                            draftPoints = emptyList()
                        }
                        pendingSaveType = null
                        statusMessage = "${type.titleFa} «$name» ذخیره شد."
                    },
                    modifier = Modifier.testTag("map_feature_confirm_save")
                ) { Text("ذخیره") }
            },
            dismissButton = {
                TextButton(onClick = { pendingSaveType = null }) { Text("انصراف") }
            }
        )
    }

    // Go To Coordinates Dialog (WGS84 Lat/Lon or UTM Easting/Northing/Zone)
    if (showCoordDialog) {
        val decimalKeyboard = remember { KeyboardOptions(keyboardType = KeyboardType.Decimal) }
        val numberKeyboard = remember { KeyboardOptions(keyboardType = KeyboardType.Number) }
        var useUtmMode by remember { mutableStateOf(false) }
        var latText by remember { mutableStateOf(String.format(Locale.US, "%.5f", centerLat)) }
        var lonText by remember { mutableStateOf(String.format(Locale.US, "%.5f", centerLon)) }
        val initialUtm = remember(centerLat, centerLon) { GeoCoordinateConverter.latLonToUtm(centerLat, centerLon) }
        var utmEastingText by remember { mutableStateOf(String.format(Locale.US, "%.0f", initialUtm.easting)) }
        var utmNorthingText by remember { mutableStateOf(String.format(Locale.US, "%.0f", initialUtm.northing)) }
        var utmZoneText by remember { mutableStateOf(initialUtm.zone.toString()) }
        var utmIsNorth by remember { mutableStateOf(initialUtm.isNorth) }
        val presets = listOf(
            "مس سرچشمه" to (29.9465 to 55.8685),
            "تهران" to (35.6892 to 51.3890),
            "اصفهان" to (32.6546 to 51.6680),
            "مشهد" to (36.2605 to 59.6168)
        )

        AlertDialog(
            onDismissRequest = { showCoordDialog = false },
            title = { Text("انتقال به مختصات جغرافیایی / UTM") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !useUtmMode,
                            onClick = { useUtmMode = false },
                            label = { Text("Lat / Lon") }
                        )
                        FilterChip(
                            selected = useUtmMode,
                            onClick = { useUtmMode = true },
                            label = { Text("UTM (E / N / Zone)") }
                        )
                    }
                    if (!useUtmMode) {
                        OutlinedTextField(
                            value = latText,
                            onValueChange = { latText = it },
                            label = { Text("عرض جغرافیایی (Latitude)") },
                            singleLine = true,
                            keyboardOptions = decimalKeyboard,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = lonText,
                            onValueChange = { lonText = it },
                            label = { Text("طول جغرافیایی (Longitude)") },
                            singleLine = true,
                            keyboardOptions = decimalKeyboard,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        OutlinedTextField(
                            value = utmEastingText,
                            onValueChange = { utmEastingText = it },
                            label = { Text("Easting (متر)") },
                            singleLine = true,
                            keyboardOptions = decimalKeyboard,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = utmNorthingText,
                            onValueChange = { utmNorthingText = it },
                            label = { Text("Northing (متر)") },
                            singleLine = true,
                            keyboardOptions = decimalKeyboard,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = utmZoneText,
                                onValueChange = { utmZoneText = it },
                                label = { Text("Zone (۱-۶۰)") },
                                singleLine = true,
                                keyboardOptions = numberKeyboard,
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = utmIsNorth,
                                onClick = { utmIsNorth = !utmIsNorth },
                                label = { Text(if (utmIsNorth) "نیمکره N" else "نیمکره S") }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presets.forEach { (label, coords) ->
                            AssistChip(
                                onClick = {
                                    latText = coords.first.toString()
                                    lonText = coords.second.toString()
                                    val u = GeoCoordinateConverter.latLonToUtm(coords.first, coords.second)
                                    utmEastingText = String.format(Locale.US, "%.0f", u.easting)
                                    utmNorthingText = String.format(Locale.US, "%.0f", u.northing)
                                    utmZoneText = u.zone.toString()
                                    utmIsNorth = u.isNorth
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (!useUtmMode) {
                        val lat = latText.replace('٫', '.').replace(',', '.').trim().toDoubleOrNull()
                        val lon = lonText.replace('٫', '.').replace(',', '.').trim().toDoubleOrNull()
                        if (lat != null && lon != null && lat in -85.0..85.0 && lon in -180.0..180.0) {
                            webViewRef?.evaluateJavascript("panToPoint($lat, $lon, 15);", null)
                            showCoordDialog = false
                        } else {
                            statusMessage = "مختصات جغرافیایی وارد شده معتبر نیست."
                        }
                    } else {
                        val easting = utmEastingText.replace('٫', '.').replace(',', '.').trim().toDoubleOrNull()
                        val northing = utmNorthingText.replace('٫', '.').replace(',', '.').trim().toDoubleOrNull()
                        val zone = utmZoneText.trim().toIntOrNull()
                        if (easting != null && northing != null && zone != null &&
                            zone in 1..60 && easting in 100_000.0..900_000.0 && northing in 0.0..10_000_000.0
                        ) {
                            val pt = GeoCoordinateConverter.utmToLatLon(easting, northing, zone, utmIsNorth)
                            webViewRef?.evaluateJavascript("panToPoint(${pt.lat}, ${pt.lon}, 15);", null)
                            statusMessage = String.format(Locale.US, "UTM %d%s -> %.5f, %.5f", zone, if (utmIsNorth) "N" else "S", pt.lat, pt.lon)
                            showCoordDialog = false
                        } else {
                            statusMessage = "مختصات UTM (Easting / Northing / Zone) معتبر نیست."
                        }
                    }
                }) { Text("برو به نقطه") }
            },
            dismissButton = {
                TextButton(onClick = { showCoordDialog = false }) { Text("بستن") }
            }
        )
    }

    // Export GeoJSON / KML / KMZ Dialog (supports single selected feature or all map features)
    if (showExportDialog) {
        val targetList = exportTargetFeature?.let { listOf(it) } ?: features
        val fileTag = exportTargetFeature?.name
        val dialogTitle = exportTargetFeature?.let { "خروجی عارضه «${it.name}»" } ?: "خروجی نقشه میدانی"
        AlertDialog(
            onDismissRequest = {
                showExportDialog = false
                exportTargetFeature = null
            },
            title = { Text(dialogTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "عوارض ثبت‌شده با فرمت استاندارد (و همراه با تصاویر پیوست در فایل KMZ) در نرم‌افزارهای GIS و Google Earth قابل استفاده هستند.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        onClick = {
                            val proj = project ?: return@Button
                            val file = GeoExporter.exportFieldMapKmz(context, proj, targetList, fileTag = fileTag)
                            GeoExporter.shareFile(context, file, "application/vnd.google-earth.kmz")
                            showExportDialog = false
                            exportTargetFeature = null
                        },
                        enabled = targetList.isNotEmpty() && project != null,
                        modifier = Modifier.fillMaxWidth().testTag("export_kmz_button")
                    ) {
                        Icon(Icons.Default.FolderZip, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("خروجی و اشتراک‌گذاری KMZ (فشرده)")
                    }
                    FilledTonalButton(
                        onClick = {
                            val proj = project ?: return@FilledTonalButton
                            val file = GeoExporter.exportFieldMapKml(context, proj, targetList, fileTag = fileTag)
                            GeoExporter.shareFile(context, file, "application/vnd.google-earth.kml+xml")
                            showExportDialog = false
                            exportTargetFeature = null
                        },
                        enabled = targetList.isNotEmpty() && project != null,
                        modifier = Modifier.fillMaxWidth().testTag("export_kml_button")
                    ) {
                        Icon(Icons.Default.Public, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("خروجی و اشتراک‌گذاری KML (استاندارد)")
                    }
                    OutlinedButton(
                        onClick = {
                            val proj = project ?: return@OutlinedButton
                            val file = GeoExporter.exportFieldMapGeoJson(context, proj, targetList, fileTag = fileTag)
                            GeoExporter.shareFile(context, file, "application/geo+json")
                            showExportDialog = false
                            exportTargetFeature = null
                        },
                        enabled = targetList.isNotEmpty() && project != null,
                        modifier = Modifier.fillMaxWidth().testTag("export_geojson_button")
                    ) {
                        Icon(Icons.Default.DataObject, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("خروجی GeoJSON (برای GIS / Leaflet)")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showExportDialog = false
                    exportTargetFeature = null
                }) { Text("بستن") }
            }
        )
    }

    // Tapped Feature Detail Popup (Edit, Camera/Gallery Photos, Export & Share KMZ/KML)
    selectedFeatureIdForPopup?.let { selectedId ->
        val feature = features.firstOrNull { it.id == selectedId }
        if (feature != null) {
            FeatureDetailPopupDialog(
                feature = feature,
                onDismiss = { selectedFeatureIdForPopup = null },
                onFocusOnMap = {
                    feature.coordinates.firstOrNull()?.let { first ->
                        evalMapJs("panToPoint(${first.lat}, ${first.lon}, 16);")
                    }
                    selectedFeatureIdForPopup = null
                },
                onEditClick = {
                    editingFeature = feature
                },
                onExportShareClick = {
                    exportTargetFeature = feature
                    showExportDialog = true
                },
                onAddFromCamera = {
                    launchCameraForFeature(feature.id)
                },
                onAddFromGallery = {
                    pendingPhotoTargetFeatureId = feature.id
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onRemovePhoto = { path ->
                    vm.removePhotoFromMapFeature(feature.id, path)
                },
                onPreviewPhoto = { path ->
                    previewPhotoPath = path
                },
                onDeleteFeature = {
                    vm.deleteMapFeature(feature)
                    selectedFeatureIdForPopup = null
                    statusMessage = "عارضه «${feature.name}» حذف شد."
                }
            )
        } else {
            selectedFeatureIdForPopup = null
        }
    }

    // Edit Feature Dialog
    editingFeature?.let { feature ->
        FeatureEditDialog(
            feature = feature,
            palette = mapPalette,
            onDismiss = { editingFeature = null },
            onSave = { updated ->
                vm.updateMapFeature(updated)
                editingFeature = null
                statusMessage = "تغییرات «${updated.name}» ذخیره شد."
            }
        )
    }

    // Full-screen Photo Preview
    previewPhotoPath?.let { path ->
        PhotoPreviewDialog(
            photoPath = path,
            onDismiss = { previewPhotoPath = null }
        )
    }

    // Saved Features List BottomSheet
    if (showFeaturesSheet) {
        ModalBottomSheet(onDismissRequest = { showFeaturesSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "عوارض ذخیره‌شده روی نقشه (${features.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    FilledTonalButton(
                        onClick = {
                            showFeaturesSheet = false
                            kmlKmzLauncher.launch(arrayOf("*/*"))
                        },
                        modifier = Modifier.testTag("sheet_import_kml_kmz_button")
                    ) {
                        Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("ورود KML/KMZ")
                    }
                }
                if (features.isEmpty()) {
                    Text(
                        "هنوز نقطه، خط یا چندضلعی ثبت نشده است. یکی از ابزارهای پایین نقشه را انتخاب کنید.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(features, key = { it.id }) { f ->
                            OutlinedCard(
                                onClick = {
                                    val first = f.coordinates.firstOrNull()
                                    if (first != null) {
                                        evalMapJs("panToPoint(${first.lat}, ${first.lon}, 16);")
                                    }
                                    showFeaturesSheet = false
                                    selectedFeatureIdForPopup = f.id
                                },
                                border = BorderStroke(1.dp, Color(f.colorHex).copy(alpha = 0.6f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clip(CircleShape)
                                            .background(Color(f.colorHex))
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(f.name, fontWeight = FontWeight.Bold)
                                        val info = when (f.type) {
                                            MapFeatureType.POINT -> f.coordinates.firstOrNull()?.let {
                                                String.format(Locale.US, "نقطه • %.5f, %.5f", it.lat, it.lon)
                                            } ?: "نقطه"
                                            MapFeatureType.POLYLINE -> "خط • ${formatGeoLength(GeoCalculator.polylineLengthMeters(f.coordinates))}"
                                            MapFeatureType.TRACK -> "ترک GPS • ${formatGeoLength(GeoCalculator.polylineLengthMeters(f.coordinates))} (${f.coordinates.size} نقطه)"
                                            MapFeatureType.POLYGON -> "چندضلعی • ${formatGeoArea(GeoCalculator.geographicPolygonAreaSqMeters(f.coordinates))}"
                                        }
                                        val photoSuffix = if (f.photoPaths.isNotEmpty()) " • ${f.photoPaths.size} عکس" else ""
                                        Text(
                                            info + photoSuffix,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (f.notes.isNotBlank()) {
                                            Text(f.notes, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                    IconButton(onClick = { vm.deleteMapFeature(f) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "حذف عارضه", tint = Color(0xFFC62828))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
