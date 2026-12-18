package com.example.ui.screens

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.ai.RockAnalysisResult
import com.example.domain.calc.GeoCoordinateConverter
import com.example.location.FieldGpsHelper
import java.util.Locale

@Composable
fun SaveRockToMapDialog(
    result: RockAnalysisResult,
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

    var pointName by remember(result) { mutableStateOf("${result.rockNameFa} (${result.category})") }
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
            gpsStatus = "دسترسی GPS داده نشد؛ می‌توانید مختصات را به‌صورت دستی وارد کنید."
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
        title = { Text("ثبت موقعیت سنگ روی نقشه") },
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
                    label = { Text("نام نقطه روی نقشه") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("rock_map_name_input")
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
                    modifier = Modifier.fillMaxWidth().testTag("rock_map_fetch_gps_button")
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
                        modifier = Modifier.weight(1f).testTag("rock_map_lat_input")
                    )
                    OutlinedTextField(
                        value = lonText,
                        onValueChange = { lonText = it },
                        label = { Text("طول جغرافیایی (Lon)") },
                        placeholder = { Text("55.987654") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f).testTag("rock_map_lon_input")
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
                    label = { Text("توضیحات تکمیلی نمونه") },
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
                            "پیوست کردن عکس سنگ به نقطه نقشه (قابل خروجی در KMZ)",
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
                    modifier = Modifier.testTag("rock_map_save_only_button")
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
                    modifier = Modifier.testTag("rock_map_save_and_open_button")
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
