package com.example.ai

import android.graphics.Bitmap
import android.graphics.Color
import com.example.data.local.entity.GeoCatalogItemEntity
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class ImageVisionMetrics(
    val meanBrightness: Float,
    val meanSaturation: Float,
    val grainCoarseness: Float,
    val foliationAnisotropy: Float,
    val metallicLuster: Float,
    val colorHeterogeneity: Float,
    val warmRatio: Float,
    val greenRatio: Float
) {
    fun toPersianSummary(): String {
        val lightLabel = when {
            meanBrightness > 0.65f -> "روشن"
            meanBrightness < 0.34f -> "تیره"
            else -> "متوسط"
        }
        val grainLabel = when {
            grainCoarseness > 0.58f -> "درشت/زبری بالا"
            grainCoarseness < 0.30f -> "ریزدانه/یکنواخت"
            else -> "بافت متوسط"
        }
        val folLabel = when {
            foliationAnisotropy > 0.50f -> "جهت‌یافته/نواری"
            else -> "همگن/توده‌ای"
        }
        val lusterLabel = if (metallicLuster > 0.42f) " • جلای فلزی/براق" else ""
        return "روشنایی تصویر: $lightLabel (${(meanBrightness * 100).roundToInt()}٪) • دانه‌بندی: $grainLabel • ساختار: $folLabel$lusterLabel"
    }
}

object OfflineRockVisionAnalyzer {

