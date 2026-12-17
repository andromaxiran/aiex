package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.export.GeoExporter
import com.example.viewmodel.GeoViewModel
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportScreen(
    vm: GeoViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val project by vm.currentProject.collectAsStateWithLifecycle()
    val layers by vm.layers.collectAsStateWithLifecycle()
    val structures by vm.structures.collectAsStateWithLifecycle()
    val boreholes by vm.boreholes.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedBoreholeId by remember { mutableStateOf<String?>(null) }
    var statusMsg by remember { mutableStateOf("") }
    var lastFile by remember { mutableStateOf<Pair<File, String>?>(null) }

    val activeBorehole = boreholes.firstOrNull { it.id == selectedBoreholeId } ?: boreholes.firstOrNull()

    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            vm.restoreProjectFromJsonUri(context, uri) { _, msg -> statusMsg = msg }
        }
    }

    fun generate(label: String, mime: String, creator: () -> File) {
        runCatching { creator() }.onSuccess { f ->
            lastFile = f to mime
            statusMsg = "فایل $label با موفقیت ساخته شد:\n${f.name}"
        }.onFailure {
            statusMsg = "خطا در ساخت $label: ${it.localizedMessage}"
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                    }
                },
                title = { Text("گزارش‌گیری، خروجی و بازیابی") }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 620.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("پروژه فعلی: ${project?.name ?: "-"}", fontWeight = FontWeight.Bold)

                TabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("گزارش ترسیم لایه‌ها") },
                        icon = { Icon(Icons.Default.Layers, contentDescription = null) },
                        modifier = Modifier.testTag("tab_export_layers")
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("گزارش لاگ گمانه‌ها") },
                        icon = { Icon(Icons.Default.VerticalAlignBottom, contentDescription = null) },
                        modifier = Modifier.testTag("tab_export_boreholes")
                    )
                }

                if (selectedTab == 0) {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "خروجی مستقل مقطع زمین‌شناسی و لایه‌ها (${layers.size} لایه، ${structures.size} ساختار)",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Button(
                                modifier = Modifier.fillMaxWidth().testTag("export_section_pdf_button"),
                                onClick = {
                                    val p = project ?: return@Button
                                    generate("گزارش PDF مقطع", "application/pdf") {
                                        GeoExporter.exportSectionPdf(context, p, layers, structures)
                                    }
                                }
                            ) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null); Spacer(Modifier.width(8.dp))
                                Text("گزارش PDF مقطع و جدول لایه‌ها")
                            }
                            Button(
                                modifier = Modifier.fillMaxWidth().testTag("export_section_png_button"),
                                onClick = {
                                    val p = project ?: return@Button
                                    generate("تصویر PNG مقطع", "image/png") {
                                        GeoExporter.exportSectionPng(context, p, layers, structures)
                                    }
                                }
                            ) {
                                Icon(Icons.Default.Image, contentDescription = null); Spacer(Modifier.width(8.dp))
                                Text("تصویر مهندسی PNG مقطع")
                            }
                            Button(
                                modifier = Modifier.fillMaxWidth().testTag("export_svg_button"),
                                onClick = {
                                    val p = project ?: return@Button
                                    generate("فایل برداری SVG", "image/svg+xml") {
                                        GeoExporter.exportSvg(context, p, layers, structures)
                                    }
                                }
                            ) {
                                Icon(Icons.Default.Polyline, contentDescription = null); Spacer(Modifier.width(8.dp))
                                Text("خروجی برداری SVG لایه‌ها")
                            }
                            Button(
                                modifier = Modifier.fillMaxWidth().testTag("export_layers_csv_button"),
                                onClick = {
                                    val p = project ?: return@Button
                                    generate("جدول اکسل CSV لایه‌ها", "text/csv") {
                                        GeoExporter.exportLayersCsv(context, p, layers, structures)
                                    }
                                }
                            ) {
                                Icon(Icons.Default.TableChart, contentDescription = null); Spacer(Modifier.width(8.dp))
                                Text("جدول اکسل CSV لایه‌ها و ساختارها")
                            }
                            Button(
                                modifier = Modifier.fillMaxWidth().testTag("export_dxf_button"),
                                onClick = {
                                    val p = project ?: return@Button
                                    generate("فایل اتوکد DXF", "application/dxf") {
                                        GeoExporter.exportDxf(context, p, layers, structures)
                                    }
                                }
                            ) {
                                Icon(Icons.Default.Architecture, contentDescription = null); Spacer(Modifier.width(8.dp))
                                Text("خروجی اتوکد مهندسی DXF")
                            }
                        }
                    }
                } else {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "خروجی مستقل لاگ حفاری، لیتولوژی و عیار گمانه‌ها (${boreholes.size} گمانه)",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall
                            )
                            if (boreholes.isEmpty()) {
                                Text(
                                    "هیچ گمانه‌ای برای این پروژه ثبت نشده است.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            } else {
                                Text("انتخاب گمانه برای خروجی تصویر تکی:", style = MaterialTheme.typography.labelMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    boreholes.forEach { bh ->
                                        FilterChip(
                                            selected = activeBorehole?.id == bh.id,
                                            onClick = { selectedBoreholeId = bh.id },
                                            label = { Text(bh.boreholeCode) }
                                        )
                                    }
                                }
                                Button(
                                    modifier = Modifier.fillMaxWidth().testTag("export_boreholes_pdf_button"),
                                    onClick = {
                                        val p = project ?: return@Button
                                        generate("گزارش PDF لاگ گمانه‌ها", "application/pdf") {
                                            GeoExporter.exportBoreholesPdf(context, p, boreholes)
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.PictureAsPdf, contentDescription = null); Spacer(Modifier.width(8.dp))
                                    Text("گزارش PDF کامل لاگ همه گمانه‌ها")
                                }
                                Button(
                                    modifier = Modifier.fillMaxWidth().testTag("export_borehole_png_button"),
                                    enabled = activeBorehole != null,
                                    onClick = {
                                        val p = project ?: return@Button
                                        val bh = activeBorehole ?: return@Button
                                        generate("تصویر PNG لاگ ${bh.boreholeCode}", "image/png") {
                                            GeoExporter.exportBoreholeLogPng(context, p, bh)
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.Image, contentDescription = null); Spacer(Modifier.width(8.dp))
                                    Text("خروجی تصویر PNG لاگ ${activeBorehole?.boreholeCode ?: ""}")
                                }
                                Button(
                                    modifier = Modifier.fillMaxWidth().testTag("export_boreholes_csv_button"),
                                    onClick = {
                                        val p = project ?: return@Button
                                        generate("جدول اکسل CSV گمانه‌ها", "text/csv") {
                                            GeoExporter.exportBoreholesCsv(context, p, boreholes)
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.TableChart, contentDescription = null); Spacer(Modifier.width(8.dp))
                                    Text("جدول اکسل CSV لیتولوژی و عیار گمانه‌ها")
                                }
                            }
                        }
                    }
                }

                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("پشتیبان‌گیری و بازیابی کامل پروژه (JSON)", fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                modifier = Modifier.weight(1f).testTag("backup_json_button"),
                                onClick = {
                                    val p = project ?: return@OutlinedButton
                                    generate("پشتیبان پروژه", "application/json") {
                                        GeoExporter.exportProjectBackupJson(context, p, layers, structures, boreholes)
                                    }
                                }
                            ) { Text("پشتیبان‌گیری") }

                            OutlinedButton(
                                modifier = Modifier.weight(1f).testTag("restore_json_button"),
                                onClick = { restoreLauncher.launch(arrayOf("application/json", "*/*")) }
                            ) { Text("بازیابی پروژه") }
                        }
                    }
                }

                if (statusMsg.isNotBlank()) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(statusMsg)
                            lastFile?.let { (file, mime) ->
                                Spacer(Modifier.height(8.dp))
                                Button(onClick = { GeoExporter.shareFile(context, file, mime) }) {
                                    Icon(Icons.Default.Share, contentDescription = null); Spacer(Modifier.width(8.dp))
                                    Text("اشتراک‌گذاری / ذخیره فایل")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
