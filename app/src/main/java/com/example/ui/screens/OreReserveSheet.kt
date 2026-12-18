package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.calc.BlockGridResolution
import com.example.domain.calc.OreReserveEstimate
import com.example.domain.calc.ReserveEstimationMethod
import com.example.domain.model.BoreholeData
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OreReserveBottomSheet(
    boreholes: List<BoreholeData>,
    availableElements: List<String>,
    selectedElement: String,
    onSelectElement: (String) -> Unit,
    method: ReserveEstimationMethod,
    onSelectMethod: (ReserveEstimationMethod) -> Unit,
    gridResolution: BlockGridResolution,
    onSelectGridResolution: (BlockGridResolution) -> Unit,
    cutoffText: String,
    onCutoffChange: (String) -> Unit,
    sgText: String,
    onSgChange: (String) -> Unit,
    bufferText: String,
    onBufferChange: (String) -> Unit,
    showOreBody: Boolean,
    onToggleShowOreBody: (Boolean) -> Unit,
    estimate: OreReserveEstimate?,
    onOpenBoreholes: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Calculate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        "برآورد اولیه ذخیره ماده معدنی (۳بعدی)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                TextButton(onClick = onOpenBoreholes, modifier = Modifier.testTag("reserve_open_boreholes_button")) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("گمانه‌ها (${boreholes.size})")
                }
            }

            if (boreholes.isEmpty() || availableElements.isEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "داده عیار (Assay) در گمانه‌ها ثبت نشده است",
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "برای محاسبه حجم، تناژ و بازه عدم قطعیت ذخیره، حداقل چند گمانه به همراه نمونه عیار در بخش «ثبت اطلاعات گمانه» وارد کنید.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = {
                            onDismiss()
                            onOpenBoreholes()
                        }) {
                            Text("ثبت گمانه و عیار")
                        }
                    }
                }
                return@Column
            }

            // Target Element Selector
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("عنصر / ماده معدنی هدف", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    availableElements.forEach { elem ->
                        FilterChip(
                            selected = elem == selectedElement,
                            onClick = { onSelectElement(elem) },
                            label = { Text(elem) }
                        )
                    }
                }
            }

            // Estimation Method Selector
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("روش درون‌یابی / تخمین", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ReserveEstimationMethod.entries.forEach { m ->
                        FilterChip(
                            selected = m == method,
                            onClick = { onSelectMethod(m) },
                            label = { Text(m.titleFa, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("reserve_method_${m.name}")
                        )
                    }
                }
            }

            // Block Model Grid Resolution Selector
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("تفکیک‌پذیری شبکه بلوکی سه‌بعدی", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BlockGridResolution.entries.forEach { res ->
                        FilterChip(
                            selected = res == gridResolution,
                            onClick = { onSelectGridResolution(res) },
                            label = { Text(res.titleFa, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("reserve_grid_${res.name}")
                        )
                    }
                }
            }

            // Numeric Parameters
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = cutoffText,
                    onValueChange = onCutoffChange,
                    label = { Text("عیار حد (Cutoff)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f).testTag("reserve_cutoff_input")
                )
                OutlinedTextField(
                    value = sgText,
                    onValueChange = onSgChange,
                    label = { Text("چگالی (t/m³)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f).testTag("reserve_sg_input")
                )
                OutlinedTextField(
                    value = bufferText,
                    onValueChange = onBufferChange,
                    label = { Text("شعاع نفوذ (m)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f).testTag("reserve_buffer_input")
                )
            }

            if (estimate != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "نمایش توده کانسنگ در مدل ۳بعدی",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "${estimate.oreBlockCount} از ${estimate.totalGridBlocks} بلوک بالای عیار حد",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = showOreBody,
                            onCheckedChange = onToggleShowOreBody,
                            modifier = Modifier.testTag("reserve_show_orebody_switch")
                        )
                    }
                }

                // QA/QC & Data Scarcity Warnings
                if (estimate.qaWarnings.isNotEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("reserve_qa_warnings_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    "هشدارهای کیفیت داده و تراکم حفاری (${estimate.qaWarnings.size})",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            estimate.qaWarnings.forEach { warn ->
                                Text(
                                    "• $warn",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }

                // KPI Cards + Uncertainty Range
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("reserve_summary_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = estimate.screeningStatusLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ReserveKpiTile(
                                title = "تناژ برآوردی کانسنگ",
                                value = formatTonnage(estimate.oreTonnageTonnes),
                                subValue = "بازه: ${formatTonnage(estimate.tonnageLowerBound)} تا ${formatTonnage(estimate.tonnageUpperBound)}",
                                accent = Color(0xFF0D47A1),
                                modifier = Modifier.weight(1f)
                            )
                            ReserveKpiTile(
                                title = "عیار برآوردی (±عدم قطعیت)",
                                value = "${"%.3f".format(Locale.US, estimate.meanGrade)} ${estimate.unitLabel}",
                                subValue = "بازه: ${"%.2f".format(Locale.US, estimate.gradeLowerBound)}..${"%.2f".format(Locale.US, estimate.gradeUpperBound)} (±${"%.0f".format(Locale.US, estimate.uncertaintyPercent)}%)",
                                accent = Color(0xFFBF360C),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ReserveKpiTile(
                                title = "ماده معدنی قابل محاسبه",
                                value = "${"%,.1f".format(Locale.US, estimate.containedMetalAmount)} ${estimate.containedMetalUnit}",
                                subValue = "بدون اعمال ضریب بازیابی کارخانه",
                                accent = Color(0xFF1B5E20),
                                modifier = Modifier.weight(1f)
                            )
                            ReserveKpiTile(
                                title = "حجم کانسنگ",
                                value = "${"%,.0f".format(Locale.US, estimate.oreVolumeCubicM)} m³",
                                subValue = "نسبت باطله (W:O): ${"%.2f".format(Locale.US, estimate.strippingRatio)}",
                                accent = Color(0xFF4A148C),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        HorizontalDivider()

                        Text(
                            "فاصله و تراکم گمانه‌ها:",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "• کمینه فاصله گمانه‌ها: ${"%.1f".format(Locale.US, estimate.minBoreholeSpacingM)}m  |  " +
                                "میانگین نزدیک‌ترین همسایه: ${"%.1f".format(Locale.US, estimate.avgNearestSpacingM)}m\n" +
                                "• بیشینه گستره (Span): ${"%.1f".format(Locale.US, estimate.maxCollarSpanM)}m  |  " +
                                "تراکم شبکه: ${"%.2f".format(Locale.US, estimate.boreholeDensityPerHa)} گمانه/هکتار",
                            style = MaterialTheme.typography.bodySmall
                        )

                        Text(
                            "فرضیات و روش تخمین:",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            estimate.assumptionsSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Text(
                            "مساحت پهنه نفوذ: ${"%,.0f".format(Locale.US, estimate.influenceAreaSqM)} m² • " +
                                "ضخامت میانگین کانی‌دار: ${"%.1f".format(Locale.US, estimate.avgOreThicknessM)} m • " +
                                "بیشینه عیار: ${"%.3f".format(Locale.US, estimate.maxGrade)} ${estimate.unitLabel}",
                            style = MaterialTheme.typography.bodySmall
                        )

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = estimate.engineeringDisclaimer,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }

                // Per-Borehole Breakdown
                Text(
                    "خلاصه برش ماده معدنی در هر گمانه",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                estimate.boreholeIntercepts.forEach { bh ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(bh.boreholeCode, fontWeight = FontWeight.Bold)
                                Text(
                                    "تعداد نمونه: ${bh.sampleCount} | ضخامت بالای حد: ${"%.1f".format(Locale.US, bh.oreThicknessM)} m",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                if (bh.oreThicknessM > 0.0)
                                    "عیار: ${"%.2f".format(Locale.US, bh.weightedMeanGrade)} ${estimate.unitLabel}"
                                else "زیر عیار حد",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (bh.oreThicknessM > 0.0) MaterialTheme.colorScheme.primary else Color.Gray
                            )
                        }
                    }
                }

                // Share Report Button
                Button(
                    onClick = {
                        val report = buildReserveShareReport(estimate)
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "گزارش برآورد اولیه ذخیره ${estimate.elementName}")
                            putExtra(Intent.EXTRA_TEXT, report)
                        }
                        runCatching {
                            context.startActivity(Intent.createChooser(intent, "اشتراک‌گذاری گزارش ذخیره"))
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("reserve_share_button")
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("اشتراک‌گذاری گزارش مهندسی ذخیره")
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ReserveKpiTile(
    title: String,
    value: String,
    subValue: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(accent.copy(alpha = 0.09f), RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(title, style = MaterialTheme.typography.labelSmall, color = accent)
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = accent)
        Text(subValue, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

internal fun formatTonnage(tonnes: Double): String {
    return if (tonnes >= 1_000_000.0) {
        "${"%.2f".format(Locale.US, tonnes / 1_000_000.0)} میلیون تن"
    } else if (tonnes >= 1_000.0) {
        "${"%.1f".format(Locale.US, tonnes / 1_000.0)} هزار تن"
    } else {
        "${"%.0f".format(Locale.US, tonnes)} تن"
    }
}

private fun buildReserveShareReport(est: OreReserveEstimate): String = buildString {
    appendLine("گزارش برآورد اولیه ذخیره ماده معدنی (زمین‌لایه)")
    appendLine("وضعیت اعتبار: ${est.screeningStatusLabel}")
    appendLine("عنصر هدف: ${est.elementName}")
    appendLine("فرضیات و روش: ${est.assumptionsSummary}")
    appendLine("تعداد گمانه‌ها: ${est.boreholeCount} (دارای کانی‌سازی بالای حد: ${est.mineralizedBoreholeCount})")
    appendLine("فاصله گمانه‌ها (کمینه / میانگین نزدیک‌ترین): ${"%.1f".format(Locale.US, est.minBoreholeSpacingM)}m / ${"%.1f".format(Locale.US, est.avgNearestSpacingM)}m | تراکم: ${"%.2f".format(Locale.US, est.boreholeDensityPerHa)} گمانه/هکتار")
    appendLine("عیار حد: ${est.cutoffGrade} ${est.unitLabel} | چگالی: ${est.specificGravity} t/m³")
    appendLine("حجم کانسنگ: ${"%,.0f".format(Locale.US, est.oreVolumeCubicM)} m³")
    appendLine("تناژ برآوردی: ${formatTonnage(est.oreTonnageTonnes)} (بازه عدم قطعیت ±${"%.0f".format(Locale.US, est.uncertaintyPercent)}%: ${formatTonnage(est.tonnageLowerBound)} تا ${formatTonnage(est.tonnageUpperBound)})")
    appendLine("عیار میانگین وزنی: ${"%.3f".format(Locale.US, est.meanGrade)} ${est.unitLabel} (بازه: ${"%.2f".format(Locale.US, est.gradeLowerBound)} تا ${"%.2f".format(Locale.US, est.gradeUpperBound)})")
    appendLine("ماده معدنی قابل محاسبه: ${"%,.1f".format(Locale.US, est.containedMetalAmount)} ${est.containedMetalUnit}")
    appendLine("نسبت باطله‌برداری (W:O): ${"%.2f".format(Locale.US, est.strippingRatio)}")
    if (est.qaWarnings.isNotEmpty()) {
        appendLine("هشدارهای QA/QC و کمبود داده:")
        est.qaWarnings.forEach { appendLine("  - $it") }
    }
    appendLine("---")
    est.boreholeIntercepts.forEach {
        appendLine("${it.boreholeCode}: ضخامت ${"%.1f".format(Locale.US, it.oreThicknessM)}m | عیار میانگین ${"%.2f".format(Locale.US, it.weightedMeanGrade)} ${est.unitLabel}")
    }
    appendLine("---")
    appendLine(est.engineeringDisclaimer)
}
