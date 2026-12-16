package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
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
                Text(
                    "با لمس و کشیدن یک انگشت مدل را بچرخانید و با دو انگشت بزرگ‌نمایی/کوچک‌نمایی کنید (لایه‌ها: ${layers.size} | گسل‌ها: ${structures.size} | گمانه‌ها: ${boreholes.size})",
                    modifier = Modifier.padding(10.dp),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Geo3DViewer(
                layers = layers,
                structures = structures,
                boreholes = boreholes,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
