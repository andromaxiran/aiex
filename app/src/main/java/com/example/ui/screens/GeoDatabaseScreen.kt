package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.entity.GeoCatalogItemEntity
import com.example.domain.model.GeoCatalogCategory
import com.example.viewmodel.GeoViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeoDatabaseScreen(
    vm: GeoViewModel,
    onBack: () -> Unit
) {
    val items by vm.catalogItems.collectAsStateWithLifecycle()
    var selectedCat by remember { mutableStateOf(GeoCatalogCategory.IGNEOUS) }
    var showAdd by remember { mutableStateOf(false) }

    val filtered = items.filter { it.category == selectedCat.name }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                    }
                },
                title = { Text("بانک اطلاعات زمین‌شناسی") }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAdd = true },
                modifier = Modifier.testTag("add_catalog_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "افزودن مورد جدید")
            }
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                GeoCatalogCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = cat == selectedCat,
                        onClick = { selectedCat = cat },
                        label = { Text(cat.titleFa) }
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { it.id }) { item ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(28.dp).background(Color(item.colorHex), CircleShape))
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${item.nameFa} (${item.nameEn})  [${item.symbolCode}]", fontWeight = FontWeight.Bold)
                                Text(item.description, style = MaterialTheme.typography.bodySmall)
                            }
                            if (item.isCustom) {
                                IconButton(onClick = { vm.deleteCatalogItem(item) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "حذف مورد", tint = Color(0xFFC62828))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var nameFa by remember { mutableStateOf("") }
        var nameEn by remember { mutableStateOf("") }
        var symbol by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("افزودن به ${selectedCat.titleFa}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = nameFa, onValueChange = { nameFa = it }, label = { Text("نام فارسی") })
                    OutlinedTextField(value = nameEn, onValueChange = { nameEn = it }, label = { Text("نام انگلیسی") })
                    OutlinedTextField(value = symbol, onValueChange = { symbol = it }, label = { Text("کد اختصاری / نماد") })
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("توضیحات") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (nameFa.isNotBlank()) {
                        vm.addCatalogItem(
                            GeoCatalogItemEntity(
                                category = selectedCat.name,
                                nameFa = nameFa,
                                nameEn = nameEn.ifBlank { nameFa },
                                colorHex = 0xFF26A69A,
                                hatchPattern = "DIAGONAL",
                                symbolCode = symbol.ifBlank { "Cu" },
                                description = desc,
                                isCustom = true
                            )
                        )
                    }
                    showAdd = false
                }) { Text("ذخیره") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("لغو") } }
        )
    }
}
