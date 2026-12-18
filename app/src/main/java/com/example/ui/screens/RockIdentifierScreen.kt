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
import com.example.ai.RockAnalysisResult
import com.example.ai.RockAnalysisUiState
import com.example.ai.RockFieldClues
import com.example.viewmodel.GeoViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RockIdentifierScreen(
    vm: GeoViewModel,
    onBack: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenMap: () -> Unit = {}
) {
    val context = LocalContext.current
    val analysisState by vm.rockAnalysisState.collectAsStateWithLifecycle()
    val catalogItems by vm.catalogItems.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedImageUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var fieldNotes by remember { mutableStateOf("") }
    var fieldClues by remember { mutableStateOf(RockFieldClues()) }
    var localError by remember { mutableStateOf<String?>(null) }
    var savedToCatalogBanner by remember { mutableStateOf(false) }
    var mapSaveFeedback by remember { mutableStateOf<String?>(null) }
    var resultPendingMapDialog by remember { mutableStateOf<RockAnalysisResult?>(null) }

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
            savedToCatalogBanner = false
            vm.resetRockAnalysisState()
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
            savedToCatalogBanner = false
            vm.resetRockAnalysisState()
        }
    }

    fun launchCamera() {
        runCatching {
            val file = File(context.cacheDir, "rock_scan_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        }.onFailure {
            pendingCameraUri = null
            localError = "دوربین در این دستگاه در دسترس نیست."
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
                title = { Text("تشخیص نوع سنگ و راهنمای صحرایی") }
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
                    text = { Text("تشخیص با تصویر") },
                    icon = { Icon(Icons.Default.CameraAlt, contentDescription = null) },
                    modifier = Modifier.testTag("rock_tab_vision")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("راهنمای صحرایی (آفلاین)") },
                    icon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null) },
                    modifier = Modifier.testTag("rock_tab_guide")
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
                    RockFieldGuideSection(
                        catalogItems = catalogItems,
                        onApplyProfileToEditor = { profile ->
                            vm.applyOfflineProfileToEditor(profile)
                            onOpenEditor()
                        }
                    )
                } else {
                    // Offline-capable explanation banner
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
                                "در کوهستان و صحرا بدون اینترنت از «تحلیل آفلاین» (پردازش رنگ، بافت، برگوارگی و تست‌های صحرایی در گوشی) استفاده کنید.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    // Image Capture / Preview Card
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
                                    .height(210.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                contentAlignment = Alignment.Center
                            ) {
                                val bmp = previewBitmap
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = "تصویر نمونه سنگ",
                                        contentScale = ContentScale.Crop,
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
                                            "از سطح تازه یا رخنمون سنگ عکس بگیرید یا از گالری انتخاب کنید",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            "حتی بدون عکس نیز می‌توانید نشانه‌های صحرایی زیر را انتخاب و تحلیل آفلاین را اجرا کنید.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = { launchCamera() },
                                    modifier = Modifier.weight(1f).testTag("rock_camera_button")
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
                                    modifier = Modifier.weight(1f).testTag("rock_gallery_button")
                                ) {
                                    Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("انتخاب از گالری")
                                }
                            }
                        }
                    }

                    // Structured offline + online field clues card
                    FieldCluesSelectorCard(
                        clues = fieldClues,
                        onCluesChange = { fieldClues = it }
                    )

                    OutlinedTextField(
                        value = fieldNotes,
                        onValueChange = { fieldNotes = it },
                        label = { Text("یادداشت صحرایی تکمیلی (اختیاری)") },
                        placeholder = { Text("مثلاً: فلفل‌نمکی، بوی خاک خیس، رگچه کوارتز...") },
                        singleLine = false,
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("rock_notes_input")
                    )

                    // Action Buttons: Offline Vision + Online Cloud AI
                    val canRunOffline = selectedImageUri != null || fieldClues.hasAnyClue() || fieldNotes.isNotBlank()
                    val isBusy = analysisState is RockAnalysisUiState.Loading

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                savedToCatalogBanner = false
                                localError = null
                                vm.analyzeRockOffline(context, selectedImageUri, fieldClues, fieldNotes)
                            },
                            enabled = canRunOffline && !isBusy,
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("rock_analyze_offline_button")
                        ) {
                            Icon(Icons.Default.Memory, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("تحلیل آفلاین (بدون نیاز به اینترنت)")
                        }

                        OutlinedButton(
                            onClick = {
                                val uri = selectedImageUri
                                if (uri != null) {
                                    savedToCatalogBanner = false
                                    localError = null
                                    vm.analyzeRockFromUri(context, uri, fieldNotes, fieldClues)
                                }
                            },
                            enabled = selectedImageUri != null && !isBusy,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("rock_analyze_button")
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("تحلیل پیشرفته آنلاین (نیازمند اینترنت)")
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
                        RockAnalysisUiState.Idle -> Unit
                        RockAnalysisUiState.Loading -> {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                    Column {
                                        Text("در حال پردازش تصویر و نشانه‌های سنگ...", fontWeight = FontWeight.Bold)
                                        Text(
                                            "استخراج طیف رنگ، دانه‌بندی، جهت‌یافتگی بافت و تطابق با بانک سنگ",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                        is RockAnalysisUiState.Error -> {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        "عدم موفقیت در تحلیل آنلاین",
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Text(
                                        state.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                vm.analyzeRockOffline(context, selectedImageUri, fieldClues, fieldNotes)
                                            }
                                        ) {
                                            Text("تحلیل آفلاین همین نمونه")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                selectedImageUri?.let {
                                                    vm.analyzeRockFromUri(context, it, fieldNotes, fieldClues)
                                                }
                                            }
                                        ) {
                                            Text("تلاش مجدد")
                                        }
                                    }
                                }
                            }
                        }
                        is RockAnalysisUiState.Success -> {
                            var confirmedRockName by remember(state.result) { mutableStateOf(state.result.rockNameFa) }
                            var isFieldVerified by remember(state.result) { mutableStateOf(false) }

                            val effectiveResult = remember(state.result, confirmedRockName, isFieldVerified) {
                                val cleanName = confirmedRockName.trim().ifBlank { state.result.rockNameFa }
                                val verificationBadge = if (isFieldVerified) {
                                    "[تأیید صحرایی/آزمایشگاهی کاربر]"
                                } else {
                                    "[پیشنهاد اولیه نرم‌افزار — نیازمند تأیید]"
                                }
                                state.result.copy(
                                    rockNameFa = cleanName,
                                    engineeringNotes = "$verificationBadge\n${state.result.engineeringNotes}"
                                )
                            }

                            RockAnalysisResultCard(
                                result = state.result,
                                confirmedName = confirmedRockName,
                                onConfirmedNameChange = { confirmedRockName = it },
                                isFieldVerified = isFieldVerified,
                                onFieldVerifiedChange = { isFieldVerified = it },
                                savedToCatalog = savedToCatalogBanner,
                                mapSaveFeedback = mapSaveFeedback,
                                onSaveToCatalog = {
                                    vm.saveIdentifiedRockToCatalog(effectiveResult)
                                    savedToCatalogBanner = true
                                },
                                onApplyToEditor = {
                                    vm.applyIdentifiedRockToEditor(effectiveResult)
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
        SaveRockToMapDialog(
            result = targetResult,
            capturedImageUri = selectedImageUri,
            initialUserNotes = fieldNotes,
            onDismiss = { resultPendingMapDialog = null },
            onSave = { pointName, lat, lon, altM, notes, attachPhoto, openMap ->
                resultPendingMapDialog = null
                vm.saveRockIdentificationToMap(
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
private fun RockAnalysisResultCard(
    result: RockAnalysisResult,
    confirmedName: String,
    onConfirmedNameChange: (String) -> Unit,
    isFieldVerified: Boolean,
    onFieldVerifiedChange: (Boolean) -> Unit,
    savedToCatalog: Boolean,
    mapSaveFeedback: String?,
    onSaveToCatalog: () -> Unit,
    onApplyToEditor: () -> Unit,
    onSaveToMap: () -> Unit,
    onOpenMap: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("rock_result_card"),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Color(result.colorHex).copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Non-definitive screening disclaimer
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth().testTag("rock_screening_disclaimer")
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
                        text = "غربالگری اولیه غیرقطعی: رنگ و بافت تصویر کانی‌شناسی را اثبات نمی‌کنند. برای ثبت مهندسی، تست سختی، اسید HCl یا آزمایشگاه را تأیید کنید.",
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
                            if (result.isOfflineResult) "پردازش آفلاین درون‌دستگاهی"
                            else "تحلیل هوشمند آنلاین"
                        )
                    }
                )
                AssistChip(
                    onClick = {},
                    label = { Text("امتیاز شباهت ${result.confidencePercent}%") }
                )
            }

            // Section 1: Observed Features (Image + Clues)
            if (result.visionMetricsSummary.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "شواهد دیده‌شده در تصویر (Observed Features)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = result.visionMetricsSummary,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }

            // Section 2: Model Hypothesis / Top Candidate
            Text(
                "فرضیه اول مدل (Model Hypothesis)",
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
                        text = result.rockNameFa,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${result.rockNameEn} • رده: ${result.category}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (result.textureAndGrain.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("بافت و دانه‌بندی شاخص", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                        Text(result.textureAndGrain, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (result.dominantMinerals.isNotEmpty()) {
                Text("کانی‌های مورد انتظار در این رده", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    result.dominantMinerals.forEach { mineral ->
                        SuggestionChip(onClick = {}, label = { Text(mineral) })
                    }
                }
            }

            if (result.engineeringNotes.isNotBlank()) {
                Text("مشخصات مهندسی مرجع", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text(result.engineeringNotes, style = MaterialTheme.typography.bodySmall)
            }

            if (result.fieldVerificationTips.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("آزمون‌های صحرایی لازم برای تأیید", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                        Text(result.fieldVerificationTips, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (result.alternatives.isNotEmpty()) {
                Text("نامزدهای محتمل دیگر (لمس برای انتخاب):", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    result.alternatives.forEach { alt ->
                        Surface(
                            onClick = {
                                onConfirmedNameChange(alt.nameFa)
                                onFieldVerifiedChange(true)
                            },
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
                                    Text(
                                        "${alt.nameFa} (${alt.category})",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        alt.reason,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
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

            // Field / Lab Confirmation Section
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
                                "تأیید صحرایی / آزمایشگاهی کارشناس",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                if (isFieldVerified) "به‌عنوان تشخیص تأییدشده ذخیره می‌شود"
                                else "در صورت اطمینان از آزمون صحرایی تیک بزنید یا نام سنگ را اصلاح کنید",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = isFieldVerified,
                            onCheckedChange = onFieldVerifiedChange,
                            modifier = Modifier.testTag("rock_confirm_toggle")
                        )
                    }
                    OutlinedTextField(
                        value = confirmedName,
                        onValueChange = onConfirmedNameChange,
                        label = { Text("نام نهایی سنگ جهت ثبت (قابل ویرایش)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("rock_confirmed_name_input")
                    )
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onSaveToCatalog,
                    enabled = !savedToCatalog,
                    modifier = Modifier.weight(1f).testTag("rock_save_to_catalog")
                ) {
                    Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (savedToCatalog) "ثبت شد" else "ثبت در بانک سنگ")
                }
                Button(
                    onClick = onApplyToEditor,
                    modifier = Modifier.weight(1f).testTag("rock_apply_to_editor")
                ) {
                    Icon(Icons.Default.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("استفاده در مقطع")
                }
            }

            FilledTonalButton(
                onClick = onSaveToMap,
                modifier = Modifier.fillMaxWidth().testTag("rock_save_to_map")
            ) {
                Icon(Icons.Default.AddLocationAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("ثبت موقعیت سنگ روی نقشه (با GPS)")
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
