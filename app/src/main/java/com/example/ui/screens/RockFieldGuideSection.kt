package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ai.*
import com.example.data.local.entity.GeoCatalogItemEntity

@Composable
fun FieldCluesSelectorCard(
    clues: RockFieldClues,
    onCluesChange: (RockFieldClues) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clickable { expanded = !expanded }
                    .testTag("toggle_field_clues_card"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        Icons.Default.Science,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            "آزمایش‌ها و نشانه‌های صحرایی (تست اسید، سختی، بافت)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        val activeSummary = clues.toPromptSummary()
                        Text(
                            if (activeSummary.isBlank()) "اختیاری • انتخاب نشانه‌ها دقت تشخیص آفلاین و آنلاین را چند برابر می‌کند"
                            else activeSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (activeSummary.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "بستن نشانه‌ها" else "باز کردن نشانه‌ها"
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider()

                    ClueChipRow(
                        title = "۱. واکنش با اسید کلریدریک (HCl رقیق)",
                        items = FieldAcidClue.entries,
                        selected = clues.acidReaction,
                        labelOf = { it.titleFa },
                        onSelect = { onCluesChange(clues.copy(acidReaction = it)) }
                    )

                    ClueChipRow(
                        title = "۲. سختی صحرایی (مقیاس موس)",
                        items = FieldHardnessClue.entries,
                        selected = clues.hardness,
                        labelOf = { it.titleFa },
                        onSelect = { onCluesChange(clues.copy(hardness = it)) }
                    )

                    ClueChipRow(
                        title = "۳. بافت و ساختار قابل مشاهده",
                        items = FieldTextureClue.entries,
                        selected = clues.texture,
                        labelOf = { it.titleFa },
                        onSelect = { onCluesChange(clues.copy(texture = it)) }
                    )

                    ClueChipRow(
                        title = "۴. طیف رنگ غالب نمونه",
                        items = FieldColorGroup.entries,
                        selected = clues.colorGroup,
                        labelOf = { it.titleFa },
                        onSelect = { onCluesChange(clues.copy(colorGroup = it)) }
                    )

                    if (clues.hasAnyClue()) {
                        TextButton(
                            onClick = { onCluesChange(RockFieldClues()) },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("بازنشانی نشانه‌ها")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> ClueChipRow(
    title: String,
    items: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items.forEach { item ->
                FilterChip(
                    selected = item == selected,
                    onClick = { onSelect(item) },
                    label = { Text(labelOf(item), style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
    }
}

@Composable
fun RockFieldGuideSection(
    catalogItems: List<GeoCatalogItemEntity>,
    onApplyProfileToEditor: (OfflineRockProfile) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var colorFilter by remember { mutableStateOf(FieldColorGroup.AUTO) }
    var textureFilter by remember { mutableStateOf(FieldTextureClue.UNKNOWN) }
    var hardnessFilter by remember { mutableStateOf(FieldHardnessClue.UNKNOWN) }
    var acidFilter by remember { mutableStateOf(FieldAcidClue.UNKNOWN) }
    var expandedId by remember { mutableStateOf<String?>(null) }

    val filteredProfiles = remember(
        catalogItems,
        colorFilter,
        textureFilter,
        hardnessFilter,
        acidFilter,
        searchQuery
    ) {
        OfflineRockKnowledgeBase.filterGuideProfiles(
            catalogItems = catalogItems,
            colorFilter = colorFilter,
            textureFilter = textureFilter,
            hardnessFilter = hardnessFilter,
            acidFilter = acidFilter,
            query = searchQuery
        )
    }

    val hasFilters = colorFilter != FieldColorGroup.AUTO ||
        textureFilter != FieldTextureClue.UNKNOWN ||
        hardnessFilter != FieldHardnessClue.UNKNOWN ||
        acidFilter != FieldAcidClue.UNKNOWN ||
        searchQuery.isNotBlank()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Offline Field Key Intro Banner
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Default.WifiOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Column {
                    Text(
                        "کلید شناسایی صحرایی (۱۰۰٪ آفلاین)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        "در مناطق کوهستانی بدون اینترنت، با انتخاب رنگ، بافت، سختی و واکنش اسید HCl فوراً سنگ را پیدا کنید.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        // Interactive Filters Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("جستجوی نام سنگ، کانی یا نشانه") },
                    placeholder = { Text("مثلاً: آهک، پیریت، کوارتز، ورقه‌ای...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "پاک کردن جستجو")
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("guide_search_input")
                )

                ClueChipRow(
                    title = "فیلتر رنگ سنگ",
                    items = FieldColorGroup.entries,
                    selected = colorFilter,
                    labelOf = { if (it == FieldColorGroup.AUTO) "همه رنگ‌ها" else it.titleFa },
                    onSelect = { colorFilter = it }
                )

                ClueChipRow(
                    title = "فیلتر بافت",
                    items = FieldTextureClue.entries,
                    selected = textureFilter,
                    labelOf = { if (it == FieldTextureClue.UNKNOWN) "همه بافت‌ها" else it.titleFa },
                    onSelect = { textureFilter = it }
                )

                ClueChipRow(
                    title = "فیلتر سختی موس",
                    items = FieldHardnessClue.entries,
                    selected = hardnessFilter,
                    labelOf = { if (it == FieldHardnessClue.UNKNOWN) "همه سختی‌ها" else it.titleFa },
                    onSelect = { hardnessFilter = it }
                )

                ClueChipRow(
                    title = "فیلتر تست اسید HCl",
                    items = FieldAcidClue.entries,
                    selected = acidFilter,
                    labelOf = { if (it == FieldAcidClue.UNKNOWN) "همه حالات" else it.titleFa },
                    onSelect = { acidFilter = it }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${filteredProfiles.size} سنگ / کانی منطبق یافت شد",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (hasFilters) {
                        TextButton(onClick = {
                            searchQuery = ""
                            colorFilter = FieldColorGroup.AUTO
                            textureFilter = FieldTextureClue.UNKNOWN
                            hardnessFilter = FieldHardnessClue.UNKNOWN
                            acidFilter = FieldAcidClue.UNKNOWN
                        }) {
                            Icon(Icons.Default.FilterAltOff, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("پاک کردن فیلترها")
                        }
                    }
                }
            }
        }

        // Matching Rock Cards
        if (filteredProfiles.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(20.dp).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.SearchOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        "سنگی با ترکیب دقیق تمام این فیلترها یافت نشد",
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "یکی از فیلترها (مثلاً بافت یا رنگ) را به «همه» برگردانید یا از دوربین در تب «تشخیص با تصویر» استفاده کنید.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            filteredProfiles.forEach { profile ->
                val isExpanded = expandedId == profile.id
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("guide_rock_card_${profile.id}"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color(profile.colorHex).copy(alpha = 0.55f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandedId = if (isExpanded) null else profile.id }
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(Color(profile.colorHex))
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${profile.nameFa} (${profile.nameEn})",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "${profile.categoryFa} • سختی: ${profile.hardnessRangeLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            AssistChip(
                                onClick = { expandedId = if (isExpanded) null else profile.id },
                                label = { Text(profile.symbolCode) }
                            )
                        }

                        Text(
                            profile.fieldDiagnosticSigns,
                            style = MaterialTheme.typography.bodySmall
                        )

                        AnimatedVisibility(visible = isExpanded) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                HorizontalDivider()
                                Text(
                                    "بافت و ظاهر: ${profile.textureDescription}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    "واکنش با اسید HCl: ${profile.acidLabel}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (profile.minerals.isNotEmpty()) {
                                    Text(
                                        "کانی‌های شاخص: ${profile.minerals.joinToString("، ")}",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                Text(
                                    "نکته مهندسی: ${profile.engineeringNotes}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        "تست کلیدی صحرا: ${profile.verificationTips}",
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                                Button(
                                    onClick = { onApplyProfileToEditor(profile) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("انتخاب ${profile.nameFa} در ویرایشگر مقطع")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quick Reference Field Test Cheat-Sheet
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        "مرجع سریع آزمایش‌های صحرایی (بدون ابزار آزمایشگاهی)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                HorizontalDivider()
                Text(
                    "• مقیاس سختی سریع: ناخن انگشت ≈ ۲.۵ | سکه مسی ≈ ۳.۵ | تیغه چاقو / شیشه ≈ ۵.۵ | کوارتز ≈ ۷",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "• تشخیص آهک، مرمر و دولومیت: سنگ آهک و مرمر با یک قطره اسید HCl سرد فوراً می‌جوشند؛ دولومیت فقط وقتی با چاقو پودر شود می‌جوشد.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "• تفکیک آذرین، رسوبی و دگرگونی: آذرین (بلورهای درهم‌قفل‌شده تصادفی یا خمیره متراکم)، رسوبی (لایه‌بندی، دانه‌های گرد آواری یا فسیل)، دگرگونی (برگوارگی، نواربندی گنیسی و درخشش میکا).",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "• تفکیک پیریت و کالکوپیریت از طلا: پیریت سخت است (با چاقو خط نمی‌افتد)؛ کالکوپیریت برنجی تیره و خط‌پذیر با چاقو است؛ هر دو اثر خط سیاه/سبز تیره دارند.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
