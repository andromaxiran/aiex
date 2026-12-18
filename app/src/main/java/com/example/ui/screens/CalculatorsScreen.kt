package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.calc.GeoCalculator

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalculatorsScreen(onBack: () -> Unit) {
    var appLen by remember { mutableStateOf("40") }
    var layerDip by remember { mutableStateOf("30") }
    var layerDipDir by remember { mutableStateOf("90") }
    var holeInc by remember { mutableStateOf("60") }
    var holeAz by remember { mutableStateOf("270") }

    var trueDip by remember { mutableStateOf("45") }
    var strikeAz by remember { mutableStateOf("30") }
    var sectionAz by remember { mutableStateOf("90") }

    var x1 by remember { mutableStateOf("412500") }; var y1 by remember { mutableStateOf("3314000") }; var z1 by remember { mutableStateOf("2100") }
    var x2 by remember { mutableStateOf("412750") }; var y2 by remember { mutableStateOf("3314180") }; var z2 by remember { mutableStateOf("2240") }

    var area1 by remember { mutableStateOf("1200") }; var area2 by remember { mutableStateOf("1450") }; var distSec by remember { mutableStateOf("50") }
    var mapCm by remember { mutableStateOf("4.5") }; var scaleDen by remember { mutableStateOf("5000") }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                    }
                },
                title = { Text("ابزارهای محاسباتی زمین‌شناسی") }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            val decimalKeyboard = remember { KeyboardOptions(keyboardType = KeyboardType.Decimal) }
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("۱. محاسبه ضخامت واقعی لایه (فرمول دقیق سه‌بعدی)", fontWeight = FontWeight.Bold)
                        Text(
                            "قرارداد زاویه‌ها: شیب لایه و گمانه از افق (۰ تا ۹۰°، گمانه قائم=۹۰°)؛ آزیموت‌ها ساعتگرد از شمال (۰ تا ۳۶۰°).",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            appLen,
                            { appLen = it },
                            label = { Text("طول تقاطعی در گمانه (متر)") },
                            singleLine = true,
                            keyboardOptions = decimalKeyboard,
                            modifier = Modifier.fillMaxWidth().testTag("calc_apparent_len_input")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                layerDip,
                                { layerDip = it },
                                label = { Text("شیب لایه (۰..۹۰°)") },
                                singleLine = true,
                                keyboardOptions = decimalKeyboard,
                                modifier = Modifier.weight(1f).testTag("calc_layer_dip_input")
                            )
                            OutlinedTextField(
                                layerDipDir,
                                { layerDipDir = it },
                                label = { Text("جهت شیب لایه (°)") },
                                singleLine = true,
                                keyboardOptions = decimalKeyboard,
                                modifier = Modifier.weight(1f).testTag("calc_layer_dip_dir_input")
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                holeInc,
                                { holeInc = it },
                                label = { Text("شیب گمانه از افق (°)") },
                                singleLine = true,
                                keyboardOptions = decimalKeyboard,
                                modifier = Modifier.weight(1f).testTag("calc_hole_plunge_input")
                            )
                            OutlinedTextField(
                                holeAz,
                                { holeAz = it },
                                label = { Text("آزیموت گمانه (°)") },
                                singleLine = true,
                                keyboardOptions = decimalKeyboard,
                                modifier = Modifier.weight(1f).testTag("calc_hole_az_input")
                            )
                        }
                        val lenVal = appLen.replace(',', '.').toDoubleOrNull()
                        val dipVal = layerDip.replace(',', '.').toDoubleOrNull()
                        val dipDirVal = layerDipDir.replace(',', '.').toDoubleOrNull() ?: 90.0
                        val plungeVal = holeInc.replace(',', '.').toDoubleOrNull()
                        val azVal = holeAz.replace(',', '.').toDoubleOrNull() ?: 270.0
                        val invalidRange = lenVal == null || lenVal < 0.0 ||
                            dipVal == null || dipVal !in 0.0..90.0 ||
                            plungeVal == null || plungeVal !in 0.0..90.0
                        if (invalidRange) {
                            Text(
                                "هشدار: طول باید ≥ ۰ و شیب لایه/گمانه بین ۰ تا ۹۰ درجه باشد.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        } else {
                            val t = GeoCalculator.trueThickness3D(
                                apparentLength = lenVal!!,
                                layerDipDeg = dipVal!!,
                                layerDipDirectionDeg = dipDirVal,
                                holePlungeDeg = plungeVal!!,
                                holeAzimuthDeg = azVal
                            )
                            Text(
                                "ضخامت واقعی (True Thickness): ${"%.2f".format(t)} متر",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("calc_true_thickness_output")
                            )
                        }
                    }
                }

                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("۲. محاسبه شیب ظاهری و جهت شیب (Right-Hand Rule)", fontWeight = FontWeight.Bold)
                        OutlinedTextField(trueDip, { trueDip = it }, label = { Text("شیب واقعی (۰..۹۰ درجه)") }, singleLine = true, keyboardOptions = decimalKeyboard, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(strikeAz, { strikeAz = it }, label = { Text("امتداد لایه Strike (۰..۳۶۰ درجه)") }, singleLine = true, keyboardOptions = decimalKeyboard, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(sectionAz, { sectionAz = it }, label = { Text("آزیموت مقطع (۰..۳۶۰ درجه)") }, singleLine = true, keyboardOptions = decimalKeyboard, modifier = Modifier.fillMaxWidth())
                        val appD = GeoCalculator.apparentDipDegrees(
                            (trueDip.replace(',', '.').toDoubleOrNull() ?: 0.0).coerceIn(0.0, 90.0),
                            strikeAz.replace(',', '.').toDoubleOrNull() ?: 0.0,
                            sectionAz.replace(',', '.').toDoubleOrNull() ?: 0.0
                        )
                        val dipDir = GeoCalculator.dipDirectionFromStrike(strikeAz.replace(',', '.').toDoubleOrNull() ?: 0.0)
                        Text("شیب ظاهری در مقطع: ${"%.2f".format(appD)}° | جهت شیب (Dip Dir): ${"%.1f".format(dipDir)}°", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                }

                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("۳. فاصله، عمق و اختلاف ارتفاع دو نقطه", fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(x1, { x1 = it }, label = { Text("X1") }, singleLine = true, keyboardOptions = decimalKeyboard, modifier = Modifier.weight(1f))
                            OutlinedTextField(y1, { y1 = it }, label = { Text("Y1") }, singleLine = true, keyboardOptions = decimalKeyboard, modifier = Modifier.weight(1f))
                            OutlinedTextField(z1, { z1 = it }, label = { Text("Z1") }, singleLine = true, keyboardOptions = decimalKeyboard, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(x2, { x2 = it }, label = { Text("X2") }, singleLine = true, keyboardOptions = decimalKeyboard, modifier = Modifier.weight(1f))
                            OutlinedTextField(y2, { y2 = it }, label = { Text("Y2") }, singleLine = true, keyboardOptions = decimalKeyboard, modifier = Modifier.weight(1f))
                            OutlinedTextField(z2, { z2 = it }, label = { Text("Z2") }, singleLine = true, keyboardOptions = decimalKeyboard, modifier = Modifier.weight(1f))
                        }
                        val res = GeoCalculator.distanceBetweenPoints(
                            x1.toDoubleOrNull() ?: 0.0, y1.toDoubleOrNull() ?: 0.0, z1.toDoubleOrNull() ?: 0.0,
                            x2.toDoubleOrNull() ?: 0.0, y2.toDoubleOrNull() ?: 0.0, z2.toDoubleOrNull() ?: 0.0
                        )
                        Text(
                            "فاصله افقی: ${"%.2f".format(res.horizontalDistM)}m | سه‌بعدی: ${"%.2f".format(res.slopeDist3DM)}m | اختلاف ارتفاع: ${"%.2f".format(res.deltaElevationM)}m | آزیموت: ${"%.1f".format(res.azimuthDeg)}°",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("۴. محاسبه حجم تقریبی و مقیاس ترسیم", fontWeight = FontWeight.Bold)
                        OutlinedTextField(area1, { area1 = it }, label = { Text("مساحت مقطع اول (متر مربع)") }, singleLine = true, keyboardOptions = decimalKeyboard, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(area2, { area2 = it }, label = { Text("مساحت مقطع دوم (متر مربع)") }, singleLine = true, keyboardOptions = decimalKeyboard, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(distSec, { distSec = it }, label = { Text("فاصله دو مقطع (متر)") }, singleLine = true, keyboardOptions = decimalKeyboard, modifier = Modifier.fillMaxWidth())
                        val vol = GeoCalculator.approximateVolumeEndArea(
                            area1.toDoubleOrNull() ?: 0.0,
                            area2.toDoubleOrNull() ?: 0.0,
                            distSec.toDoubleOrNull() ?: 0.0
                        )
                        Text("حجم تقریبی (End-Area): ${"%.1f".format(vol)} متر مکعب", fontWeight = FontWeight.Bold)

                        HorizontalDivider(Modifier.padding(vertical = 6.dp))
                        OutlinedTextField(mapCm, { mapCm = it }, label = { Text("طول روی نقشه/مقطع (سانتی‌متر)") }, singleLine = true, keyboardOptions = decimalKeyboard, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(scaleDen, { scaleDen = it }, label = { Text("مخرج مقیاس (مثال 5000)") }, singleLine = true, keyboardOptions = decimalKeyboard, modifier = Modifier.fillMaxWidth())
                        val gm = GeoCalculator.mapCmToGroundMeters(mapCm.toDoubleOrNull() ?: 0.0, scaleDen.toDoubleOrNull() ?: 1000.0)
                        Text("فاصله واقعی روی زمین: ${"%.2f".format(gm)} متر", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
