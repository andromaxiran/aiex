package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.Routes
import com.example.viewmodel.GeoViewModel

private data class HomeMenuItem(
    val tag: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val color: Color,
    val action: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    vm: GeoViewModel,
    onNavigate: (String) -> Unit
) {
    val currentProject by vm.currentProject.collectAsStateWithLifecycle()
    val layers by vm.layers.collectAsStateWithLifecycle()
    val boreholes by vm.boreholes.collectAsStateWithLifecycle()
    var showCreateDialog by remember { mutableStateOf(false) }

    val menuItems = listOf(
        HomeMenuItem("menu_new_project", "ایجاد پروژه جدید", "تعریف محدوده، مقیاس و آزیموت", Icons.Default.CreateNewFolder, Color(0xFF0D47A1)) {
            showCreateDialog = true
        },
        HomeMenuItem("menu_projects", "پروژه‌های ذخیره‌شده", "مدیریت پروژه‌های آفلاین", Icons.Default.FolderOpen, Color(0xFF1565C0)) {
            onNavigate(Routes.PROJECTS)
        },
        HomeMenuItem("menu_editor", "ترسیم مقطع زمین‌شناسی", "بوم مهندسی، قلم، گسل و چین", Icons.Default.Draw, Color(0xFF00695C)) {
            onNavigate(Routes.EDITOR)
        },
        HomeMenuItem("menu_layers", "مدیریت لایه‌ها", "ترتیب، ضخامت، شیب و نمایش", Icons.Default.Layers, Color(0xFF2E7D32)) {
            onNavigate(Routes.LAYERS)
        },
        HomeMenuItem("menu_boreholes", "ثبت اطلاعات گمانه", "مختصات، لاگ حفاری و عیار", Icons.Default.VerticalAlignBottom, Color(0xFFEF6C00)) {
            onNavigate(Routes.BOREHOLES)
        },
        HomeMenuItem("menu_3d", "مشاهده مدل سه‌بعدی", "چرخش و زوم لایه‌ها و گمانه‌ها", Icons.Default.ViewInAr, Color(0xFF6A1B9A)) {
            onNavigate(Routes.VIEWER_3D)
        },
        HomeMenuItem("menu_export", "گزارش‌گیری و خروجی", "PDF, PNG, SVG, CSV, DXF", Icons.Default.PictureAsPdf, Color(0xFFC62828)) {
            onNavigate(Routes.EXPORT)
        },
        HomeMenuItem("menu_database", "بانک اطلاعات زمین‌شناسی", "سنگ‌ها، کانی‌ها، بافت و علائم", Icons.Default.Storage, Color(0xFF455A64)) {
            onNavigate(Routes.DATABASE)
        },
        HomeMenuItem("menu_calculators", "ابزارهای محاسباتی", "ضخامت واقعی، شیب ظاهری، حجم", Icons.Default.Calculate, Color(0xFF00838F)) {
            onNavigate(Routes.CALCULATORS)
        },
        HomeMenuItem("menu_clino", "شیب‌سنج و قطب‌نما", "اندازه‌گیری شیب و امتداد با گوشی", Icons.Default.Explore, Color(0xFFD84315)) {
            onNavigate(Routes.CLINO)
        },
        HomeMenuItem("menu_field_map", "نقشه ماهواره‌ای و ترسیم", "نقطه، خط، چندضلعی و ثبت ترک", Icons.Default.SatelliteAlt, Color(0xFF1B5E20)) {
            onNavigate(Routes.FIELD_MAP)
        },
        HomeMenuItem("menu_rock_id", "تشخیص نوع سنگ", "دوربین، پردازش آفلاین و راهنمای صحرایی", Icons.Default.CameraAlt, Color(0xFF00796B)) {
            onNavigate(Routes.ROCK_ID)
        },
        HomeMenuItem("menu_fault_id", "تشخیص نوع گسل", "دوربین، OpenCV آفلاین و راهنمای گسل", Icons.Default.FlashOn, Color(0xFFC62828)) {
            onNavigate(Routes.FAULT_ID)
        },
        HomeMenuItem("menu_road_routing", "طراحی مسیر راهسازی", "مسیر بهینه روی DEM، هوش مصنوعی و KML", Icons.Default.Route, Color(0xFF0277BD)) {
            onNavigate(Routes.ROAD_ROUTING)
        },
        HomeMenuItem("menu_mining_laws", "قوانین معدن", "اکتشاف، استخراج و فرآوری (با جستجو)", Icons.Default.Gavel, Color(0xFF4E342E)) {
            onNavigate(Routes.MINING_LAWS)
        },
        HomeMenuItem("menu_about", "درباره زمین‌لایه", "مشخصات نرم‌افزار و سازنده", Icons.Default.Info, Color(0xFF37474F)) {
            onNavigate(Routes.ABOUT)
        }
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("زمین‌لایه", fontWeight = FontWeight.Bold)
                        Text(
                            "نرم‌افزار تخصصی ترسیم و تحلیل زمین‌شناسی",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.88f)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { onNavigate(Routes.EDITOR) }
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_geo_hero_1797388837084),
                    contentDescription = "نمای مقطع زمین‌شناسی زمین‌لایه",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color(0xE6082E6E),
                                    Color(0xCC004D40),
                                    Color(0x73004D40)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        color = Color.White.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "پروژه فعال (آفلاین)",
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Column {
                        Text(
                            text = currentProject?.name ?: "در حال بارگذاری...",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "مقیاس 1:${currentProject?.scaleDenominator ?: 1000}  •  لایه: ${layers.size}  •  گمانه: ${boreholes.size}",
                            color = Color.White.copy(alpha = 0.92f),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val columns = (maxWidth / 165.dp).toInt().coerceIn(2, 4)
                val rows = remember(menuItems, columns) { menuItems.chunked(columns) }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowItems.forEach { item ->
                                Card(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(114.dp)
                                        .testTag(item.tag)
                                        .clickable { item.action() },
                                    shape = RoundedCornerShape(14.dp),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(item.color.copy(alpha = 0.12f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                item.icon,
                                                contentDescription = item.title,
                                                tint = item.color,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                        Column {
                                            Text(
                                                item.title,
                                                fontWeight = FontWeight.Bold,
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                item.subtitle,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                            repeat(columns - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    Spacer(Modifier.navigationBarsPadding())
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateProjectDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { n, r, d, s ->
                vm.createProject(n, r, d, s)
                showCreateDialog = false
                onNavigate(Routes.EDITOR)
            }
        )
    }
}

@Composable
fun CreateProjectDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String, String, Int) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var region by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var scale by remember { mutableStateOf("1000") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ایجاد پروژه زمین‌شناسی جدید") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("نام پروژه") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("project_name_input")
                )
                OutlinedTextField(
                    value = region,
                    onValueChange = { region = it },
                    label = { Text("نام منطقه / پهنه") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = scale,
                    onValueChange = { scale = it.filter(Char::isDigit) },
                    label = { Text("مخرج مقیاس (مثال: 1000)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("توضیحات فنی") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, region, desc, scale.toIntOrNull() ?: 1000) },
                modifier = Modifier.testTag("confirm_create_project")
            ) {
                Text("ایجاد و ورود به ترسیم")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("انصراف") }
        }
    )
}
