package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.*
import com.example.ui.components.BoreholeLogCanvas
import com.example.ui.components.MultiBoreholeSectionCanvas
import com.example.viewmodel.GeoViewModel
import java.util.Locale
import kotlin.math.roundToInt

private fun formatDepth(value: Float): String {
    val rounded = (value * 10f).roundToInt() / 10f
    return if (rounded % 1f == 0f) {
        rounded.toInt().toString()
    } else {
        String.format(Locale.US, "%.1f", rounded)
    }
}

private fun String.toCleanFloatOrNull(): Float? =
    replace('٫', '.').replace(',', '.').trim().toFloatOrNull()

private fun String.toCleanDoubleOrNull(): Double? =
    replace('٫', '.').replace(',', '.').trim().toDoubleOrNull()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoreholeScreen(
    vm: GeoViewModel,
    onBack: () -> Unit
) {
    val boreholes by vm.boreholes.collectAsStateWithLifecycle()
    val projectId by vm.currentProjectId.collectAsStateWithLifecycle()
    var selectedBh by remember { mutableStateOf<BoreholeData?>(null) }
    var showAddBh by remember { mutableStateOf(false) }
    var showAddIntervalFor by remember { mutableStateOf<BoreholeData?>(null) }
    var showAddSampleFor by remember { mutableStateOf<BoreholeData?>(null) }

    val activeBh = selectedBh?.let { sel -> boreholes.firstOrNull { it.id == sel.id } } ?: boreholes.firstOrNull()
    val decimalKeyboard = remember { KeyboardOptions(keyboardType = KeyboardType.Decimal) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                    }
                },
                title = { Text("مدیریت گمانه‌ها و لاگ حفاری") }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddBh = true },
                modifier = Modifier.testTag("add_borehole_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "گمانه جدید")
            }
        }
    ) { padding ->
        if (boreholes.isEmpty()) {
            Box(
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.VerticalAlignBottom, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("هنوز گمانه‌ای ثبت نشده است", style = MaterialTheme.typography.titleMedium)
                    Text("با دکمه + اولین گمانه پروژه را تعریف کنید.", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.padding(padding).fillMaxSize().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (boreholes.size >= 2) {
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(10.dp)) {
                                Text("نمایش چند گمانه در مقطع مشترک", fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(6.dp))
                                MultiBoreholeSectionCanvas(boreholes = boreholes)
                            }
                        }
                    }
                }

                items(boreholes, key = { it.id }) { bh ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { selectedBh = bh },
                        colors = CardDefaults.cardColors(
                            containerColor = if (activeBh?.id == bh.id) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            }
                        )
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("گمانه ${bh.boreholeCode}", fontWeight = FontWeight.Bold)
                                IconButton(onClick = { vm.deleteBorehole(bh) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "حذف گمانه", tint = Color(0xFFC62828))
                                }
                            }
                            Text("مختصات: X=${bh.eastingX}, Y=${bh.northingY}, Z=${bh.elevationZ}", style = MaterialTheme.typography.bodySmall)
                            Text("عمق: ${bh.totalDepthM}m | زاویه: ${bh.inclinationDeg}° | آزیموت: ${bh.azimuthDeg}°", style = MaterialTheme.typography.bodySmall)
                            Text("لایه لیتولوژی: ${bh.intervals.size} | نمونه عیار: ${bh.samples.size}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { showAddIntervalFor = bh },
                                    modifier = Modifier.testTag("add_interval_${bh.boreholeCode}")
                                ) { Text("+ بازه لیتولوژی") }
                                OutlinedButton(
                                    onClick = { showAddSampleFor = bh },
                                    modifier = Modifier.testTag("add_sample_${bh.boreholeCode}")
                                ) { Text("+ نمونه و عیار") }
                            }
                        }
                    }
                }

                activeBh?.let { bh ->
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(
                                    "نمایش گرافیکی لاگ حفاری (${bh.boreholeCode}) • ${bh.intervals.size} لایه",
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(6.dp))
                                BoreholeLogCanvas(
                                    borehole = bh,
                                    modifier = Modifier.testTag("borehole_log_canvas")
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddBh) {
        var code by remember { mutableStateOf("BH-0${boreholes.size + 1}") }
        var x by remember { mutableStateOf("412650") }
        var y by remember { mutableStateOf("3314250") }
        var z by remember { mutableStateOf("2150") }
        var depth by remember { mutableStateOf("150") }
        var inc by remember { mutableStateOf("80") }
        var az by remember { mutableStateOf("90") }

        AlertDialog(
            onDismissRequest = { showAddBh = false },
            title = { Text("تعریف گمانه جدید") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("شماره/کد گمانه") }, singleLine = true)
                    OutlinedTextField(value = x, onValueChange = { x = it }, label = { Text("مختصات X (Easting)") }, singleLine = true, keyboardOptions = decimalKeyboard)
                    OutlinedTextField(value = y, onValueChange = { y = it }, label = { Text("مختصات Y (Northing)") }, singleLine = true, keyboardOptions = decimalKeyboard)
                    OutlinedTextField(value = z, onValueChange = { z = it }, label = { Text("ارتفاع دهانه Z") }, singleLine = true, keyboardOptions = decimalKeyboard)
                    OutlinedTextField(value = depth, onValueChange = { depth = it }, label = { Text("عمق حفاری (متر)") }, singleLine = true, keyboardOptions = decimalKeyboard)
                    OutlinedTextField(value = inc, onValueChange = { inc = it }, label = { Text("زاویه از افق (درجه)") }, singleLine = true, keyboardOptions = decimalKeyboard)
                    OutlinedTextField(value = az, onValueChange = { az = it }, label = { Text("آزیموت (درجه)") }, singleLine = true, keyboardOptions = decimalKeyboard)
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.saveBorehole(
                        BoreholeData(
                            projectId = projectId,
                            boreholeCode = code,
                            eastingX = x.toCleanDoubleOrNull() ?: 0.0,
                            northingY = y.toCleanDoubleOrNull() ?: 0.0,
                            elevationZ = z.toCleanDoubleOrNull() ?: 0.0,
                            totalDepthM = depth.toCleanFloatOrNull() ?: 100f,
                            inclinationDeg = inc.toCleanFloatOrNull() ?: 90f,
                            azimuthDeg = az.toCleanFloatOrNull() ?: 0f
                        )
                    )
                    showAddBh = false
                }) { Text("ثبت گمانه") }
            },
            dismissButton = { TextButton(onClick = { showAddBh = false }) { Text("لغو") } }
        )
    }

    showAddIntervalFor?.let { bh ->
        val lastTo = bh.intervals.maxOfOrNull { it.toDepthM }
        val nextFrom = if (lastTo == null) 0f else ((lastTo + 0.1f) * 10f).roundToInt() / 10f
        val lastSpan = bh.intervals.lastOrNull()?.let { (it.toDepthM - it.fromDepthM).takeIf { s -> s > 0f } } ?: 10f

        var fromD by remember(bh.id, bh.intervals.size) { mutableStateOf(formatDepth(nextFrom)) }
        var toD by remember(bh.id, bh.intervals.size) { mutableStateOf(formatDepth(nextFrom + lastSpan)) }
        var rock by remember(bh.id) { mutableStateOf("سنگ آهک") }
        var desc by remember(bh.id, bh.intervals.size) { mutableStateOf("") }
        var hatch by remember(bh.id) { mutableStateOf(HatchPattern.BRICK) }
        var colorHex by remember(bh.id) { mutableLongStateOf(0xFF64B5F6L) }
        val lithoPalette = listOf(
            "آهک" to 0xFF64B5F6L,
            "ماسه" to 0xFFFFD54FL,
            "شیل" to 0xFFA1887FL,
            "گرانیت" to 0xFFE57373L,
            "آندزیت" to 0xFF78909CL,
            "دولومیت" to 0xFF4DD0E1L,
            "کانه‌زایی" to 0xFFFFB300L
        )

        fun buildUpdatedBh(): BoreholeData {
            val fromVal = fromD.toCleanFloatOrNull() ?: nextFrom
            val toVal = (toD.toCleanFloatOrNull() ?: (fromVal + 10f)).coerceAtLeast(fromVal)
            val iv = LithologyInterval(
                fromDepthM = fromVal,
                toDepthM = toVal,
                rockName = rock,
                colorHex = colorHex,
                hatchPattern = hatch,
                description = desc
            )
            return bh.copy(intervals = bh.intervals + iv)
        }

        AlertDialog(
            onDismissRequest = { showAddIntervalFor = null },
            title = { Text("ثبت لیتولوژی برای ${bh.boreholeCode}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = fromD,
                        onValueChange = { fromD = it },
                        label = { Text("از عمق (متر)") },
                        singleLine = true,
                        keyboardOptions = decimalKeyboard,
                        modifier = Modifier.fillMaxWidth().testTag("interval_from_input")
                    )
                    OutlinedTextField(
                        value = toD,
                        onValueChange = { toD = it },
                        label = { Text("تا عمق (متر)") },
                        singleLine = true,
                        keyboardOptions = decimalKeyboard,
                        modifier = Modifier.fillMaxWidth().testTag("interval_to_input")
                    )
                    OutlinedTextField(
                        value = rock,
                        onValueChange = { rock = it },
                        label = { Text("نام سنگ") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        lithoPalette.forEach { (presetName, hex) ->
                            FilterChip(
                                selected = colorHex == hex,
                                onClick = {
                                    colorHex = hex
                                    if (rock == "سنگ آهک" || lithoPalette.any { it.first == rock }) {
                                        rock = presetName
                                    }
                                },
                                label = { Text(presetName, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        HatchPattern.entries.forEach { h ->
                            FilterChip(
                                selected = h == hatch,
                                onClick = { hatch = h },
                                label = { Text(h.titleFa, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = desc,
                        onValueChange = { desc = it },
                        label = { Text("توضیحات") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = {
                            val updated = buildUpdatedBh()
                            vm.saveBorehole(updated)
                            showAddIntervalFor = updated
                        },
                        modifier = Modifier.testTag("interval_save_next_button")
                    ) { Text("ثبت و بعدی") }
                    Button(
                        onClick = {
                            vm.saveBorehole(buildUpdatedBh())
                            showAddIntervalFor = null
                        },
                        modifier = Modifier.testTag("interval_save_button")
                    ) { Text("افزودن") }
                }
            },
            dismissButton = { TextButton(onClick = { showAddIntervalFor = null }) { Text("لغو") } }
        )
    }

    showAddSampleFor?.let { bh ->
        val lastTo = bh.samples.maxOfOrNull { it.toDepthM }
        val nextFrom = if (lastTo == null) 0f else ((lastTo + 0.1f) * 10f).roundToInt() / 10f
        val lastSpan = bh.samples.lastOrNull()?.let { (it.toDepthM - it.fromDepthM).takeIf { s -> s > 0f } } ?: 10f
        val lastElem = bh.samples.lastOrNull()?.elementName ?: "Cu (%)"

        var code by remember(bh.id, bh.samples.size) { mutableStateOf("S-${bh.samples.size + 1}") }
        var fromD by remember(bh.id, bh.samples.size) { mutableStateOf(formatDepth(nextFrom)) }
        var toD by remember(bh.id, bh.samples.size) { mutableStateOf(formatDepth(nextFrom + lastSpan)) }
        var elem by remember(bh.id) { mutableStateOf(lastElem) }
        var grade by remember(bh.id, bh.samples.size) { mutableStateOf("1.15") }

        fun buildUpdatedBh(): BoreholeData {
            val fromVal = fromD.toCleanFloatOrNull() ?: nextFrom
            val toVal = (toD.toCleanFloatOrNull() ?: (fromVal + 10f)).coerceAtLeast(fromVal)
            val s = AssaySample(
                sampleCode = code,
                fromDepthM = fromVal,
                toDepthM = toVal,
                elementName = elem,
                gradeValue = grade.toCleanFloatOrNull() ?: 0f
            )
            return bh.copy(samples = bh.samples + s)
        }

        AlertDialog(
            onDismissRequest = { showAddSampleFor = null },
            title = { Text("ثبت نمونه و عیار (${bh.boreholeCode})") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it },
                        label = { Text("کد نمونه") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = fromD,
                        onValueChange = { fromD = it },
                        label = { Text("از عمق (m)") },
                        singleLine = true,
                        keyboardOptions = decimalKeyboard,
                        modifier = Modifier.fillMaxWidth().testTag("sample_from_input")
                    )
                    OutlinedTextField(
                        value = toD,
                        onValueChange = { toD = it },
                        label = { Text("تا عمق (m)") },
                        singleLine = true,
                        keyboardOptions = decimalKeyboard,
                        modifier = Modifier.fillMaxWidth().testTag("sample_to_input")
                    )
                    OutlinedTextField(
                        value = elem,
                        onValueChange = { elem = it },
                        label = { Text("عنصر (مثال Cu %)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = grade,
                        onValueChange = { grade = it },
                        label = { Text("عیار") },
                        singleLine = true,
                        keyboardOptions = decimalKeyboard,
                        modifier = Modifier.fillMaxWidth().testTag("sample_grade_input")
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = {
                            val updated = buildUpdatedBh()
                            vm.saveBorehole(updated)
                            showAddSampleFor = updated
                        },
                        modifier = Modifier.testTag("sample_save_next_button")
                    ) { Text("ثبت و بعدی") }
                    Button(
                        onClick = {
                            vm.saveBorehole(buildUpdatedBh())
                            showAddSampleFor = null
                        },
                        modifier = Modifier.testTag("sample_save_button")
                    ) { Text("ثبت نمونه") }
                }
            },
            dismissButton = { TextButton(onClick = { showAddSampleFor = null }) { Text("لغو") } }
        )
    }
}
