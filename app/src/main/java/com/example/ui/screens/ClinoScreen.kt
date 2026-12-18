package com.example.ui.screens

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.calc.GeoCalculator
import com.example.viewmodel.GeoViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.*

private data class ClinoLiveReading(
    val dipDeg: Float = 0f,
    val dipDirectionDeg: Float = 0f,
    val strikeDeg: Float = 270f,
    val compassHeadingDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val pitchDeg: Float = 0f,
    val sensorAvailable: Boolean = true,
    val sensorSource: String = ""
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClinoScreen(
    vm: GeoViewModel,
    onBack: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenMap: () -> Unit = {}
) {
    val context = LocalContext.current
    val measurements by vm.clinoMeasurements.collectAsStateWithLifecycle()
    val activeRock by vm.activeRockName.collectAsStateWithLifecycle()

    var liveReading by remember { mutableStateOf(ClinoLiveReading()) }
    var isFrozen by remember { mutableStateOf(false) }
    var frozenReading by remember { mutableStateOf<ClinoLiveReading?>(null) }
    var labelInput by remember { mutableStateOf(activeRock) }
    var feedbackMsg by remember { mutableStateOf("") }
    var latText by remember { mutableStateOf("") }
    var lonText by remember { mutableStateOf("") }
    var altText by remember { mutableStateOf("") }
    var gpsAccuracyM by remember { mutableStateOf<Float?>(null) }
    var alsoSaveOnMap by remember { mutableStateOf(true) }

    DisposableEffect(context) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val rotSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val magSensor = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

        if (rotSensor == null && (accelSensor == null || magSensor == null)) {
            liveReading = ClinoLiveReading(sensorAvailable = false, sensorSource = "سنسور یافت نشد")
            onDispose { }
        } else {
            val rotMatrix = FloatArray(9)
            val accelVals = FloatArray(3)
            val magVals = FloatArray(3)
            var hasAccel = false
            var hasMag = false

            var smoothNx = 0f
            var smoothNy = 0f
            var smoothNz = 1f
            var smoothHx = 0f
            var smoothHy = 1f
            var initialized = false

            fun publishFromMatrix(R: FloatArray, sourceName: String) {
                // ستون سوم ماتریس R بردار نرمال عمود بر صفحه گوشی در مختصات (East, North, Up) است
                var nx = R[2]
                var ny = R[5]
                var nz = R[8]
                if (nz < 0f) {
                    nx = -nx; ny = -ny; nz = -nz
                }
                // محور Y گوشی (لبه بالا) در مختصات افقی (East, North)
                val hx = R[1]
                val hy = R[4]

                val alpha = 0.2f
                if (!initialized) {
                    smoothNx = nx; smoothNy = ny; smoothNz = nz
                    smoothHx = hx; smoothHy = hy
                    initialized = true
                } else {
                    smoothNx += alpha * (nx - smoothNx)
                    smoothNy += alpha * (ny - smoothNy)
                    smoothNz += alpha * (nz - smoothNz)
                    smoothHx += alpha * (hx - smoothHx)
                    smoothHy += alpha * (hy - smoothHy)
                }

                val nNorm = sqrt(smoothNx * smoothNx + smoothNy * smoothNy + smoothNz * smoothNz).coerceAtLeast(1e-5f)
                val unx = smoothNx / nNorm
                val uny = smoothNy / nNorm
                val unz = (smoothNz / nNorm).coerceIn(0f, 1f)

                val dipDeg = Math.toDegrees(acos(unz.toDouble())).toFloat().coerceIn(0f, 90f)
                val headingDeg = ((Math.toDegrees(atan2(smoothHx.toDouble(), smoothHy.toDouble())) + 360.0) % 360.0).toFloat()

                // وقتی شیب لایه >= 2 درجه است جهت شیب از تصویر افقی بردار نرمال محاسبه می‌شود
                val dipDirDeg = if (dipDeg >= 2f) {
                    ((Math.toDegrees(atan2(unx.toDouble(), uny.toDouble())) + 360.0) % 360.0).toFloat()
                } else {
                    headingDeg
                }
                val strikeDeg = GeoCalculator.strikeFromDipDirection(dipDirDeg.toDouble()).toFloat()

                val rollDeg = Math.toDegrees(asin((-R[6]).coerceIn(-1f, 1f).toDouble())).toFloat()
                val pitchDeg = Math.toDegrees(asin((-R[7]).coerceIn(-1f, 1f).toDouble())).toFloat()

                liveReading = ClinoLiveReading(
                    dipDeg = dipDeg,
                    dipDirectionDeg = dipDirDeg,
                    strikeDeg = strikeDeg,
                    compassHeadingDeg = headingDeg,
                    rollDeg = rollDeg,
                    pitchDeg = pitchDeg,
                    sensorAvailable = true,
                    sensorSource = sourceName
                )
            }

            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    when (event.sensor.type) {
                        Sensor.TYPE_ROTATION_VECTOR -> {
                            SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                            publishFromMatrix(rotMatrix, "Rotation Vector (قطب‌نما + ژیروسکوپ)")
                        }
                        Sensor.TYPE_ACCELEROMETER -> {
                            System.arraycopy(event.values, 0, accelVals, 0, 3)
                            hasAccel = true
                            if (hasMag && SensorManager.getRotationMatrix(rotMatrix, null, accelVals, magVals)) {
                                publishFromMatrix(rotMatrix, "شتاب‌سنج + مغناطیس‌سنج")
                            }
                        }
                        Sensor.TYPE_MAGNETIC_FIELD -> {
                            System.arraycopy(event.values, 0, magVals, 0, 3)
                            hasMag = true
                            if (hasAccel && SensorManager.getRotationMatrix(rotMatrix, null, accelVals, magVals)) {
                                publishFromMatrix(rotMatrix, "شتاب‌سنج + مغناطیس‌سنج")
                            }
                        }
                    }
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }

            if (rotSensor != null) {
                sensorManager.registerListener(listener, rotSensor, SensorManager.SENSOR_DELAY_UI)
            } else {
                sensorManager.registerListener(listener, accelSensor, SensorManager.SENSOR_DELAY_UI)
                sensorManager.registerListener(listener, magSensor, SensorManager.SENSOR_DELAY_UI)
            }

            onDispose {
                sensorManager.unregisterListener(listener)
            }
        }
    }

    val shown = if (isFrozen && frozenReading != null) frozenReading!! else liveReading
    val isLevel = shown.dipDeg < 2.0f

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                    }
                },
                title = { Text("Clino - شیب‌سنج و قطب‌نمای زمین‌شناسی") },
                actions = {
                    IconButton(onClick = onOpenEditor, modifier = Modifier.testTag("clino_to_editor_button")) {
                        Icon(Icons.Default.Draw, contentDescription = "رفتن به ترسیم مقطع")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(14.dp)
                .testTag("clino_lazy_list"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (shown.sensorAvailable) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!shown.sensorAvailable) {
                            Text(
                                "سنسور قطب‌نما یا شتاب‌سنج در این دستگاه/شبیه‌ساز در دسترس نیست.",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        } else {
                            Text(
                                "گوشی را صاف روی سطح لایه سنگی قرار دهید تا شیب (Dip)، جهت شیب و امتداد (Strike) با سنسورها خوانده شود.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "منبع سنسور: ${shown.sensorSource}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // صفحه قطب‌نما و نماد امتداد/شیب
                            CompassClinoDial(
                                compassHeadingDeg = shown.compassHeadingDeg,
                                strikeDeg = shown.strikeDeg,
                                dipDirDeg = shown.dipDirectionDeg,
                                dipDeg = shown.dipDeg,
                                modifier = Modifier.size(168.dp)
                            )

                            // تراز حبابی دیجیتال گوشی
                            BubbleLevelGauge(
                                rollDeg = shown.rollDeg,
                                pitchDeg = shown.pitchDeg,
                                isLevel = isLevel,
                                modifier = Modifier.size(144.dp)
                            )
                        }

                        // نمایش عددی شیب، جهت شیب و امتداد
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricBox(
                                title = "شیب (Dip)",
                                value = "${"%.1f".format(shown.dipDeg)}°",
                                accent = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            MetricBox(
                                title = "امتداد (Strike)",
                                value = "${"%.0f".format(shown.strikeDeg)}°",
                                accent = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.weight(1f)
                            )
                            MetricBox(
                                title = "جهت شیب",
                                value = "${"%.0f".format(shown.dipDirectionDeg)}°",
                                accent = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Text(
                            text = if (isLevel) "وضعیت تراز: کاملاً افقی (تراز است)" else "وضعیت تراز: شیب‌دار | آزیموت لبه گوشی: ${"%.0f".format(shown.compassHeadingDeg)}°",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isLevel) Color(0xFF2E7D32) else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = labelInput,
                            onValueChange = { labelInput = it },
                            label = { Text("نام واحد سنگی / یادداشت صحرایی") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("clino_label_input")
                        )

                        ClinoGpsLocationPanel(
                            latText = latText,
                            onLatChange = { latText = it },
                            lonText = lonText,
                            onLonChange = { lonText = it },
                            altText = altText,
                            onAltChange = { altText = it },
                            gpsAccuracyM = gpsAccuracyM,
                            onAccuracyChange = { gpsAccuracyM = it },
                            alsoSaveOnMap = alsoSaveOnMap,
                            onAlsoSaveOnMapChange = { alsoSaveOnMap = it }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                modifier = Modifier.weight(1f).testTag("clino_freeze_button"),
                                onClick = {
                                    if (!isFrozen) {
                                        frozenReading = liveReading
                                        isFrozen = true
                                    } else {
                                        isFrozen = false
                                    }
                                }
                            ) {
                                Icon(
                                    if (isFrozen) Icons.Default.PlayArrow else Icons.Default.Pause,
                                    contentDescription = null
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (isFrozen) "ادامه قرائت زنده" else "قفل موقت عدد")
                            }

                            Button(
                                modifier = Modifier.weight(1f).testTag("clino_record_button"),
                                onClick = {
                                    val lat = latText.trim().replace(',', '.').toDoubleOrNull()
                                    val lon = lonText.trim().replace(',', '.').toDoubleOrNull()
                                    val alt = altText.trim().replace(',', '.').toDoubleOrNull()
                                    val coordsValid = lat != null && lon != null &&
                                        lat in -90.0..90.0 && lon in -180.0..180.0
                                    vm.recordClinoMeasurement(
                                        label = labelInput,
                                        dipDeg = shown.dipDeg,
                                        dipDirectionDeg = shown.dipDirectionDeg,
                                        strikeDeg = shown.strikeDeg,
                                        applyToEditor = true,
                                        latitude = if (coordsValid) lat else null,
                                        longitude = if (coordsValid) lon else null,
                                        altitudeM = alt,
                                        gpsAccuracyM = if (coordsValid) gpsAccuracyM else null,
                                        alsoSaveOnMap = coordsValid && alsoSaveOnMap
                                    )
                                    feedbackMsg = buildString {
                                        append("ثبت شد: شیب ${"%.1f".format(shown.dipDeg)}° | امتداد ${"%.0f".format(shown.strikeDeg)}°")
                                        if (coordsValid) {
                                            append(" | GPS: ${"%.5f".format(lat)}, ${"%.5f".format(lon)}")
                                            if (alsoSaveOnMap) append(" (روی نقشه نیز ثبت شد)")
                                        }
                                    }
                                }
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("ثبت شیب و امتداد")
                            }
                        }

                        if (feedbackMsg.isNotBlank()) {
                            Text(
                                feedbackMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    "برداشت‌های ثبت‌شده صحرایی (${measurements.size})",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall
                )
            }

            if (measurements.isEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "هنوز اندازه‌گیری صحرایی ثبت نشده است.",
                            modifier = Modifier.padding(14.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Gray
                        )
                    }
                }
            } else {
                val fmt = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US)
                items(measurements, key = { it.id }) { m ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(m.label, fontWeight = FontWeight.Bold)
                                Text(
                                    "شیب: ${"%.1f".format(m.dipDeg)}°  |  امتداد: ${"%.0f".format(m.strikeDeg)}°  |  جهت شیب: ${"%.0f".format(m.dipDirectionDeg)}°",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                if (m.latitude != null && m.longitude != null) {
                                    val gpsLine = buildString {
                                        append(String.format(Locale.US, "GPS: %.5f, %.5f", m.latitude, m.longitude))
                                        m.altitudeM?.let { append(" • ارتفاع: ${"%.0f".format(it)}m") }
                                    }
                                    Text(
                                        text = gpsLine,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Text(fmt.format(Date(m.recordedAtMillis)), style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                            }
                            if (m.latitude != null && m.longitude != null) {
                                IconButton(
                                    onClick = {
                                        vm.saveClinoMeasurementToMap(m)
                                        onOpenMap()
                                    },
                                    modifier = Modifier.testTag("clino_item_map_${m.id}")
                                ) {
                                    Icon(Icons.Default.LocationOn, contentDescription = "ثبت و نمایش روی نقشه", tint = Color(0xFF1B5E20))
                                }
                            }
                            IconButton(onClick = {
                                vm.applyClinoToEditor(m.dipDeg, m.strikeDeg)
                                feedbackMsg = "مقادیر ${m.label} روی ابزار ترسیم اعمال شد."
                            }) {
                                Icon(Icons.Default.PlayForWork, contentDescription = "اعمال روی ترسیم", tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = { vm.deleteClinoMeasurement(m) }) {
                                Icon(Icons.Default.Delete, contentDescription = "حذف برداشت", tint = Color(0xFFC62828))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricBox(
    title: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.1f)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = accent)
            Spacer(Modifier.height(2.dp))
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = accent)
        }
    }
}

@Composable
private fun CompassClinoDial(
    compassHeadingDeg: Float,
    strikeDeg: Float,
    dipDirDeg: Float,
    dipDeg: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val r = size.minDimension / 2f - 8f
        val c = center

        drawCircle(Color(0xFFF1F5FB), radius = r, center = c)
        drawCircle(Color(0xFF0D47A1), radius = r, center = c, style = Stroke(width = 3f))

        // چرخش صفحه قطب‌نما بر اساس آزیموت گوشی تا شمال واقعی ثابت بماند
        rotate(-compassHeadingDeg, pivot = c) {
            drawLine(Color(0xFFD32F2F), Offset(c.x, c.y - r + 14f), Offset(c.x, c.y), strokeWidth = 5f)
            drawLine(Color(0xFF455A64), Offset(c.x, c.y), Offset(c.x, c.y + r - 14f), strokeWidth = 4f)
            drawContext.canvas.nativeCanvas.apply {
                val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.parseColor("#D32F2F")
                    textSize = 24f
                    isFakeBoldText = true
                    textAlign = android.graphics.Paint.Align.CENTER
                }
                drawText("N", c.x, c.y - r + 24f, p)
            }
        }

        // خط امتداد و علامت جهت شیب (Strike & Dip symbol ⊢)
        rotate(strikeDeg - compassHeadingDeg, pivot = c) {
            drawLine(Color(0xFF00695C), Offset(c.x, c.y - r * 0.58f), Offset(c.x, c.y + r * 0.58f), strokeWidth = 6f)
            if (dipDeg >= 2f) {
                // تیک جهت شیب عمود بر خط امتداد (قاعده دست راست: +90 درجه به راست)
                drawLine(Color(0xFFEF6C00), Offset(c.x, c.y), Offset(c.x + r * 0.35f, c.y), strokeWidth = 6f)
            }
        }
        drawCircle(Color(0xFF0D47A1), radius = 6f, center = c)
    }
}

@Composable
private fun BubbleLevelGauge(
    rollDeg: Float,
    pitchDeg: Float,
    isLevel: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val r = size.minDimension / 2f - 8f
        val c = center
        val bg = if (isLevel) Color(0xFFE8F5E9) else Color(0xFFFFF8E1)
        val ringColor = if (isLevel) Color(0xFF2E7D32) else Color(0xFFEF6C00)

        drawCircle(bg, radius = r, center = c)
        drawCircle(ringColor, radius = r, center = c, style = Stroke(width = 3f))
        drawCircle(ringColor.copy(alpha = 0.45f), radius = r * 0.3f, center = c, style = Stroke(width = 2f))
        drawLine(ringColor.copy(alpha = 0.35f), Offset(c.x - r, c.y), Offset(c.x + r, c.y), strokeWidth = 1.5f)
        drawLine(ringColor.copy(alpha = 0.35f), Offset(c.x, c.y - r), Offset(c.x, c.y + r), strokeWidth = 1.5f)

        val maxOffset = r * 0.72f
        val bx = (c.x + (rollDeg / 45f).coerceIn(-1f, 1f) * maxOffset)
        val by = (c.y - (pitchDeg / 45f).coerceIn(-1f, 1f) * maxOffset)
        drawCircle(ringColor, radius = r * 0.19f, center = Offset(bx, by))
    }
}
