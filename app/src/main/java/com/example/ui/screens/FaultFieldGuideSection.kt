package com.example.ui.screens

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.ai.*
import com.example.domain.calc.GeoCoordinateConverter
import com.example.location.FieldGpsHelper
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FaultCluesSelectorCard(
    clues: FaultFieldClues,
    onCluesChange: (FaultFieldClues) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("fault_clues_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "نشانه‌های ساختاری صحرایی (اختیاری • تقویت دقت OpenCV)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = "حرکت نسبی فرادیواره (Hanging Wall):",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FaultWallMotionClue.entries.forEach { option ->
                    FilterChip(
                        selected = clues.wallMotion == option,
                        onClick = { onCluesChange(clues.copy(wallMotion = option)) },
                        label = { Text(option.titleFa, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("fault_clue_wall_${option.name.lowercase()}")
                    )
                }
            }

            Text(
                text = "زاویه شیب سطح گسل:",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FaultDipClue.entries.forEach { option ->
                    FilterChip(
                        selected = clues.dipAngle == option,
                        onClick = { onCluesChange(clues.copy(dipAngle = option)) },
                        label = { Text(option.titleFa, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("fault_clue_dip_${option.name.lowercase()}")
                    )
                }
            }

            Text(
                text = "شواهد سطح آینه گسل و خردشدگی:",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FaultSurfaceClue.entries.forEach { option ->
                    FilterChip(
                        selected = clues.surfaceFeature == option,
                        onClick = { onCluesChange(clues.copy(surfaceFeature = option)) },
                        label = { Text(option.titleFa, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("fault_clue_surface_${option.name.lowercase()}")
                    )
                }
            }
        }
    }
}

private data class FaultGuideItem(
    val type: FaultClassificationType,
    val title: String,
    val subtitle: String,
    val mechanicsRule: String,
    val fieldCheck: String,
    val dipRange: String
)

private val OFFLINE_FAULT_GUIDES = listOf(
    FaultGuideItem(
        type = FaultClassificationType.NORMAL,
        title = "گسل عادی (Normal Fault)",
        subtitle = "رژیم کششی • طویل‌شدن افقی لایه‌ها",
        mechanicsRule = "فرادیواره (بلوک بالای سطح گسل) به سمت پایین حرکت کرده و لایه‌های جوان‌تر در کنار لایه‌های قدیمی‌تر قرار می‌گیرند.",
        fieldCheck = "لایه‌شاخص را در دو طرف گسل مقایسه کنید و به خمیدگی کششی (Drag Fold) به سمت پایین در فرادیواره توجه کنید.",
        dipRange = "معمولاً ۴۵ تا ۷۵ درجه"
    ),
    FaultGuideItem(
        type = FaultClassificationType.REVERSE,
        title = "گسل معکوس (Reverse Fault)",
        subtitle = "رژیم فشاری • کوتاه‌شدن افقی لایه‌ها",
        mechanicsRule = "فرادیواره به سمت بالا روی کف‌دیواره رانده شده است؛ اغلب سبب تکرار لایه‌های قدیمی‌تر روی لایه‌های جوان‌تر می‌شود.",
        fieldCheck = "سنگ‌های قدیمی‌تر در بلوک بالایی دیده می‌شوند و خش‌لغزهای شیب‌لغز تقریباً عمود بر امتداد روی آینه گسل قرار دارند.",
        dipRange = "معمولاً ۴۵ تا ۷۵ درجه"
    ),
    FaultGuideItem(
        type = FaultClassificationType.THRUST,
        title = "گسل راندگی / تراست (Thrust Fault)",
        subtitle = "رژیم فشاری شدید با سطح کم‌شیب",
        mechanicsRule = "نوعی گسل معکوس با شیب کمتر از ۴۵ درجه که جابه‌جایی‌های افقی بزرگ (گاهی کیلومتری) در کمربندهای چین‌خورده ایجاد می‌کند.",
        fieldCheck = "صفحه گسل کم‌شیب، زون میلونیتی یا برش خردشده در کف صفحه راندگی و چین‌های برگشته در مجاورت آن دیده می‌شود.",
        dipRange = "کمتر از ۴۵ درجه (اغلب ۱۰ تا ۳۵°)"
    ),
    FaultGuideItem(
        type = FaultClassificationType.STRIKE_SLIP,
        title = "گسل امتدادلغز (Strike-Slip Fault)",
        subtitle = "رژیم برشی افقی (راست‌گرد / چپ‌گرد)",
        mechanicsRule = "صفحه گسل تقریباً قائم است و بلوک‌ها به صورت افقی و موازی امتداد گسل کنار هم می‌لغزند.",
        fieldCheck = "خش‌لغزهای افقی روی آینه گسل و جابه‌جایی افقی رگه‌ها، آبراه‌ها یا یال چین‌ها بدون تغییر ارتفاع چشمگیر دیده می‌شود.",
        dipRange = "نزدیک به قائم (۷۵ تا ۹۰ درجه)"
    )
)

@Composable
fun FaultFieldGuideSection() {
    Column(
        modifier = Modifier.fillMaxWidth().testTag("fault_guide_section"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "قانون طلایی تشخیص گسل در صحرا (فرادیواره و کف‌دیواره)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "اگر روی صفحه شیب‌دار گسل بایستید، سنگی که بالای سرتان قرار دارد «فرادیواره» (Hanging Wall) و سنگی که زیر پایتان است «کف‌دیواره» (Footwall) است.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        OFFLINE_FAULT_GUIDES.forEach { item ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("fault_guide_card_${item.type.name.lowercase()}"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(item.type.colorHex)
                            )
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        AssistChip(
                            onClick = {},
                            label = { Text(item.dipRange, style = MaterialTheme.typography.labelSmall) }
                        )
                    }

                    FaultSchematicCanvas(
                        faultType = item.type,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(110.dp)
                    )

                    Text(
                        text = "سازوکار حرکت: ${item.mechanicsRule}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "نکته کلیدی صحرایی: ${item.fieldCheck}",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FaultSchematicCanvas(
    faultType: FaultClassificationType,
    modifier: Modifier = Modifier
) {
    val accent = Color(faultType.colorHex)
    val strataColor = Color(0xFF455A64)
    val markerLayerColor = Color(0xFFFFB300)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)

        when (faultType) {
            FaultClassificationType.NORMAL -> {
                // Fault plane leaning right-down (right block is Hanging Wall -> shifted DOWN)
                val fxTop = w * 0.42f
                val fxBot = w * 0.62f
                // Footwall marker layer (left, higher)
                drawLine(markerLayerColor, Offset(w * 0.08f, h * 0.36f), Offset(w * 0.48f, h * 0.36f), strokeWidth = 10f)
                drawLine(strataColor, Offset(w * 0.08f, h * 0.56f), Offset(w * 0.53f, h * 0.56f), strokeWidth = 5f)
                // Hanging wall marker layer (right, lower)
                drawLine(markerLayerColor, Offset(w * 0.56f, h * 0.66f), Offset(w * 0.92f, h * 0.66f), strokeWidth = 10f)
                drawLine(strataColor, Offset(w * 0.60f, h * 0.84f), Offset(w * 0.92f, h * 0.84f), strokeWidth = 5f)
                // Fault plane
                drawLine(accent, Offset(fxTop, h * 0.08f), Offset(fxBot, h * 0.94f), strokeWidth = 5f)
                // Down arrow on right (hanging wall)
                drawLine(accent, Offset(w * 0.72f, h * 0.22f), Offset(w * 0.77f, h * 0.46f), strokeWidth = 4f)
                drawArrowHead(Offset(w * 0.77f, h * 0.46f), Offset(w * 0.72f, h * 0.22f), accent)
            }
            FaultClassificationType.REVERSE -> {
                // Fault plane leaning right-down (right block is Hanging Wall -> pushed UP)
                val fxTop = w * 0.42f
                val fxBot = w * 0.62f
                // Footwall marker (left, lower)
                drawLine(markerLayerColor, Offset(w * 0.08f, h * 0.68f), Offset(w * 0.56f, h * 0.68f), strokeWidth = 10f)
                // Hanging wall marker (right, pushed up)
                drawLine(markerLayerColor, Offset(w * 0.48f, h * 0.34f), Offset(w * 0.92f, h * 0.34f), strokeWidth = 10f)
                drawLine(strataColor, Offset(w * 0.53f, h * 0.54f), Offset(w * 0.92f, h * 0.54f), strokeWidth = 5f)
                // Fault plane
                drawLine(accent, Offset(fxTop, h * 0.08f), Offset(fxBot, h * 0.94f), strokeWidth = 5f)
                // Up arrow on hanging wall
                drawLine(accent, Offset(w * 0.78f, h * 0.74f), Offset(w * 0.70f, h * 0.48f), strokeWidth = 4f)
                drawArrowHead(Offset(w * 0.70f, h * 0.48f), Offset(w * 0.78f, h * 0.74f), accent)
            }
            FaultClassificationType.THRUST -> {
                // Low-angle thrust (< 35 deg)
                val pStart = Offset(w * 0.16f, h * 0.76f)
                val pEnd = Offset(w * 0.86f, h * 0.24f)
                drawLine(markerLayerColor, Offset(w * 0.08f, h * 0.82f), Offset(w * 0.42f, h * 0.82f), strokeWidth = 9f)
                drawLine(markerLayerColor, Offset(w * 0.52f, h * 0.34f), Offset(w * 0.92f, h * 0.34f), strokeWidth = 9f)
                drawLine(accent, pStart, pEnd, strokeWidth = 5f)
                drawLine(accent, Offset(w * 0.58f, h * 0.24f), Offset(w * 0.36f, h * 0.40f), strokeWidth = 4f)
                drawArrowHead(Offset(w * 0.36f, h * 0.40f), Offset(w * 0.58f, h * 0.24f), accent)
            }
            FaultClassificationType.STRIKE_SLIP, FaultClassificationType.FRACTURE_ZONE -> {
                // Plan view: near-vertical fault line with opposite horizontal slip arrows
                drawLine(markerLayerColor, Offset(w * 0.10f, h * 0.38f), Offset(w * 0.49f, h * 0.38f), strokeWidth = 9f)
                drawLine(markerLayerColor, Offset(w * 0.51f, h * 0.66f), Offset(w * 0.90f, h * 0.66f), strokeWidth = 9f)
                drawLine(accent, Offset(w * 0.50f, h * 0.08f), Offset(w * 0.50f, h * 0.92f), strokeWidth = 5f, pathEffect = dash)
                // Left block moving up-page, right block down-page
                drawLine(accent, Offset(w * 0.34f, h * 0.78f), Offset(w * 0.34f, h * 0.48f), strokeWidth = 4f)
                drawArrowHead(Offset(w * 0.34f, h * 0.48f), Offset(w * 0.34f, h * 0.78f), accent)
                drawLine(accent, Offset(w * 0.66f, h * 0.24f), Offset(w * 0.66f, h * 0.54f), strokeWidth = 4f)
                drawArrowHead(Offset(w * 0.66f, h * 0.54f), Offset(w * 0.66f, h * 0.24f), accent)
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawArrowHead(
    tip: Offset,
    tail: Offset,
    color: Color
) {
    val angle = kotlin.math.atan2((tip.y - tail.y).toDouble(), (tip.x - tail.x).toDouble())
    val len = 14f
    val spread = Math.toRadians(28.0)
    val p1 = Offset(
        tip.x - (len * kotlin.math.cos(angle - spread)).toFloat(),
        tip.y - (len * kotlin.math.sin(angle - spread)).toFloat()
    )
    val p2 = Offset(
        tip.x - (len * kotlin.math.cos(angle + spread)).toFloat(),
        tip.y - (len * kotlin.math.sin(angle + spread)).toFloat()
    )
    val path = Path().apply {
        moveTo(tip.x, tip.y)
        lineTo(p1.x, p1.y)
        lineTo(p2.x, p2.y)
        close()
    }
    drawPath(path, color = color, style = Stroke(width = 3f))
}

@Composable
fun SaveFaultToMapDialog(
    result: FaultAnalysisResult,
    capturedImageUri: Uri?,
    initialUserNotes: String,
    onDismiss: () -> Unit,
    onSave: (
        pointName: String,
        lat: Double,
        lon: Double,
        altitudeM: Double?,
        notes: String,
        attachPhoto: Boolean,
        openMapAfterSave: Boolean
    ) -> Unit
) {
    val context = LocalContext.current

    var pointName by remember(result) {
        mutableStateOf("${result.faultNameFa} (شیب ${result.measuredDipDeg.toInt()}°)")
    }
    var latText by remember { mutableStateOf("") }
    var lonText by remember { mutableStateOf("") }
    var altText by remember { mutableStateOf("") }
    var extraNotes by remember(initialUserNotes) { mutableStateOf(initialUserNotes) }
    var attachPhoto by remember(capturedImageUri) { mutableStateOf(capturedImageUri != null) }
    var gpsLoading by remember { mutableStateOf(false) }
    var gpsStatus by remember { mutableStateOf<String?>(null) }

    fun fetchGps() {
        gpsLoading = true
        gpsStatus = null
        FieldGpsHelper.fetchCurrentGpsFix(context) { fix, err ->
            if (fix != null) {
                if (!fix.isCached) gpsLoading = false
                latText = String.format(Locale.US, "%.6f", fix.lat)
                lonText = String.format(Locale.US, "%.6f", fix.lon)
                fix.altitudeM?.let { altText = String.format(Locale.US, "%.1f", it) }
                gpsStatus = fix.formatStatusSummaryFa()
            } else {
                gpsLoading = false
                if (!err.isNullOrBlank()) gpsStatus = err
            }
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            fetchGps()
        } else {
            gpsStatus = "دسترسی GPS داده نشد؛ می‌توانید مختصات را دستی وارد کنید."
        }
    }

    LaunchedEffect(Unit) {
        if (FieldGpsHelper.hasLocationPermission(context)) {
            fetchGps()
        }
    }

    val parsedLat = latText.trim().replace(',', '.').toDoubleOrNull()
    val parsedLon = lonText.trim().replace(',', '.').toDoubleOrNull()
    val parsedAlt = altText.trim().replace(',', '.').toDoubleOrNull()
    val coordsValid = parsedLat != null && parsedLon != null &&
        parsedLat in -90.0..90.0 && parsedLon in -180.0..180.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ثبت موقعیت گسل روی نقشه") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = pointName,
                    onValueChange = { pointName = it },
                    label = { Text("عنوان گسل روی نقشه") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("fault_map_name_input")
                )

                FilledTonalButton(
                    onClick = {
                        if (FieldGpsHelper.hasLocationPermission(context)) {
                            fetchGps()
                        } else {
                            permLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    },
                    enabled = !gpsLoading,
                    modifier = Modifier.fillMaxWidth().testTag("fault_map_fetch_gps_button")
                ) {
                    if (gpsLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(if (gpsLoading) "در حال دریافت GPS..." else "دریافت مختصات GPS فعلی")
                }

                gpsStatus?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (coordsValid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Medium
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = latText,
                        onValueChange = { latText = it },
                        label = { Text("عرض جغرافیایی (Lat)") },
                        placeholder = { Text("30.123456") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f).testTag("fault_map_lat_input")
                    )
                    OutlinedTextField(
                        value = lonText,
                        onValueChange = { lonText = it },
                        label = { Text("طول جغرافیایی (Lon)") },
                        placeholder = { Text("55.987654") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f).testTag("fault_map_lon_input")
                    )
                }

                if (coordsValid) {
                    Text(
                        text = GeoCoordinateConverter.latLonToUtm(parsedLat!!, parsedLon!!).formatCompact(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }

                OutlinedTextField(
                    value = altText,
                    onValueChange = { altText = it },
                    label = { Text("ارتفاع از سطح دریا (متر - اختیاری)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = extraNotes,
                    onValueChange = { extraNotes = it },
                    label = { Text("یادداشت ساختاری گسل") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                if (capturedImageUri != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = attachPhoto,
                            onCheckedChange = { attachPhoto = it }
                        )
                        Text(
                            "پیوست کردن عکس رخنمون گسل به نقطه نقشه",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    onClick = {
                        if (coordsValid) {
                            onSave(pointName, parsedLat!!, parsedLon!!, parsedAlt, extraNotes, attachPhoto, false)
                        }
                    },
                    enabled = coordsValid,
                    modifier = Modifier.testTag("fault_map_save_only_button")
                ) {
                    Text("ثبت")
                }
                Button(
                    onClick = {
                        if (coordsValid) {
                            onSave(pointName, parsedLat!!, parsedLon!!, parsedAlt, extraNotes, attachPhoto, true)
                        }
                    },
                    enabled = coordsValid,
                    modifier = Modifier.testTag("fault_map_save_and_open_button")
                ) {
                    Text("ثبت و نمایش نقشه")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("انصراف") }
        }
    )
}
