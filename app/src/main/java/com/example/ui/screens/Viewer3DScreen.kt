package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.calc.BlockGridResolution
import com.example.domain.calc.OreReserveEstimator
import com.example.domain.calc.ReserveEstimationMethod
import com.example.ui.components.Geo3DViewer
import com.example.viewmodel.GeoViewModel
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Viewer3DScreen(
    vm: GeoViewModel,
    onBack: () -> Unit,
    onOpenBoreholes: () -> Unit = {}
) {
    val layers by vm.layers.collectAsStateWithLifecycle()
    val structures by vm.structures.collectAsStateWithLifecycle()
    val boreholes by vm.boreholes.collectAsStateWithLifecycle()

    var showLayers by remember { mutableStateOf(true) }
    var showFaults by remember { mutableStateOf(true) }
    var showBoreholes by remember { mutableStateOf(true) }
    var showOreBody by remember { mutableStateOf(true) }
    var showReserveSheet by remember { mutableStateOf(false) }

    val availableElements = remember(boreholes) {
        OreReserveEstimator.availableElements(boreholes)
    }
    var selectedElement by remember(availableElements) {
        mutableStateOf(availableElements.firstOrNull() ?: "")
    }
    var method by remember { mutableStateOf(ReserveEstimationMethod.BLOCK_MODEL_IDW) }
    var gridResolution by remember { mutableStateOf(BlockGridResolution.STANDARD) }
    var cutoffText by remember { mutableStateOf("0.3") }
    var sgText by remember { mutableStateOf("2.70") }
    var bufferText by remember { mutableStateOf("25") }

    val cutoffVal = cutoffText.trim().replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.3
    val sgVal = sgText.trim().replace(',', '.').toDoubleOrNull()?.coerceIn(1.2, 6.0) ?: 2.70
    val bufferVal = bufferText.trim().replace(',', '.').toDoubleOrNull()?.coerceIn(5.0, 250.0) ?: 25.0

    val reserveEstimate = remember(boreholes, selectedElement, method, gridResolution, cutoffVal, sgVal, bufferVal) {
        if (boreholes.isEmpty() || selectedElement.isBlank()) {
            null
        } else {
            OreReserveEstimator.estimate(
                boreholes = boreholes,
                elementName = selectedElement,
                cutoffGrade = cutoffVal,
                specificGravity = sgVal,
                bufferMarginM = bufferVal,
                method = method,
                gridResolution = gridResolution
            )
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
                title = { Text("نمایش سه‌بعدی و تخمین ذخیره") },
                actions = {
                    FilledTonalButton(
                        onClick = { showReserveSheet = true },
                        modifier = Modifier.padding(end = 8.dp).testTag("viewer3d_reserve_button")
                    ) {
                        Icon(Icons.Default.Calculate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("تخمین ذخیره")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(
                        "با یک انگشت بچرخانید و با دو انگشت زوم کنید | بلوک‌های زرد تا قرمز نشانگر ذخیره کانی‌دار است",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = showLayers,
                            onClick = { showLayers = !showLayers },
                            label = { Text("لایه‌ها (${layers.size})") }
                        )
                        FilterChip(
                            selected = showFaults,
                            onClick = { showFaults = !showFaults },
                            label = { Text("گسل‌ها (${structures.size})") }
                        )
                        FilterChip(
                            selected = showBoreholes,
                            onClick = { showBoreholes = !showBoreholes },
                            label = { Text("گمانه‌ها (${boreholes.size})") }
                        )
                        FilterChip(
                            selected = showOreBody,
                            onClick = { showOreBody = !showOreBody },
                            label = { Text("توده ذخیره (${reserveEstimate?.oreBlockCount ?: 0})") },
                            modifier = Modifier.testTag("viewer3d_orebody_chip")
                        )
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Geo3DViewer(
                    layers = layers,
                    structures = structures,
                    boreholes = boreholes,
                    oreBlocks = reserveEstimate?.oreBlocks3D ?: emptyList(),
                    showLayers = showLayers,
                    showFaults = showFaults,
                    showBoreholes = showBoreholes,
                    showOreBody = showOreBody,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Live Ore Reserve Strip + Lithology Legend
            Surface(tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                Column {
                    if (reserveEstimate != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showReserveSheet = true }
                                .testTag("viewer3d_reserve_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "برآورد اولیه ${reserveEstimate.elementName}: ${formatTonnage(reserveEstimate.oreTonnageTonnes)} (±${"%.0f".format(Locale.US, reserveEstimate.uncertaintyPercent)}%)",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        "عیار: ${"%.2f".format(Locale.US, reserveEstimate.meanGrade)} ${reserveEstimate.unitLabel} • " +
                                            "ماده خالص: ${"%,.1f".format(Locale.US, reserveEstimate.containedMetalAmount)} ${reserveEstimate.containedMetalUnit}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                TextButton(onClick = { showReserveSheet = true }) {
                                    Text("جزئیات و تنظیمات")
                                }
                            }
                        }
                    }

                    if (showBoreholes && boreholes.isNotEmpty()) {
                        val distinctLithologies = boreholes.flatMap { it.intervals }.distinctBy { it.rockName to it.colorHex }
                        if (distinctLithologies.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("رنگ لیتولوژی گمانه‌ها:", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                                distinctLithologies.forEach { iv ->
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Box(Modifier.size(12.dp).background(Color(iv.colorHex), CircleShape))
                                        Text(iv.rockName, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showReserveSheet) {
        OreReserveBottomSheet(
            boreholes = boreholes,
            availableElements = availableElements,
            selectedElement = selectedElement,
            onSelectElement = { selectedElement = it },
            method = method,
            onSelectMethod = { method = it },
            gridResolution = gridResolution,
            onSelectGridResolution = { gridResolution = it },
            cutoffText = cutoffText,
            onCutoffChange = { cutoffText = it },
            sgText = sgText,
            onSgChange = { sgText = it },
            bufferText = bufferText,
            onBufferChange = { bufferText = it },
            showOreBody = showOreBody,
            onToggleShowOreBody = { showOreBody = it },
            estimate = reserveEstimate,
            onOpenBoreholes = {
                showReserveSheet = false
                onOpenBoreholes()
            },
            onDismiss = { showReserveSheet = false }
        )
    }
}
