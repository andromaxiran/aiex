package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.*
import com.example.ui.components.BoreholeLogCanvas
import com.example.ui.components.MultiBoreholeSectionCanvas
import com.example.viewmodel.GeoViewModel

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
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { showAddIntervalFor = bh }) { Text("+ بازه لیتولوژی") }
                                OutlinedButton(onClick = { showAddSampleFor = bh }) { Text("+ نمونه و عیار") }
                            }
                        }
                    }
                }

                activeBh?.let { bh ->
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text("نمایش گرافیکی لاگ حفاری (${bh.boreholeCode})", fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(6.dp))
                                BoreholeLogCanvas(borehole = bh)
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
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("شماره/کد گمانه") })
                    OutlinedTextField(value = x, onValueChange = { x = it }, label = { Text("مختصات X (Easting)") })
                    OutlinedTextField(value = y, onValueChange = { y = it }, label = { Text("مختصات Y (Northing)") })
                    OutlinedTextField(value = z, onValueChange = { z = it }, label = { Text("ارتفاع دهانه Z") })
                    OutlinedTextField(value = depth, onValueChange = { depth = it }, label = { Text("عمق حفاری (متر)") })
                    OutlinedTextField(value = inc, onValueChange = { inc = it }, label = { Text("زاویه از افق (درجه)") })
                    OutlinedTextField(value = az, onValueChange = { az = it }, label = { Text("آزیموت (درجه)") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.saveBorehole(
                        BoreholeData(
                            projectId = projectId,
                            boreholeCode = code,
                            eastingX = x.toDoubleOrNull() ?: 0.0,
                            northingY = y.toDoubleOrNull() ?: 0.0,
                            elevationZ = z.toDoubleOrNull() ?: 0.0,
                            totalDepthM = depth.toFloatOrNull() ?: 100f,
                            inclinationDeg = inc.toFloatOrNull() ?: 90f,
                            azimuthDeg = az.toFloatOrNull() ?: 0f
                        )
                    )
                    showAddBh = false
                }) { Text("ثبت گمانه") }
            },
            dismissButton = { TextButton(onClick = { showAddBh = false }) { Text("لغو") } }
        )
    }

    showAddIntervalFor?.let { bh ->
        var fromD by remember { mutableStateOf("0") }
        var toD by remember { mutableStateOf("30") }
        var rock by remember { mutableStateOf("سنگ آهک") }
        var desc by remember { mutableStateOf("") }
        var hatch by remember { mutableStateOf(HatchPattern.BRICK) }
        var colorHex by remember { mutableLongStateOf(0xFF64B5F6L) }
        val lithoPalette = listOf(
            "آهک" to 0xFF64B5F6L,
            "ماسه" to 0xFFFFD54FL,
            "شیل" to 0xFFA1887FL,
            "گرانیت" to 0xFFE57373L,
            "آندزیت" to 0xFF78909CL,
            "دولومیت" to 0xFF4DD0E1L,
            "کانه‌زایی" to 0xFFFFB300L
        )

        AlertDialog(
            onDismissRequest = { showAddIntervalFor = null },
            title = { Text("ثبت لیتولوژی برای ${bh.boreholeCode}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = fromD, onValueChange = { fromD = it }, label = { Text("از عمق (متر)") })
                    OutlinedTextField(value = toD, onValueChange = { toD = it }, label = { Text("تا عمق (متر)") })
                    OutlinedTextField(value = rock, onValueChange = { rock = it }, label = { Text("نام سنگ") })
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
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("توضیحات") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    val iv = LithologyInterval(
                        fromDepthM = fromD.toFloatOrNull() ?: 0f,
                        toDepthM = toD.toFloatOrNull() ?: 10f,
                        rockName = rock,
                        colorHex = colorHex,
                        hatchPattern = hatch,
                        description = desc
                    )
                    vm.saveBorehole(bh.copy(intervals = bh.intervals + iv))
                    showAddIntervalFor = null
                }) { Text("افزودن") }
            },
            dismissButton = { TextButton(onClick = { showAddIntervalFor = null }) { Text("لغو") } }
        )
    }

    showAddSampleFor?.let { bh ->
        var code by remember { mutableStateOf("S-${bh.samples.size + 1}") }
        var fromD by remember { mutableStateOf("0") }
        var toD by remember { mutableStateOf("20") }
        var elem by remember { mutableStateOf("Cu (%)") }
        var grade by remember { mutableStateOf("1.15") }

        AlertDialog(
            onDismissRequest = { showAddSampleFor = null },
            title = { Text("ثبت نمونه و عیار (${bh.boreholeCode})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("کد نمونه") })
                    OutlinedTextField(value = fromD, onValueChange = { fromD = it }, label = { Text("از عمق (m)") })
                    OutlinedTextField(value = toD, onValueChange = { toD = it }, label = { Text("تا عمق (m)") })
                    OutlinedTextField(value = elem, onValueChange = { elem = it }, label = { Text("عنصر (مثال Cu %)") })
                    OutlinedTextField(value = grade, onValueChange = { grade = it }, label = { Text("عیار") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    val s = AssaySample(
                        sampleCode = code,
                        fromDepthM = fromD.toFloatOrNull() ?: 0f,
                        toDepthM = toD.toFloatOrNull() ?: 10f,
                        elementName = elem,
                        gradeValue = grade.toFloatOrNull() ?: 0f
                    )
                    vm.saveBorehole(bh.copy(samples = bh.samples + s))
                    showAddSampleFor = null
                }) { Text("ثبت نمونه") }
            },
            dismissButton = { TextButton(onClick = { showAddSampleFor = null }) { Text("لغو") } }
        )
    }
}
