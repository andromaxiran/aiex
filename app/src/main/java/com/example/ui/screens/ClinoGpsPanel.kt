package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import com.example.domain.calc.GeoCoordinateConverter
import com.example.location.FieldGpsHelper
import java.util.Locale

@Composable
fun ClinoGpsLocationPanel(
    latText: String,
    onLatChange: (String) -> Unit,
    lonText: String,
    onLonChange: (String) -> Unit,
    altText: String,
    onAltChange: (String) -> Unit,
    gpsAccuracyM: Float?,
    onAccuracyChange: (Float?) -> Unit,
    alsoSaveOnMap: Boolean,
    onAlsoSaveOnMapChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
    var gpsLoading by remember { mutableStateOf(false) }
    var gpsStatus by remember { mutableStateOf<String?>(null) }

    fun fetchGps() {
        gpsLoading = true
        gpsStatus = null
        FieldGpsHelper.fetchCurrentGpsFix(context) { fix, err ->
            if (fix != null) {
                if (!fix.isCached) gpsLoading = false
                onLatChange(String.format(Locale.US, "%.6f", fix.lat))
                onLonChange(String.format(Locale.US, "%.6f", fix.lon))
                fix.altitudeM?.let { onAltChange(String.format(Locale.US, "%.1f", it)) }
                onAccuracyChange(fix.accuracyM)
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
            gpsStatus = "دسترسی GPS داده نشد؛ می‌توانید مختصات لایه را دستی وارد کنید."
        }
    }

    val parsedLat = latText.trim().replace(',', '.').toDoubleOrNull()
    val parsedLon = lonText.trim().replace(',', '.').toDoubleOrNull()
    val coordsValid = parsedLat != null && parsedLon != null &&
        parsedLat in -90.0..90.0 && parsedLon in -180.0..180.0

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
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
                Text(
                    "موقعیت مکانی و GPS لایه",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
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
                    modifier = Modifier.testTag("clino_fetch_gps_button")
                ) {
                    if (gpsLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(if (gpsLoading) "دریافت..." else "دریافت GPS")
                }
            }

            gpsStatus?.let { status ->
                Text(
                    text = status,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (coordsValid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = latText,
                    onValueChange = onLatChange,
                    label = { Text("Lat (عرض)") },
                    placeholder = { Text("30.123456") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f).testTag("clino_lat_input")
                )
                OutlinedTextField(
                    value = lonText,
                    onValueChange = onLonChange,
                    label = { Text("Lon (طول)") },
                    placeholder = { Text("55.987654") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f).testTag("clino_lon_input")
                )
                OutlinedTextField(
                    value = altText,
                    onValueChange = onAltChange,
                    label = { Text("ارتفاع m") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.width(92.dp).testTag("clino_alt_input")
                )
            }

            if (coordsValid) {
                val utm = remember(parsedLat, parsedLon) {
                    GeoCoordinateConverter.latLonToUtm(parsedLat!!, parsedLon!!)
                }
                Text(
                    text = utm.formatCompact(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = alsoSaveOnMap,
                        onCheckedChange = onAlsoSaveOnMapChange,
                        modifier = Modifier.testTag("clino_save_to_map_checkbox")
                    )
                    Text(
                        text = buildString {
                            append("ثبت همزمان موقعیت لایه روی نقشه")
                            gpsAccuracyM?.let { append(" (دقت ±${"%.0f".format(it)}m)") }
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}
