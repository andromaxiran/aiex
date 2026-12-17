package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.Geo3DViewer
import com.example.viewmodel.GeoViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Viewer3DScreen(
    vm: GeoViewModel,
    onBack: () -> Unit
) {
    val layers by vm.layers.collectAsStateWithLifecycle()
    val structures by vm.structures.collectAsStateWithLifecycle()
    val boreholes by vm.boreholes.collectAsStateWithLifecycle()

    var showLayers by remember { mutableStateOf(true) }
    var showFaults by remember { mutableStateOf(true) }
    var showBoreholes by remember { mutableStateOf(true) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                    }
                },
                title = { Text("نمایش سه‌بعدی مدل زمین‌شناسی") }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(
                        "با یک انگشت بچرخانید و با دو انگشت زوم کنید | گمانه‌ها با رنگ لیتولوژی واقعی و غلاف عیار نمایش داده می‌شوند",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = showLayers,
                            onClick = { showLayers = !showLayers },
                            label = { Text("لایه‌ها (${layers.size})") }
                        )
                        FilterChip(
                            selected = showFaults,
                            onClick = { showFaults = !showFaults },
                            label = { Text("گسل‌ها (${structures.size})") }
                        )
                        FilterChip(
                            selected = showBoreholes,
                            onClick = { showBoreholes = !showBoreholes },
                            label = { Text("گمانه‌ها (${boreholes.size})") }
                        )
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Geo3DViewer(
                    layers = layers,
                    structures = structures,
                    boreholes = boreholes,
                    showLayers = showLayers,
                    showFaults = showFaults,
                    showBoreholes = showBoreholes,
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (showBoreholes && boreholes.isNotEmpty()) {
                val distinctLithologies = boreholes.flatMap { it.intervals }.distinctBy { it.rockName to it.colorHex }
                if (distinctLithologies.isNotEmpty()) {
                    Surface(tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                        Row(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("رنگ لیتولوژی گمانه‌ها:", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                            distinctLithologies.forEach { iv ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(Modifier.size(12.dp).background(Color(iv.colorHex), CircleShape))
                                    Text(iv.rockName, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
