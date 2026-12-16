package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Engineering
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                    }
                },
                title = { Text("درباره برنامه") }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                Icons.Default.Engineering,
                contentDescription = "نشان مهندسی GeoLayer",
                modifier = Modifier.size(72.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(16.dp))
            Card(modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("نام نرم‌افزار: GeoLayer", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("طراح و سازنده: احمد حاجی شمسایی", style = MaterialTheme.typography.titleMedium)
                    Text("نسخه: 1.0", style = MaterialTheme.typography.bodyLarge)
                    HorizontalDivider()
                    Text(
                        "نرم‌افزار تخصصی ترسیم مقاطع زمین‌شناسی، مدیریت لایه‌ها و گمانه‌ها، تحلیل‌های مهندسی و مدلسازی سه‌بعدی با قابلیت کارکرد کاملاً آفلاین.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}
