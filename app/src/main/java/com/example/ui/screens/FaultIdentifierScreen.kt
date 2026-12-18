package com.example.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.FaultAnalysisResult
import com.example.ai.FaultAnalysisUiState
import com.example.ai.FaultClassificationType
import com.example.ai.FaultFieldClues
import com.example.viewmodel.GeoViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FaultIdentifierScreen(
    vm: GeoViewModel,
    onBack: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenMap: () -> Unit = {}
) {
    val context = LocalContext.current
    val analysisState by vm.faultAnalysisState.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedImageUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var fieldNotes by remember { mutableStateOf("") }
    var fieldClues by remember { mutableStateOf(FaultFieldClues()) }
    var showOpenCvOverlay by remember { mutableStateOf(true) }
    var localError by remember { mutableStateOf<String?>(null) }
    var mapSaveFeedback by remember { mutableStateOf<String?>(null) }
    var resultPendingMapDialog by remember { mutableStateOf<FaultAnalysisResult?>(null) }

    val previewBitmap by produceState<ImageBitmap?>(initialValue = null, selectedImageUri) {
        val uri = selectedImageUri
        value = if (uri == null) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it, null, bounds)
                    }
                    var sample = 1
                    while (bounds.outWidth / sample > 1080 || bounds.outHeight / sample > 1080) {
                        sample *= 2
                    }
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                    context.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it, null, opts)?.asImageBitmap()
                    }
                }.getOrNull()
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            selectedImageUri = uri
            localError = null
            mapSaveFeedback = null
            vm.resetFaultAnalysisState()
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { captured ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (captured && uri != null) {
            selectedImageUri = uri
            localError = null
            mapSaveFeedback = null
            vm.resetFaultAnalysisState()
        }
    }

    fun launchCamera() {
        runCatching {
            val file = File(context.cacheDir, "fault_scan_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        }.onFailure {
            pendingCameraUri = null
            localError = "دوربین در این دستگاه در دسترس نیست."
        }
    }

    val activeOverlayBitmap: ImageBitmap? = remember(analysisState, showOpenCvOverlay) {
        if (!showOpenCvOverlay) null
        else (analysisState as? FaultAnalysisUiState.Success)?.result?.overlayBitmap?.asImageBitmap()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                    }
                },
                title = { Text("تشخیص نوع گسل (OpenCV آفلاین)") }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("تشخیص با دوربین و OpenCV") },
                    icon = { Icon(Icons.Default.FlashOn, contentDescription = null) },
                    modifier = Modifier.testTag("fault_tab_vision")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("راهنمای ساختاری گسل") },
                    icon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null) },
                    modifier = Modifier.testTag("fault_tab_guide")
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (selectedTab == 1) {
                    FaultFieldGuideSection()
                } else {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Default.OfflinePin,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                "تحلیل آفلاین با کتابخانه OpenCV بدون نیاز به اینترنت: استخراج خطواره گسل، زاویه شیب (HoughLinesP)، جهت جابه‌جایی فرادیواره و رسم روی تصویر.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                contentAlignment = Alignment.Center
                            ) {
                                val displayed = activeOverlayBitmap ?: previewBitmap
                                if (displayed != null) {
                                    Image(
                                        bitmap = displayed,
                                        contentDescription = "تصویر رخنمون گسل و خطواره OpenCV",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(16.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.CameraAlt,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(44.dp)
                                        )
                                        Text(
                                            "از رخنمون گسل (جابه‌جایی لایه‌ها یا صفحه گسل) عکس بگیرید",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            "بدون عکس هم می‌توانید نشانه‌های ساختاری زیر را انتخاب و نوع گسل را مشخص کنید.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            if ((analysisState as? FaultAnalysisUiState.Success)?.result?.overlayBitmap != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "نمایش خطوط گسل (قرمز) و لایه‌بندی (فیروزه‌ای) OpenCV",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Switch(
                                        checked = showOpenCvOverlay,
                                        onCheckedChange = { showOpenCvOverlay = it },
                                        modifier = Modifier.testTag("fault_overlay_toggle")
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = { launchCamera() },
                                    modifier = Modifier.weight(1f).testTag("fault_camera_button")
                                ) {
                                    Icon(Icons.Default.PhotoCamera, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("عکس با دوربین")
                                }
                                FilledTonalButton(
                                    onClick = {
                                        galleryLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    modifier = Modifier.weight(1f).testTag("fault_gallery_button")
                                ) {
                                    Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("انتخاب از گالری")
                                }
                            }
                        }
                    }

                    FaultCluesSelectorCard(
                        clues = fieldClues,
                        onCluesChange = { fieldClues = it }
                    )

                    OutlinedTextField(
                        value = fieldNotes,
                        onValueChange = { fieldNotes = it },
                        label = { Text("مشاهدات ساختاری کاربر (اختیاری)") },
                        placeholder = { Text("مثلاً: جابه‌جایی افقی، راندگی کم‌شیب، خش‌لغز قائم، گوج رسی...") },
                        singleLine = false,
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("fault_notes_input")
                    )

                    val canRunOffline = selectedImageUri != null || fieldClues.hasAnyClue() || fieldNotes.isNotBlank()
                    val isBusy = analysisState is FaultAnalysisUiState.Loading

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                mapSaveFeedback = null
                                localError = null
                                vm.analyzeFaultOffline(context, selectedImageUri, fieldClues, fieldNotes)
                            },
                            enabled = canRunOffline && !isBusy,
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("fault_analyze_offline_button")
                        ) {
                            Icon(Icons.Default.Memory, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("تحلیل آفلاین با OpenCV (بدون اینترنت)")
                        }

                        OutlinedButton(
                            onClick = {
                                val uri = selectedImageUri
                                if (uri != null) {
                                    mapSaveFeedback = null
                                    localError = null
                                    vm.analyzeFaultOnline(context, uri, fieldNotes, fieldClues)
                                }
                            },
                            enabled = selectedImageUri != null && !isBusy,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("fault_analyze_online_button")
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("تحلیل تکمیلی آنلاین (Gemini AI)")
                        }
                    }

                    localError?.let { msg ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = msg,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }

                    when (val state = analysisState) {
                        FaultAnalysisUiState.Idle -> Unit
                        FaultAnalysisUiState.Loading -> {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                    Column {
                                        Text("در حال پردازش خطواره‌ها و ساختار گسل...", fontWeight = FontWeight.Bold)
                                        Text(
                                            "اجرای فیلتر Canny، تبدیل Hough و تحلیل جابه‌جایی بلوک‌ها",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                        is FaultAnalysisUiState.Error -> {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        "خطا در تحلیل گسل",
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Text(
                                        state.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Button(
                                        onClick = {
                                            vm.analyzeFaultOffline(context, selectedImageUri, fieldClues, fieldNotes)
                                        }
                                    ) {
                                        Text("اجرای تحلیل آفلاین OpenCV")
                                    }
                                }
                            }
                        }
                        is FaultAnalysisUiState.Success -> {
                            var confirmedType by remember(state.result) { mutableStateOf(state.result.faultType) }
                            var confirmedDipText by remember(state.result) {
                                mutableStateOf(state.result.measuredDipDeg.roundToInt().toString())
                            }
                            var isFieldVerified by remember(state.result) { mutableStateOf(false) }

                            val effectiveResult = remember(state.result, confirmedType, confirmedDipText, isFieldVerified) {
                                val dipVal = confirmedDipText.replace(',', '.').toFloatOrNull()?.coerceIn(5f, 90f)
                                    ?: state.result.measuredDipDeg
                                val prefix = if (isFieldVerified) "[تأیید صحرایی کارشناس]" else "[پیشنهاد اولیه OpenCV — نیازمند تأیید صحرایی]"
                                state.result.copy(
                                    faultType = confirmedType,
                                    faultNameFa = confirmedType.titleFa,
                                    faultNameEn = confirmedType.titleEn,
                                    tectonicRegimeFa = confirmedType.regimeFa,
                                    measuredDipDeg = dipVal,
                                    colorHex = confirmedType.colorHex,
                                    structureKind = confirmedType.structureKind,
                                    displacementSummary = "$prefix\n${state.result.displacementSummary}"
                                )
                            }

                            FaultAnalysisResultCard(
                                result = state.result,
                                confirmedType = confirmedType,
                                onConfirmedTypeChange = { confirmedType = it },
                                confirmedDipText = confirmedDipText,
                                onConfirmedDipChange = { confirmedDipText = it },
                                isFieldVerified = isFieldVerified,
                                onFieldVerifiedChange = { isFieldVerified = it },
                                mapSaveFeedback = mapSaveFeedback,
                                onApplyToEditor = {
                                    vm.applyIdentifiedFaultToEditor(effectiveResult)
                                    onOpenEditor()
                                },
                                onSaveToMap = {
                                    mapSaveFeedback = null
                                    resultPendingMapDialog = effectiveResult
                                },
                                onOpenMap = onOpenMap
                            )
                        }
                    }
                }
            }
        }
    }

    resultPendingMapDialog?.let { targetResult ->
        SaveFaultToMapDialog(
            result = targetResult,
            capturedImageUri = selectedImageUri,
            initialUserNotes = fieldNotes,
            onDismiss = { resultPendingMapDialog = null },
            onSave = { pointName, lat, lon, altM, notes, attachPhoto, openMap ->
                resultPendingMapDialog = null
                vm.saveFaultIdentificationToMap(
                    context = context,
                    result = targetResult,
                    pointName = pointName,
                    lat = lat,
                    lon = lon,
                    altitudeM = altM,
                    notes = notes,
                    attachPhotoUri = if (attachPhoto) selectedImageUri else null,
                    focusOnMap = true
                ) { ok, msg ->
                    mapSaveFeedback = msg
                    if (ok && openMap) {
                        onOpenMap()
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FaultAnalysisResultCard(
    result: FaultAnalysisResult,
    confirmedType: FaultClassificationType,
    onConfirmedTypeChange: (FaultClassificationType) -> Unit,
    confirmedDipText: String,
    onConfirmedDipChange: (String) -> Unit,
    isFieldVerified: Boolean,
    onFieldVerifiedChange: (Boolean) -> Unit,
    mapSaveFeedback: String?,
    onApplyToEditor: () -> Unit,
    onSaveToMap: () -> Unit,
    onOpenMap: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("fault_result_card"),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Color(confirmedType.colorHex).copy(alpha = 0.75f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth().testTag("fault_screening_disclaimer")
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "غربالگری هندسی غیرقطعی: زاویه استخراج‌شده توسط OpenCV شیب ظاهری در صفحه عکس است؛ پیش از طراحی سازه، شیب واقعی و خش‌لغز (Slickenside) را در صحرا کنترل کنید.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssistChip(
                    onClick = {},
                    leadingIcon = {
                        Icon(
                            if (result.isOfflineResult) Icons.Default.Memory else Icons.Default.CloudDone,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = {
                        Text(
                            if (result.isOfflineResult) "پردازش آفلاین OpenCV"
                            else "تحلیل آنلاین Gemini + OpenCV"
                        )
                    }
                )
                AssistChip(
                    onClick = {},
                    label = { Text("امتیاز مدل ${result.confidencePercent}%") }
                )
            }

            if (result.visualEvidenceSummary.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "شواهد هندسی استخراج‌شده از تصویر (Observed Evidence)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = result.visualEvidenceSummary,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }

            Text(
                "فرضیه پیشنهادی مدل (Model Hypothesis)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color(result.colorHex))
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = result.faultNameFa,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${result.faultNameEn} • ${result.tectonicRegimeFa}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(result.colorHex).copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "شیب ظاهری ${result.measuredDipDeg.toInt()}°",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(result.colorHex),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            if (result.displacementSummary.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("سازوکار جابه‌جایی بلوک‌ها", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                        Text(result.displacementSummary, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (result.engineeringHazards.isNotBlank()) {
                Text("ریسک‌های مهندسی و ژئوتکنیکی", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text(result.engineeringHazards, style = MaterialTheme.typography.bodySmall)
            }

            if (result.fieldVerificationTips.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("توصیه بررسی صحرایی", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                        Text(result.fieldVerificationTips, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (result.alternatives.isNotEmpty()) {
                Text("احتمال‌های ساختاری نزدیک:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    result.alternatives.forEach { alt ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(alt.nameFa, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                    Text(alt.reason, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(
                                    "${alt.confidencePercent}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            // Field confirmation & type override section
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "تأیید و انتخاب نوع گسل پس از بازدید صحرایی",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                if (isFieldVerified) "نتیجه با وضعیت تأیید صحرایی ثبت می‌شود"
                                else "در صورت اصلاح نوع یا شیب گسل، وضعیت را تأیید کنید",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = isFieldVerified,
                            onCheckedChange = onFieldVerifiedChange,
                            modifier = Modifier.testTag("fault_confirm_toggle")
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FaultClassificationType.entries.forEach { ft ->
                            FilterChip(
                                selected = confirmedType == ft,
                                onClick = {
                                    onConfirmedTypeChange(ft)
                                    onFieldVerifiedChange(true)
                                },
                                label = { Text(ft.titleFa, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = confirmedDipText,
                        onValueChange = onConfirmedDipChange,
                        label = { Text("شیب نهایی گسل (۵ تا ۹۰ درجه)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("fault_confirmed_dip_input")
                    )
                }
            }

            HorizontalDivider()

            Button(
                onClick = onApplyToEditor,
                modifier = Modifier.fillMaxWidth().testTag("fault_apply_to_editor")
            ) {
                Icon(Icons.Default.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("اعمال گسل و زاویه شیب در مقطع زمین‌شناسی")
            }

            FilledTonalButton(
                onClick = onSaveToMap,
                modifier = Modifier.fillMaxWidth().testTag("fault_save_to_map")
            ) {
                Icon(Icons.Default.AddLocationAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("ثبت موقعیت گسل روی نقشه (با GPS)")
            }

            mapSaveFeedback?.let { feedback ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = feedback,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onOpenMap) {
                            Text("نمایش نقشه")
                        }
                    }
                }
            }
        }
    }
}