    fun extractMetrics(bitmap: Bitmap): ImageVisionMetrics {
        val targetSize = 144
        val scaled = if (bitmap.width != targetSize || bitmap.height != targetSize) {
            Bitmap.createScaledBitmap(bitmap, targetSize, targetSize, true)
        } else {
            bitmap
        }

        val w = scaled.width.coerceAtLeast(3)
        val h = scaled.height.coerceAtLeast(3)
        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        if (scaled !== bitmap) {
            scaled.recycle()
        }

        // Analyze central 80% ROI to minimize hand/sky edge interference
        val xStart = (w * 0.10f).toInt().coerceAtLeast(1)
        val xEnd = (w * 0.90f).toInt().coerceAtMost(w - 2)
        val yStart = (h * 0.10f).toInt().coerceAtLeast(1)
        val yEnd = (h * 0.90f).toInt().coerceAtMost(h - 2)

        val luma = FloatArray(w * h)
        val hsv = FloatArray(3)

        var sumV = 0f
        var sumS = 0f
        var warmCount = 0
        var greenCount = 0
        var glintCount = 0
        var roiCount = 0
        val lumaBins = IntArray(8)
        val hueBins = IntArray(12)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = pixels[y * w + x]
                val r = Color.red(c) / 255f
                val g = Color.green(c) / 255f
                val b = Color.blue(c) / 255f
                val yVal = 0.299f * r + 0.587f * g + 0.114f * b
                luma[y * w + x] = yVal

                if (x in xStart..xEnd && y in yStart..yEnd) {
                    Color.colorToHSV(c, hsv)
                    val hue = hsv[0]
                    val sat = hsv[1]
                    val v = hsv[2]
                    sumV += v
                    sumS += sat
                    roiCount++

                    val vBin = (v * 7.99f).toInt().coerceIn(0, 7)
                    lumaBins[vBin]++
                    if (sat > 0.14f) {
                        val hBin = ((hue / 30f).toInt()).coerceIn(0, 11)
                        hueBins[hBin]++
                    }

                    if (sat > 0.18f && (hue <= 58f || hue >= 320f) && v > 0.22f) {
                        warmCount++
                    }
                    if (sat > 0.18f && hue in 75f..172f && v > 0.18f) {
                        greenCount++
                    }
                    if (v > 0.80f && sat < 0.45f) {
                        glintCount++
                    }
                }
            }
        }

        val countF = roiCount.coerceAtLeast(1).toFloat()
        val meanV = (sumV / countF).coerceIn(0f, 1f)
        val meanS = (sumS / countF).coerceIn(0f, 1f)

        // Sobel gradients & local texture energy
        var sumGx = 0f
        var sumGy = 0f
        var sumGradMag = 0f
        var sumLocalVariance = 0f
        var sharpPeakCount = 0

        for (y in yStart..yEnd) {
            for (x in xStart..xEnd) {
                val tl = luma[(y - 1) * w + (x - 1)]
                val tc = luma[(y - 1) * w + x]
                val tr = luma[(y - 1) * w + (x + 1)]
                val ml = luma[y * w + (x - 1)]
                val mc = luma[y * w + x]
                val mr = luma[y * w + (x + 1)]
                val bl = luma[(y + 1) * w + (x - 1)]
                val bc = luma[(y + 1) * w + x]
                val br = luma[(y + 1) * w + (x + 1)]

                val gx = -tl + tr - 2f * ml + 2f * mr - bl + br
                val gy = -tl - 2f * tc - tr + bl + 2f * bc + br
                val absGx = abs(gx)
                val absGy = abs(gy)
                val mag = sqrt(gx * gx + gy * gy)

                sumGx += absGx
                sumGy += absGy
                sumGradMag += mag

                val localMean = (tl + tc + tr + ml + mc + mr + bl + bc + br) / 9f
                val diff = mc - localMean
                sumLocalVariance += diff * diff
                if (diff > 0.14f && mc > 0.65f) {
                    sharpPeakCount++
                }
            }
        }

        val meanGrad = (sumGradMag / countF)
        val rmsContrast = sqrt(sumLocalVariance / countF)
        val grainCoarseness = ((meanGrad * 1.4f + rmsContrast * 3.2f)).coerceIn(0f, 1f)

        // Directional anisotropy between horizontal and vertical edge energies
        val directionalRatio = abs(sumGx - sumGy) / (sumGx + sumGy + 1e-4f)
        // Row vs column brightness band variance (detects horizontal/vertical banding)
        val rowMeans = FloatArray(yEnd - yStart + 1)
        val colMeans = FloatArray(xEnd - xStart + 1)
        for (y in yStart..yEnd) {
            var rSum = 0f
            for (x in xStart..xEnd) rSum += luma[y * w + x]
            rowMeans[y - yStart] = rSum / (xEnd - xStart + 1).coerceAtLeast(1)
        }
        for (x in xStart..xEnd) {
            var cSum = 0f
            for (y in yStart..yEnd) cSum += luma[y * w + x]
            colMeans[x - xStart] = cSum / (yEnd - yStart + 1).coerceAtLeast(1)
        }
        val rowStd = stdDev(rowMeans)
        val colStd = stdDev(colMeans)
        val bandAnisotropy = abs(rowStd - colStd) / (rowStd + colStd + 1e-4f)
        val foliationAnisotropy = ((directionalRatio * 1.35f + bandAnisotropy * 0.65f) * 0.7f)
            .coerceIn(0f, 1f)

        // Specular glint / metallic luster indicator
        val glintRatio = (glintCount / countF)
        val sharpRatio = (sharpPeakCount / countF)
        val metallicLuster = ((glintRatio * 1.8f + sharpRatio * 5.0f)).coerceIn(0f, 1f)

        // Color & brightness heterogeneity (normalized entropy across bins)
        val activeLumaBins = lumaBins.count { it > countF * 0.04f }
        val activeHueBins = hueBins.count { it > countF * 0.04f }
        val lumaSpread = ((activeLumaBins - 1).coerceAtLeast(0) / 6f).coerceIn(0f, 1f)
        val hueSpread = (activeHueBins / 5f).coerceIn(0f, 1f)
        val colorHeterogeneity = (lumaSpread * 0.55f + hueSpread * 0.25f + (rmsContrast * 2.5f).coerceIn(0f, 0.20f))
            .coerceIn(0f, 1f)

        return ImageVisionMetrics(
            meanBrightness = meanV,
            meanSaturation = meanS,
            grainCoarseness = grainCoarseness,
            foliationAnisotropy = foliationAnisotropy,
            metallicLuster = metallicLuster,
            colorHeterogeneity = colorHeterogeneity,
            warmRatio = (warmCount / countF).coerceIn(0f, 1f),
            greenRatio = (greenCount / countF).coerceIn(0f, 1f)
        )
    }

    fun analyzeOffline(
        bitmap: Bitmap?,
        fieldClues: RockFieldClues,
        fieldNotes: String,
        catalogItems: List<GeoCatalogItemEntity>
    ): RockAnalysisResult {
        val metrics = bitmap?.let { extractMetrics(it) }
        val profiles = OfflineRockKnowledgeBase.allProfilesWithCatalog(catalogItems)
        val notesLower = fieldNotes.trim().lowercase()

        data class ScoredCandidate(
            val profile: OfflineRockProfile,
            val score: Float,
            val reason: String
        )

        val scored = profiles.map { profile ->
            var score = 0f
            val reasons = mutableListOf<String>()

            if (metrics != null) {
                // 1) Visual computer-vision scoring (max 60 points)
                val brightDiff = abs(metrics.meanBrightness - profile.expectedBrightness)
                val brightScore = (1f - (brightDiff / profile.brightnessTolerance.coerceAtLeast(0.15f))).coerceIn(0f, 1f) * 18f

                val grainDiff = abs(metrics.grainCoarseness - profile.expectedGrainCoarseness)
                val grainScore = (1f - grainDiff * 1.4f).coerceIn(0f, 1f) * 12f

                val folDiff = abs(metrics.foliationAnisotropy - profile.expectedFoliation)
                val folScore = (1f - folDiff * 1.35f).coerceIn(0f, 1f) * 10f

                val hetDiff = abs(metrics.colorHeterogeneity - profile.expectedHeterogeneity)
                val hetScore = (1f - hetDiff * 1.3f).coerceIn(0f, 1f) * 8f

                val lusterDiff = abs(metrics.metallicLuster - profile.expectedMetallicLuster)
                val lusterScore = (1f - lusterDiff * 1.4f).coerceIn(0f, 1f) * 6f

                val warmScore = if (profile.expectedWarmth > 0.2f || metrics.warmRatio > 0.2f) {
                    (1f - abs(metrics.warmRatio - profile.expectedWarmth) * 1.3f).coerceIn(0f, 1f) * 3f
                } else 2f

                val greenScore = if (profile.expectedGreenness > 0.2f || metrics.greenRatio > 0.2f) {
                    (1f - abs(metrics.greenRatio - profile.expectedGreenness) * 1.3f).coerceIn(0f, 1f) * 3f
                } else 2f

                score += brightScore + grainScore + folScore + hetScore + lusterScore + warmScore + greenScore
                if (brightScore >= 12f) reasons += "همخوانی روشنایی و طیف رنگ"
                if (grainScore >= 8f) reasons += "تطابق دانه‌بندی تصویر"
                if (folScore >= 7f && profile.expectedFoliation > 0.5f) reasons += "وجود الگوی برگوارگی/نواربندی"
                if (lusterScore >= 4.5f && profile.expectedMetallicLuster > 0.4f) reasons += "درخشش و جلای سطحی"
            } else {
                score += 25f
            }

            // 2) Structured field clue scoring (high geological discriminative power)
            if (fieldClues.acidReaction != FieldAcidClue.UNKNOWN && profile.acidReaction != FieldAcidClue.UNKNOWN) {
                if (profile.acidReaction == fieldClues.acidReaction) {
                    score += 24f
                    reasons += "تطابق آزمایش اسید (${profile.acidLabel})"
                } else if (
                    (fieldClues.acidReaction == FieldAcidClue.STRONG_FIZZ && profile.acidReaction == FieldAcidClue.NO_REACTION) ||
                    (fieldClues.acidReaction == FieldAcidClue.NO_REACTION && profile.acidReaction == FieldAcidClue.STRONG_FIZZ)
                ) {
                    score -= 22f
                } else {
                    score -= 6f
                }
            }

            if (fieldClues.hardness != FieldHardnessClue.UNKNOWN && profile.hardnessBucket != FieldHardnessClue.UNKNOWN) {
                if (profile.hardnessBucket == fieldClues.hardness) {
                    score += 18f
                    reasons += "تطابق سختی (${profile.hardnessRangeLabel})"
                } else if (
                    (fieldClues.hardness == FieldHardnessClue.SOFT && profile.hardnessBucket == FieldHardnessClue.HARD) ||
                    (fieldClues.hardness == FieldHardnessClue.HARD && profile.hardnessBucket == FieldHardnessClue.SOFT)
                ) {
                    score -= 18f
                } else {
                    score -= 5f
                }
            }

            if (fieldClues.texture != FieldTextureClue.UNKNOWN) {
                if (fieldClues.texture in profile.textures) {
                    score += 14f
                    reasons += "تطابق بافت (${fieldClues.texture.titleFa})"
                } else if (profile.textures.isNotEmpty() && FieldTextureClue.UNKNOWN !in profile.textures) {
                    score -= 8f
                }
            }

            if (fieldClues.colorGroup != FieldColorGroup.AUTO) {
                if (fieldClues.colorGroup in profile.colorGroups) {
                    score += 10f
                    reasons += "تطابق رنگ صحرایی"
                } else {
                    score -= 7f
                }
            }

            // 3) Free-text field notes matching
            if (notesLower.isNotBlank()) {
                val matchedKeywords = profile.keywords.count { kw -> kw.isNotBlank() && notesLower.contains(kw) }
                if (matchedKeywords > 0) {
                    score += min(20f, matchedKeywords * 10f)
                    reasons += "تطابق با یادداشت صحرایی"
                }
            }

            ScoredCandidate(
                profile = profile,
                score = max(0f, score),
                reason = reasons.distinct().take(2).joinToString(" • ").ifBlank {
                    "شباهت عمومی به مشخصات ${profile.categoryFa}"
                }
            )
        }.sortedByDescending { it.score }

        val top = scored.first()
        val hasFieldTests = fieldClues.acidReaction != FieldAcidClue.UNKNOWN ||
            fieldClues.hardness != FieldHardnessClue.UNKNOWN ||
            fieldClues.texture != FieldTextureClue.UNKNOWN
        val maxPossible = when {
            metrics != null && fieldClues.hasAnyClue() -> 110f
            metrics != null -> 62f
            else -> 80f
        }
        val ceiling = if (hasFieldTests) 92 else 72
        fun toConfidence(rawScore: Float): Int =
            ((rawScore / maxPossible) * 90f).roundToInt().coerceIn(25, ceiling)

        val topConfidence = toConfidence(top.score)
        val alternatives = scored.drop(1).take(3).map { cand ->
            RockCandidateSummary(
                nameFa = cand.profile.nameFa,
                category = cand.profile.categoryFa,
                confidencePercent = min(topConfidence - 2, toConfidence(cand.score)).coerceIn(18, ceiling - 4),
                reason = cand.reason
            )
        }

        val summaryPrefix = metrics?.let {
            "${it.toPersianSummary()} (شاخص تصویری غیرقطعی؛ نیازمند آزمون سختی/اسید)"
        } ?: "غربالگری آفلاین بر پایه آزمایش‌ها و نشانه‌های صحرایی بدون نیاز به اینترنت"

        return RockAnalysisResult(
            rockNameFa = top.profile.nameFa,
            rockNameEn = top.profile.nameEn,
            category = top.profile.categoryFa,
            confidencePercent = topConfidence,
            textureAndGrain = "${top.profile.textureDescription} (سختی: ${top.profile.hardnessRangeLabel})",
            dominantMinerals = top.profile.minerals,
            colorHex = top.profile.colorHex,
            engineeringNotes = "${top.profile.fieldDiagnosticSigns}\n${top.profile.engineeringNotes}",
            fieldVerificationTips = "${top.profile.verificationTips} | واکنش با اسید: ${top.profile.acidLabel}",
            isOfflineResult = true,
            visionMetricsSummary = summaryPrefix,
            alternatives = alternatives
        )
    }

    private fun stdDev(values: FloatArray): Float {
        if (values.isEmpty()) return 0f
        val mean = values.average().toFloat()
        var acc = 0f
        for (v in values) {
            val d = v - mean
            acc += d * d
        }
        return sqrt(acc / values.size)
    }
}
