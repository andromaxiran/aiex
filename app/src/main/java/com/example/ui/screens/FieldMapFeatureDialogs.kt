package com.example.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.calc.GeoCalculator
import com.example.domain.model.FieldMapFeature
import com.example.domain.model.LatLonPoint
import com.example.domain.model.MapFeatureType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@Composable
private fun rememberLocalPhotoBitmap(path: String, maxSizePx: Int): ImageBitmap? {
    val state by produceState<ImageBitmap?>(initialValue = null, path, maxSizePx) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val f = File(path)
                if (!f.exists()) return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.absolutePath, bounds)
                var sample = 1
                while (bounds.outWidth / sample > maxSizePx || bounds.outHeight / sample > maxSizePx) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                BitmapFactory.decodeFile(f.absolutePath, opts)?.asImageBitmap()
            }.getOrNull()
        }
    }
    return state
}

private fun featureSummaryText(feature: FieldMapFeature): String {
    return when (feature.type) {
        MapFeatureType.POINT -> feature.coordinates.firstOrNull()?.let {
            String.format(Locale.US, "مختصات: %.5f, %.5f", it.lat, it.lon)
        } ?: "نقطه"
        MapFeatureType.POLYLINE -> {
            val len = GeoCalculator.polylineLengthMeters(feature.coordinates)
            val lenText = if (len >= 1000.0) String.format(Locale.US, "%.2f کیلومتر", len / 1000.0)
            else String.format(Locale.US, "%.1f متر", len)
            "طول مسیر: $lenText (${feature.coordinates.size} گره)"
        }
        MapFeatureType.TRACK -> {
            val len = GeoCalculator.polylineLengthMeters(feature.coordinates)
            val lenText = if (len >= 1000.0) String.format(Locale.US, "%.2f کیلومتر", len / 1000.0)
            else String.format(Locale.US, "%.1f متر", len)
            "طول ترک GPS: $lenText (${feature.coordinates.size} نقطه)"
        }
        MapFeatureType.POLYGON -> {
            val area = GeoCalculator.geographicPolygonAreaSqMeters(feature.coordinates)
            val areaText = if (area >= 10000.0) String.format(Locale.US, "%.2f هکتار", area / 10000.0)
            else String.format(Locale.US, "%.0f مترمربع", area)
            "مساحت: $areaText (${feature.coordinates.size} راس)"
        }
    }
}

@Composable
fun FeatureDetailPopupDialog(
    feature: FieldMapFeature,
    onDismiss: () -> Unit,
    onFocusOnMap: () -> Unit,
    onEditClick: () -> Unit,
    onExportShareClick: () -> Unit,
    onAddFromCamera: () -> Unit,
    onAddFromGallery: () -> Unit,
    onRemovePhoto: (String) -> Unit,
    onPreviewPhoto: (String) -> Unit,
    onDeleteFeature: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(Color(feature.colorHex))
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(feature.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        feature.type.titleFa,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            featureSummaryText(feature),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (feature.notes.isNotBlank()) {
                            Text(
                                feature.notes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Photos Section (Camera & Gallery)
                Text(
                    "تصاویر پیوست (${feature.photoPaths.size})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                if (feature.photoPaths.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(feature.photoPaths, key = { it }) { path ->
                            val thumb = rememberLocalPhotoBitmap(path, maxSizePx = 320)
                            Box(
                                modifier = Modifier
                                    .size(92.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                                    .clickable { onPreviewPhoto(path) }
                            ) {
                                if (thumb != null) {
                                    Image(
                                        bitmap = thumb,
                                        contentDescription = "تصویر پیوست عارضه",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Image, contentDescription = null, tint = Color.Gray)
                                    }
                                }
                                IconButton(
                                    onClick = { onRemovePhoto(path) },
                                    modifier = Modifier.align(Alignment.TopEnd)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xBB000000)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "حذف عکس",
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onAddFromCamera,
                        modifier = Modifier.weight(1f).testTag("feature_popup_camera")
                    ) {
                        Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("دوربین")
                    }
                    FilledTonalButton(
                        onClick = onAddFromGallery,
                        modifier = Modifier.weight(1f).testTag("feature_popup_gallery")
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("گالری")
                    }
                }

                HorizontalDivider()

                // Primary Feature Actions: Edit & Export/Share
                Button(
                    onClick = onEditClick,
                    modifier = Modifier.fillMaxWidth().testTag("feature_popup_edit")
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("ویرایش مشخصات و رنگ")
                }

                FilledTonalButton(
                    onClick = onExportShareClick,
                    modifier = Modifier.fillMaxWidth().testTag("feature_popup_export")
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("خروجی و اشتراک‌گذاری (KMZ / KML / ...)")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onFocusOnMap,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("بزرگ‌نمایی")
                    }
                    OutlinedButton(
                        onClick = onDeleteFeature,
                        border = BorderStroke(1.dp, Color(0xFFC62828)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFC62828)),
                        modifier = Modifier.weight(1f).testTag("feature_popup_delete")
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("حذف")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("بستن") }
        }
    )
}

