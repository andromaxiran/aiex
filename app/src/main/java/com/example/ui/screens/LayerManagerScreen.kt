package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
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
import com.example.domain.model.GeoLayerItem
import com.example.viewmodel.GeoViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayerManagerScreen(
    vm: GeoViewModel,
    onBack: () -> Unit
) {
    val layers by vm.layers.collectAsStateWithLifecycle()
    var editingLayer by remember { mutableStateOf<GeoLayerItem?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                    }
                },
                title = { Text("مدیریت لایه‌های زمین‌شناسی") }
            )
        }
    ) { padding ->
        if (layers.isEmpty()) {
            Box(
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("هنوز لایه‌ای ترسیم نشده است", style = MaterialTheme.typography.titleMedium)
                    Text("از صفحه ترسیم مقطع برای رسم لایه‌های جدید استفاده کنید.", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.padding(padding).fillMaxSize().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(layers, key = { it.id }) { layer ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(24.dp).background(Color(layer.colorHex), CircleShape))
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(layer.name, fontWeight = FontWeight.Bold)
                                Text(
                                    "سنگ: ${layer.rockTypeName} | ضخامت: ${layer.thicknessMeters}m | عمق: ${layer.topDepthMeters}m | شیب: ${layer.dipAngleDeg}° | امتداد: ${layer.strikeAzimuthDeg}°",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            IconButton(onClick = { vm.moveLayer(layer.id, -1) }) { Icon(Icons.Default.ArrowUpward, contentDescription = "انتقال به بالا") }
                            IconButton(onClick = { vm.moveLayer(layer.id, 1) }) { Icon(Icons.Default.ArrowDownward, contentDescription = "انتقال به پایین") }
                            IconButton(onClick = { editingLayer = layer }) { Icon(Icons.Default.Edit, contentDescription = "ویرایش مشخصات") }
                            IconButton(onClick = { vm.toggleLayerVisibility(layer.id) }) {
                                Icon(
                                    if (layer.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = "تغییر وضعیت نمایش"
                                )
                            }
                            IconButton(onClick = { vm.deleteLayer(layer.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "حذف لایه", tint = Color(0xFFC62828))
                            }
                        }
                    }
                }
            }
        }
    }

    editingLayer?.let { target ->
        var name by remember { mutableStateOf(target.name) }
        var thick by remember { mutableStateOf(target.thicknessMeters.toString()) }
        var depth by remember { mutableStateOf(target.topDepthMeters.toString()) }
        var dip by remember { mutableStateOf(target.dipAngleDeg.toString()) }
        var strike by remember { mutableStateOf(target.strikeAzimuthDeg.toString()) }

        AlertDialog(
            onDismissRequest = { editingLayer = null },
            title = { Text("ویرایش مشخصات مهندسی لایه") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val decimalKeyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("نام لایه") }, singleLine = true)
                    OutlinedTextField(value = thick, onValueChange = { thick = it }, label = { Text("ضخامت (متر)") }, singleLine = true, keyboardOptions = decimalKeyboard)
                    OutlinedTextField(value = depth, onValueChange = { depth = it }, label = { Text("عمق رویه (متر)") }, singleLine = true, keyboardOptions = decimalKeyboard)
                    OutlinedTextField(value = dip, onValueChange = { dip = it }, label = { Text("شیب (درجه)") }, singleLine = true, keyboardOptions = decimalKeyboard)
                    OutlinedTextField(value = strike, onValueChange = { strike = it }, label = { Text("امتداد (درجه)") }, singleLine = true, keyboardOptions = decimalKeyboard)
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.updateLayerProperties(
                        target.copy(
                            name = name,
                            thicknessMeters = thick.toFloatOrNull() ?: target.thicknessMeters,
                            topDepthMeters = depth.toFloatOrNull() ?: target.topDepthMeters,
                            dipAngleDeg = dip.toFloatOrNull() ?: target.dipAngleDeg,
                            strikeAzimuthDeg = strike.toFloatOrNull() ?: target.strikeAzimuthDeg
                        )
                    )
                    editingLayer = null
                }) { Text("ذخیره") }
            },
            dismissButton = { TextButton(onClick = { editingLayer = null }) { Text("بستن") } }
        )
    }
}
