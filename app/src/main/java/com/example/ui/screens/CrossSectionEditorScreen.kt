package com.example.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.entity.GeoCatalogItemEntity
import com.example.domain.model.*
import com.example.ui.components.GeoDrawingCanvas
import com.example.viewmodel.GeoViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CrossSectionEditorScreen(
    vm: GeoViewModel,
    onBack: () -> Unit,
    onExport: () -> Unit,
    onOpenClino: () -> Unit = {}
) {
    val project by vm.currentProject.collectAsStateWithLifecycle()
    val layers by vm.layers.collectAsStateWithLifecycle()
    val structures by vm.structures.collectAsStateWithLifecycle()
    val catalog by vm.catalogItems.collectAsStateWithLifecycle()

    val toolMode by vm.toolMode.collectAsStateWithLifecycle()
    val selectedLayerId by vm.selectedLayerId.collectAsStateWithLifecycle()
    val activeRock by vm.activeRockName.collectAsStateWithLifecycle()
    val activeColor by vm.activeColorHex.collectAsStateWithLifecycle()
    val activeHatch by vm.activeHatch.collectAsStateWithLifecycle()
    val activeDip by vm.activeDipDeg.collectAsStateWithLifecycle()
    val activeStrike by vm.activeStrikeDeg.collectAsStateWithLifecycle()
    val activeThick by vm.activeThicknessM.collectAsStateWithLifecycle()
    val canUndo by vm.canUndo.collectAsStateWithLifecycle()
    val canRedo by vm.canRedo.collectAsStateWithLifecycle()

    var showSidePanel by remember { mutableStateOf(false) }
    var measuredDist by remember { mutableStateOf<Double?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                    }
                },
                title = {
                    Column {
                        Text(project?.name ?: "مقطع زمین‌شناسی", maxLines = 1, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "ابزار: ${toolMode.titleFa} | سنگ: $activeRock | مقیاس 1:${project?.scaleDenominator ?: 1000}",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { vm.undo() }, enabled = canUndo, modifier = Modifier.testTag("undo_button")) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "بازگردانی")
                    }
                    IconButton(onClick = { vm.redo() }, enabled = canRedo, modifier = Modifier.testTag("redo_button")) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "تکرار")
                    }
                    IconButton(onClick = { vm.saveNow() }, modifier = Modifier.testTag("save_section_button")) {
                        Icon(Icons.Default.Save, contentDescription = "ذخیره")
                    }
                    IconButton(onClick = onOpenClino, modifier = Modifier.testTag("editor_clino_button")) {
                        Icon(Icons.Default.Explore, contentDescription = "Clino شیب‌سنج و قطب‌نما")
                    }
                    IconButton(onClick = onExport, modifier = Modifier.testTag("editor_export_button")) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = "خروجی")
                    }
                    IconButton(onClick = { showSidePanel = !showSidePanel }, modifier = Modifier.testTag("toggle_side_panel")) {
                        Icon(Icons.Default.Tune, contentDescription = "پنل سنگ و لایه")
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val tools = listOf(
                        ToolMode.PAN_ZOOM to Icons.Default.PanTool,
                        ToolMode.DRAW_LAYER to Icons.Default.Draw,
                        ToolMode.EDIT_VERTEX to Icons.Default.Edit,
                        ToolMode.DRAW_FAULT to Icons.Default.FlashOn,
                        ToolMode.DRAW_FOLD to Icons.Default.Waves,
                        ToolMode.DRAW_ALTERATION to Icons.Default.Grain,
                        ToolMode.MEASURE to Icons.Default.Straighten
                    )
                    tools.forEach { (mode, icon) ->
                        val selected = toolMode == mode
                        FilterChip(
                            selected = selected,
                            onClick = { vm.toolMode.value = mode },
                            label = { Text(mode.titleFa) },
                            leadingIcon = { Icon(icon, contentDescription = mode.titleFa, modifier = Modifier.size(18.dp)) },
                            modifier = Modifier.testTag("tool_${mode.name.lowercase()}")
                        )
                    }
                }
            }
        }
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            val isTabletLayout = maxWidth > 760.dp

            Row(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    GeoDrawingCanvas(
                        layers = layers,
                        structures = structures,
                        selectedLayerId = selectedLayerId,
                        toolMode = toolMode,
                        activeColorHex = activeColor,
                        activeScaleDenominator = project?.scaleDenominator ?: 1000,
                        onAddLayerPoints = { vm.addLayerFromPoints(it) },
                        onAddStructurePoints = { pts, kind -> vm.addStructureFromPoints(pts, kind) },
                        onBeginVertexDrag = { vm.recordUndoSnapshot() },
                        onUpdateVertex = { lid, idx, pt -> vm.updateLayerVertex(lid, idx, pt) },
                        onSelectLayer = { vm.selectedLayerId.value = it },
                        onMeasureDistanceMeters = { measuredDist = it }
                    )

                    if (measuredDist != null && toolMode == ToolMode.MEASURE) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(12.dp),
                            color = Color(0xDD263238),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = "فاصله اندازه‌گیری‌شده: ${"%.1f".format(measuredDist)} متر",
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                if (isTabletLayout || showSidePanel) {
                    Surface(
                        modifier = Modifier
                            .width(295.dp)
                            .fillMaxHeight(),
                        tonalElevation = 4.dp,
                        shadowElevation = 6.dp
                    ) {
                        RockAndLayerSidePanel(
                            catalog = catalog,
                            layers = layers,
                            structures = structures,
                            activeRock = activeRock,
                            activeColor = activeColor,
                            activeHatch = activeHatch,
                            activeDip = activeDip,
                            activeStrike = activeStrike,
                            activeThickness = activeThick,
                            onSelectPreset = { name, color, hatch ->
                                vm.activeRockName.value = name
                                vm.activeColorHex.value = color
                                vm.activeHatch.value = hatch
                            },
                            onColorChange = { vm.activeColorHex.value = it },
                            onHatchChange = { vm.activeHatch.value = it },
                            onDipChange = { vm.activeDipDeg.value = it },
                            onStrikeChange = { vm.activeStrikeDeg.value = it },
                            onThicknessChange = { vm.activeThicknessM.value = it },
                            onToggleLayer = { vm.toggleLayerVisibility(it) },
                            onDeleteLayer = { vm.deleteLayer(it) },
                            onDeleteStructure = { vm.deleteStructure(it) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RockAndLayerSidePanel(
    catalog: List<GeoCatalogItemEntity>,
    layers: List<GeoLayerItem>,
    structures: List<GeoStructureItem>,
    activeRock: String,
    activeColor: Long,
    activeHatch: HatchPattern,
    activeDip: Float,
    activeStrike: Float,
    activeThickness: Float,
    onSelectPreset: (String, Long, HatchPattern) -> Unit,
    onColorChange: (Long) -> Unit,
    onHatchChange: (HatchPattern) -> Unit,
    onDipChange: (Float) -> Unit,
    onStrikeChange: (Float) -> Unit,
    onThicknessChange: (Float) -> Unit,
    onToggleLayer: (String) -> Unit,
    onDeleteLayer: (String) -> Unit,
    onDeleteStructure: (String) -> Unit
) {
    val palette = listOf(0xFF64B5F6L, 0xFFFFD54FL, 0xFFA1887FL, 0xFFE57373L, 0xFF78909CL, 0xFF81C784L, 0xFFBA68C8L, 0xFFFF8A65L)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("انتخاب سنگ و الگوی هاشور", fontWeight = FontWeight.Bold)
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                palette.forEach { c ->
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(c))
                            .border(if (c == activeColor) 2.5.dp else 1.dp, Color.Black, CircleShape)
                            .clickable { onColorChange(c) }
                    )
                }
            }
        }
        item {
            Text("الگوی هاشور:", style = MaterialTheme.typography.labelMedium)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                HatchPattern.entries.forEach { h ->
                    FilterChip(
                        selected = h == activeHatch,
                        onClick = { onHatchChange(h) },
                        label = { Text(h.titleFa, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }
        item {
            Text("شیب: ${activeDip.toInt()}° | امتداد: ${activeStrike.toInt()}° | ضخامت: ${activeThickness.toInt()}m", style = MaterialTheme.typography.labelMedium)
            Slider(value = activeDip, onValueChange = onDipChange, valueRange = 0f..90f)
            Slider(value = activeStrike, onValueChange = onStrikeChange, valueRange = 0f..360f)
            Slider(value = activeThickness, onValueChange = onThicknessChange, valueRange = 5f..300f)
        }
        item {
            Text("بانک واحدهای سنگی (لمس برای انتخاب):", fontWeight = FontWeight.Bold)
        }
        items(catalog.take(12), key = { it.id }) { item ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (item.nameFa == activeRock) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .clickable {
                        val h = runCatching { HatchPattern.valueOf(item.hatchPattern) }.getOrDefault(HatchPattern.SOLID)
                        onSelectPreset(item.nameFa, item.colorHex, h)
                    }
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(16.dp).background(Color(item.colorHex), CircleShape))
                Spacer(Modifier.width(8.dp))
                Text("${item.nameFa} (${item.symbolCode})", style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            HorizontalDivider()
            Text("لایه‌های رسم‌شده (${layers.size}):", fontWeight = FontWeight.Bold)
        }
        items(layers, key = { it.id }) { l ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(Modifier.size(14.dp).background(Color(l.colorHex), CircleShape))
                    Spacer(Modifier.width(6.dp))
                    Text(l.name, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
                IconButton(onClick = { onToggleLayer(l.id) }) {
                    Icon(
                        if (l.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        contentDescription = "تغییر نمایش لایه",
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = { onDeleteLayer(l.id) }) {
                    Icon(Icons.Default.Delete, contentDescription = "حذف لایه", modifier = Modifier.size(18.dp), tint = Color(0xFFC62828))
                }
            }
        }
        if (structures.isNotEmpty()) {
            item {
                HorizontalDivider()
                Text("ساختارها (${structures.size}):", fontWeight = FontWeight.Bold)
            }
            items(structures, key = { it.id }) { st ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(Modifier.size(14.dp).background(Color(st.colorHex), CircleShape))
                        Spacer(Modifier.width(6.dp))
                        Text(st.name, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                    IconButton(onClick = { onDeleteStructure(st.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "حذف ساختار", modifier = Modifier.size(18.dp), tint = Color(0xFFC62828))
                    }
                }
            }
        }
    }
}
