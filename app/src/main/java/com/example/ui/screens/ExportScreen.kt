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

    var statusMsg by remember { mutableStateOf("") }
    var lastFile by remember { mutableStateOf<Pair<File, String>?>(null) }

    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            vm.restoreProjectFromJsonUri(context, uri) { _, msg -> statusMsg = msg }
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
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("پروژه فعلی: ${project?.name ?: "-"}", fontWeight = FontWeight.Bold)

                fun generate(label: String, mime: String, creator: () -> File) {
                    runCatching { creator() }.onSuccess { f ->
                        lastFile = f to mime
                        statusMsg = "فایل $label با موفقیت ساخته شد:\n${f.name}"
                    }.onFailure {
                        statusMsg = "خطا در ساخت $label: ${it.localizedMessage}"
                    }
                }

                Button(
                    modifier = Modifier.fillMaxWidth().testTag("export_pdf_button"),
                    onClick = {
                        val p = project ?: return@Button
                        generate("PDF", "application/pdf") { GeoExporter.exportPdf(context, p, layers, structures, boreholes) }
                    }
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null); Spacer(Modifier.width(8.dp))
                    Text("خروجی گزارش مهندسی PDF")
                }

                Button(
                    modifier = Modifier.fillMaxWidth().testTag("export_png_button"),
                    onClick = {
                        val p = project ?: return@Button
                        generate("PNG", "image/png") { GeoExporter.exportPng(context, p, layers, structures, boreholes) }
                    }
                ) {
                    Icon(Icons.Default.Image, contentDescription = null); Spacer(Modifier.width(8.dp))
                    Text("خروجی تصویر باکیفیت PNG")
                }

                Button(
                    modifier = Modifier.fillMaxWidth().testTag("export_svg_button"),
                    onClick = {
                        val p = project ?: return@Button
                        generate("SVG", "image/svg+xml") { GeoExporter.exportSvg(context, p, layers, structures) }
                    }
                ) {
                    Icon(Icons.Default.Polyline, contentDescription = null); Spacer(Modifier.width(8.dp))
                    Text("خروجی برداری SVG")
                }

                Button(
                    modifier = Modifier.fillMaxWidth().testTag("export_csv_button"),
                    onClick = {
                        val p = project ?: return@Button
                        generate("CSV", "text/csv") { GeoExporter.exportCsv(context, p, layers, boreholes) }
                    }
                ) {
                    Icon(Icons.Default.TableChart, contentDescription = null); Spacer(Modifier.width(8.dp))
                    Text("خروجی جدول اطلاعات اکسل CSV")
                }

                Button(
                    modifier = Modifier.fillMaxWidth().testTag("export_dxf_button"),
                    onClick = {
                        val p = project ?: return@Button
                        generate("DXF", "application/dxf") { GeoExporter.exportDxf(context, p, layers, structures) }
                    }
                ) {
                    Icon(Icons.Default.Architecture, contentDescription = null); Spacer(Modifier.width(8.dp))
                    Text("خروجی اتوکد مهندسی DXF")
                }

                HorizontalDivider(Modifier.padding(vertical = 6.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f).testTag("backup_json_button"),
                        onClick = {
                            val p = project ?: return@OutlinedButton
                            generate("پشتیبان پروژه", "application/json") {
                                GeoExporter.exportProjectBackupJson(context, p, layers, structures, boreholes)
                            }
                        }
                    ) { Text("پشتیبان‌گیری پروژه") }

                    OutlinedButton(
                        modifier = Modifier.weight(1f).testTag("restore_json_button"),
                        onClick = { restoreLauncher.launch(arrayOf("application/json", "*/*")) }
                    ) { Text("بازیابی پروژه") }
                }

                if (statusMsg.isNotBlank()) {
                    Card(modifier = Modifier.fillMaxWidth()) {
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