@Composable
fun FeatureEditDialog(
    feature: FieldMapFeature,
    palette: List<Long>,
    onDismiss: () -> Unit,
    onSave: (FieldMapFeature) -> Unit
) {
    val decimalKeyboard = remember { KeyboardOptions(keyboardType = KeyboardType.Decimal) }
    var name by remember(feature.id) { mutableStateOf(feature.name) }
    var notes by remember(feature.id) { mutableStateOf(feature.notes) }
    var selectedColor by remember(feature.id) { mutableLongStateOf(feature.colorHex) }
    var latText by remember(feature.id) {
        mutableStateOf(
            feature.coordinates.firstOrNull()?.let { String.format(Locale.US, "%.6f", it.lat) }.orEmpty()
        )
    }
    var lonText by remember(feature.id) {
        mutableStateOf(
            feature.coordinates.firstOrNull()?.let { String.format(Locale.US, "%.6f", it.lon) }.orEmpty()
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ویرایش ${feature.type.titleFa}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("نام عارضه") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("edit_feature_name_input")
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("یادداشت زمین‌شناسی / صحرایی") },
                    modifier = Modifier.fillMaxWidth().testTag("edit_feature_notes_input")
                )
                if (feature.type == MapFeatureType.POINT) {
                    OutlinedTextField(
                        value = latText,
                        onValueChange = { latText = it },
                        label = { Text("عرض جغرافیایی (Latitude)") },
                        singleLine = true,
                        keyboardOptions = decimalKeyboard,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = lonText,
                        onValueChange = { lonText = it },
                        label = { Text("طول جغرافیایی (Longitude)") },
                        singleLine = true,
                        keyboardOptions = decimalKeyboard,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Text("رنگ نمایش:", style = MaterialTheme.typography.labelMedium)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    palette.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    width = if (selectedColor == hex) 3.dp else 1.dp,
                                    color = if (selectedColor == hex) MaterialTheme.colorScheme.onSurface else Color.Gray,
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = hex }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val updatedCoords = if (feature.type == MapFeatureType.POINT) {
                        val lat = latText.replace('٫', '.').replace(',', '.').trim().toDoubleOrNull()
                        val lon = lonText.replace('٫', '.').replace(',', '.').trim().toDoubleOrNull()
                        if (lat != null && lon != null && lat in -85.0..85.0 && lon in -180.0..180.0) {
                            listOf(LatLonPoint(lat, lon))
                        } else {
                            feature.coordinates
                        }
                    } else {
                        feature.coordinates
                    }
                    onSave(
                        feature.copy(
                            name = name.ifBlank { feature.name },
                            notes = notes,
                            colorHex = selectedColor,
                            coordinates = updatedCoords
                        )
                    )
                },
                modifier = Modifier.testTag("edit_feature_confirm_button")
            ) { Text("ذخیره تغییرات") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("انصراف") }
        }
    )
}

@Composable
fun PhotoPreviewDialog(
    photoPath: String,
    onDismiss: () -> Unit
) {
    val bmp = rememberLocalPhotoBitmap(photoPath, maxSizePx = 1400)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("پیش‌نمایش تصویر") },
        text = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp, max = 420.dp),
                contentAlignment = Alignment.Center
            ) {
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = "تصویر عارضه",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp))
                    )
                } else {
                    CircularProgressIndicator()
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("بستن") }
        }
    )
}
