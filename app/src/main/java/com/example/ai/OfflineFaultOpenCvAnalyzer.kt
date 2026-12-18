package com.example.ai

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.example.domain.model.StructureKind
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.*

enum class FaultClassificationType(
    val titleFa: String,
    val titleEn: String,
    val regimeFa: String,
    val colorHex: Long,
    val structureKind: StructureKind
) {
    NORMAL(
        titleFa = "گسل عادی",
        titleEn = "Normal Fault",
        regimeFa = "رژیم تکتونیکی کششی (Extensional)",
        colorHex = 0xFFD32F2F,
        structureKind = StructureKind.NORMAL_FAULT
    ),
    REVERSE(
        titleFa = "گسل معکوس",
        titleEn = "Reverse Fault",
        regimeFa = "رژیم تکتونیکی فشاری (Compressional)",
        colorHex = 0xFFE65100,
        structureKind = StructureKind.REVERSE_FAULT
    ),
    THRUST(
        titleFa = "گسل راندگی (تراست)",
        titleEn = "Thrust Fault",
        regimeFa = "رژیم فشاری کم‌شیب (Low-Angle Compressional)",
        colorHex = 0xFFAD1457,
        structureKind = StructureKind.REVERSE_FAULT
    ),
    STRIKE_SLIP(
        titleFa = "گسل امتدادلغز",
        titleEn = "Strike-Slip Fault",
        regimeFa = "رژیم برشی افقی (Transcurrent / Shear)",
        colorHex = 0xFF6A1B9A,
        structureKind = StructureKind.STRIKE_SLIP_FAULT
    ),
    FRACTURE_ZONE(
        titleFa = "زون گسله و خردشدگی (برش گسلی)",
        titleEn = "Fault Breccia / Shear Zone",
        regimeFa = "زون برشی و شکستگی متراکم",
        colorHex = 0xFF5D4037,
        structureKind = StructureKind.NORMAL_FAULT
    )
}

enum class FaultWallMotionClue(val titleFa: String) {
    UNKNOWN("خودکار از تصویر"),
    HANGING_DOWN("فرادیواره به پایین لغزیده (کششی)"),
    HANGING_UP("فرادیواره به بالا رانده شده (فشاری)"),
    HORIZONTAL_SLIP("جابه‌جایی افقی / جانبی لایه‌ها")
}

enum class FaultDipClue(val titleFa: String) {
    UNKNOWN("خودکار از تصویر"),
    LOW_ANGLE("کم‌شیب (< ۴۵ درجه)"),
    MODERATE_STEEP("شیب متوسط تا تند (۴۵ تا ۷۵ درجه)"),
    NEAR_VERTICAL("تقریباً قائم (> ۷۵ درجه)")
}

enum class FaultSurfaceClue(val titleFa: String) {
    UNKNOWN("نامشخص"),
    DIP_SLIP_SLICKENSIDE("خش‌لغز مایل / شیب‌لغز روی آینه گسل"),
    HORIZONTAL_SLICKENSIDE("خش‌لغز افقی روی دیواره گسل"),
    BRECCIA_GOUGE("برش گسلی، گوج رسی یا خردشدگی شدید")
}

data class FaultFieldClues(
    val wallMotion: FaultWallMotionClue = FaultWallMotionClue.UNKNOWN,
    val dipAngle: FaultDipClue = FaultDipClue.UNKNOWN,
    val surfaceFeature: FaultSurfaceClue = FaultSurfaceClue.UNKNOWN
) {
    fun hasAnyClue(): Boolean =
        wallMotion != FaultWallMotionClue.UNKNOWN ||
            dipAngle != FaultDipClue.UNKNOWN ||
            surfaceFeature != FaultSurfaceClue.UNKNOWN

    fun toPromptSummary(): String = buildList {
        if (wallMotion != FaultWallMotionClue.UNKNOWN) add("حرکت نسبی دیواره: ${wallMotion.titleFa}")
        if (dipAngle != FaultDipClue.UNKNOWN) add("شیب سطح گسل: ${dipAngle.titleFa}")
        if (surfaceFeature != FaultSurfaceClue.UNKNOWN) add("ساختار سطح گسل: ${surfaceFeature.titleFa}")
    }.joinToString(" | ")
}

data class FaultCandidateSummary(
    val nameFa: String,
    val confidencePercent: Int,
    val reason: String
)

data class FaultVisionMetrics(
    val engineLabel: String,
    val usedNativeOpenCv: Boolean,
    val detectedFaultDipDeg: Float,
    val detectedBeddingAngleDeg: Float,
    val hangingWallUpProbability: Float, // > 0.5 means hanging wall shifted UP, < 0.5 means DOWN
    val fractureDensity: Float,
    val edgeLineCount: Int
) {
    fun toPersianSummary(): String {
        val shiftText = when {
            hangingWallUpProbability >= 0.58f -> "الگوی جابه‌جایی فرادیواره رو به بالا"
            hangingWallUpProbability <= 0.42f -> "الگوی جابه‌جایی فرادیواره رو به پایین"
            else -> "تغییر تراز ملایم / برش جانبی"
        }
        val densityText = when {
            fractureDensity > 0.24f -> "خردشدگی بالا"
            fractureDensity > 0.12f -> "خردشدگی متوسط"
            else -> "خطواره واضح"
        }
        return "$engineLabel • شیب تخمینی صفحه گسل: ${"%.0f".format(detectedFaultDipDeg)}° • خطوط تشخیص‌داده‌شده: $edgeLineCount • $densityText • $shiftText"
    }
}

data class FaultAnalysisResult(
    val faultType: FaultClassificationType,
    val faultNameFa: String,
    val faultNameEn: String,
    val tectonicRegimeFa: String,
    val confidencePercent: Int,
    val measuredDipDeg: Float,
    val displacementSummary: String,
    val visualEvidenceSummary: String,
    val engineeringHazards: String,
    val fieldVerificationTips: String,
    val colorHex: Long,
    val structureKind: StructureKind,
    val isOfflineResult: Boolean = true,
    val overlayBitmap: Bitmap? = null,
    val alternatives: List<FaultCandidateSummary> = emptyList()
)

sealed interface FaultAnalysisUiState {
    data object Idle : FaultAnalysisUiState
    data object Loading : FaultAnalysisUiState
    data class Success(val result: FaultAnalysisResult) : FaultAnalysisUiState
    data class Error(val message: String) : FaultAnalysisUiState
}

object OfflineFaultOpenCvAnalyzer {

    private val openCvAvailable: Boolean by lazy {
        runCatching { OpenCVLoader.initLocal() }.getOrDefault(false)
    }

    private data class LineSeg(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float
    ) {
        val length: Float get() = hypot(x2 - x1, y2 - y1)
        // Angle from horizontal in [0..90] degrees (0 = horizontal bedding, 90 = vertical fault)
        val dipFromHorizontalDeg: Float
            get() {
                val dx = abs(x2 - x1)
                val dy = abs(y2 - y1)
                return Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
            }
        // Signed slope dx/dy: positive if leaning right-down or left-down
        val signedSlopeAngleDeg: Float
            get() {
                var ang = Math.toDegrees(atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())).toFloat()
                if (ang > 90f) ang -= 180f
                if (ang < -90f) ang += 180f
                return ang
            }
    }

    fun analyzeOffline(
        bitmap: Bitmap?,
        fieldClues: FaultFieldClues,
        fieldNotes: String
    ): FaultAnalysisResult {
        var overlayBmp: Bitmap? = null
        val metrics: FaultVisionMetrics? = if (bitmap != null) {
            if (openCvAvailable) {
                runCatching {
                    val (m, ov) = analyzeWithNativeOpenCv(bitmap)
                    overlayBmp = ov
                    m
                }.getOrElse {
                    val (m, ov) = analyzeWithKotlinFallback(bitmap)
                    overlayBmp = ov
                    m
                }
            } else {
                val (m, ov) = analyzeWithKotlinFallback(bitmap)
                overlayBmp = ov
                m
            }
        } else {
            null
        }

        val scores = mutableMapOf(
            FaultClassificationType.NORMAL to 15f,
            FaultClassificationType.REVERSE to 15f,
            FaultClassificationType.THRUST to 12f,
            FaultClassificationType.STRIKE_SLIP to 12f,
            FaultClassificationType.FRACTURE_ZONE to 10f
        )
        val reasons = mutableMapOf<FaultClassificationType, MutableList<String>>().apply {
            FaultClassificationType.entries.forEach { put(it, mutableListOf()) }
        }

        // 1) Visual OpenCV scoring
        if (metrics != null) {
            val dip = metrics.detectedFaultDipDeg
            val hwUp = metrics.hangingWallUpProbability
            val frac = metrics.fractureDensity

            when {
                dip < 42f -> {
                    scores[FaultClassificationType.THRUST] = scores[FaultClassificationType.THRUST]!! + 32f
                    reasons[FaultClassificationType.THRUST]!! += "شیب کم خطواره گسل (${dip.roundToInt()}° < 45°)"
                    scores[FaultClassificationType.REVERSE] = scores[FaultClassificationType.REVERSE]!! + 14f
                }
                dip in 42f..74f -> {
                    scores[FaultClassificationType.NORMAL] = scores[FaultClassificationType.NORMAL]!! + 22f
                    scores[FaultClassificationType.REVERSE] = scores[FaultClassificationType.REVERSE]!! + 22f
                    reasons[FaultClassificationType.NORMAL]!! += "شیب متوسط-تند صفحه گسل (${dip.roundToInt()}°)"
                    reasons[FaultClassificationType.REVERSE]!! += "شیب متوسط-تند صفحه گسل (${dip.roundToInt()}°)"
                }
                else -> {
                    scores[FaultClassificationType.STRIKE_SLIP] = scores[FaultClassificationType.STRIKE_SLIP]!! + 28f
                    scores[FaultClassificationType.NORMAL] = scores[FaultClassificationType.NORMAL]!! + 12f
                    reasons[FaultClassificationType.STRIKE_SLIP]!! += "شیب نزدیک به قائم خطواره (${dip.roundToInt()}°)"
                }
            }

            if (hwUp <= 0.42f) {
                scores[FaultClassificationType.NORMAL] = scores[FaultClassificationType.NORMAL]!! + 26f
                reasons[FaultClassificationType.NORMAL]!! += "نشانه پایین‌رفتگی لایه در سمت فرادیواره"
            } else if (hwUp >= 0.58f) {
                scores[FaultClassificationType.REVERSE] = scores[FaultClassificationType.REVERSE]!! + 24f
                scores[FaultClassificationType.THRUST] = scores[FaultClassificationType.THRUST]!! + 20f
                reasons[FaultClassificationType.REVERSE]!! += "نشانه بالاراندگی لایه در سمت فرادیواره"
                reasons[FaultClassificationType.THRUST]!! += "نشانه بالاراندگی لایه روی سطح کم‌شیب"
            } else {
                scores[FaultClassificationType.STRIKE_SLIP] = scores[FaultClassificationType.STRIKE_SLIP]!! + 14f
                reasons[FaultClassificationType.STRIKE_SLIP]!! += "عدم اختلاف ارتفاع عمودی چشمگیر دو طرف شکستگی"
            }

            if (frac > 0.24f) {
                scores[FaultClassificationType.FRACTURE_ZONE] = scores[FaultClassificationType.FRACTURE_ZONE]!! + 28f
                reasons[FaultClassificationType.FRACTURE_ZONE]!! += "تراکم بالای خردشدگی و درزه‌های حاشیه گسل"
            }
        }

        // 2) Structured field clue scoring
        when (fieldClues.wallMotion) {
            FaultWallMotionClue.HANGING_DOWN -> {
                scores[FaultClassificationType.NORMAL] = scores[FaultClassificationType.NORMAL]!! + 38f
                reasons[FaultClassificationType.NORMAL]!! += "مشاهده مستقیم پایین‌رفتگی فرادیواره"
                scores[FaultClassificationType.REVERSE] = scores[FaultClassificationType.REVERSE]!! - 20f
                scores[FaultClassificationType.THRUST] = scores[FaultClassificationType.THRUST]!! - 20f
            }
            FaultWallMotionClue.HANGING_UP -> {
                scores[FaultClassificationType.REVERSE] = scores[FaultClassificationType.REVERSE]!! + 34f
                scores[FaultClassificationType.THRUST] = scores[FaultClassificationType.THRUST]!! + 30f
                reasons[FaultClassificationType.REVERSE]!! += "مشاهده مستقیم راندگی فرادیواره به بالا"
                reasons[FaultClassificationType.THRUST]!! += "مشاهده مستقیم راندگی فرادیواره به بالا"
                scores[FaultClassificationType.NORMAL] = scores[FaultClassificationType.NORMAL]!! - 20f
            }
            FaultWallMotionClue.HORIZONTAL_SLIP -> {
                scores[FaultClassificationType.STRIKE_SLIP] = scores[FaultClassificationType.STRIKE_SLIP]!! + 40f
                reasons[FaultClassificationType.STRIKE_SLIP]!! += "جابه‌جایی افقی لایه یا نشانگر"
            }
            FaultWallMotionClue.UNKNOWN -> Unit
        }

        when (fieldClues.dipAngle) {
            FaultDipClue.LOW_ANGLE -> {
                scores[FaultClassificationType.THRUST] = scores[FaultClassificationType.THRUST]!! + 30f
                reasons[FaultClassificationType.THRUST]!! += "شیب سطح گسل کمتر از ۴۵ درجه"
            }
            FaultDipClue.MODERATE_STEEP -> {
                scores[FaultClassificationType.NORMAL] = scores[FaultClassificationType.NORMAL]!! + 16f
                scores[FaultClassificationType.REVERSE] = scores[FaultClassificationType.REVERSE]!! + 16f
            }
            FaultDipClue.NEAR_VERTICAL -> {
                scores[FaultClassificationType.STRIKE_SLIP] = scores[FaultClassificationType.STRIKE_SLIP]!! + 25f
                reasons[FaultClassificationType.STRIKE_SLIP]!! += "صفحه گسل قائم تا پرشیب"
            }
            FaultDipClue.UNKNOWN -> Unit
        }

        when (fieldClues.surfaceFeature) {
            FaultSurfaceClue.DIP_SLIP_SLICKENSIDE -> {
                scores[FaultClassificationType.NORMAL] = scores[FaultClassificationType.NORMAL]!! + 14f
                scores[FaultClassificationType.REVERSE] = scores[FaultClassificationType.REVERSE]!! + 14f
            }
            FaultSurfaceClue.HORIZONTAL_SLICKENSIDE -> {
                scores[FaultClassificationType.STRIKE_SLIP] = scores[FaultClassificationType.STRIKE_SLIP]!! + 26f
                reasons[FaultSurfaceClue.HORIZONTAL_SLICKENSIDE.let { FaultClassificationType.STRIKE_SLIP }]!! += "خش‌لغز افقی روی آینه گسل"
            }
            FaultSurfaceClue.BRECCIA_GOUGE -> {
                scores[FaultClassificationType.FRACTURE_ZONE] = scores[FaultClassificationType.FRACTURE_ZONE]!! + 26f
                reasons[FaultClassificationType.FRACTURE_ZONE]!! += "وجود برش گسلی و گوج رسی"
            }
            FaultSurfaceClue.UNKNOWN -> Unit
        }

        // 3) Free-text keywords
        val notesLower = fieldNotes.trim().lowercase()
        if (notesLower.isNotBlank()) {
            if ("عادی" in notesLower || "کشش" in notesLower || "normal" in notesLower) {
                scores[FaultClassificationType.NORMAL] = scores[FaultClassificationType.NORMAL]!! + 25f
            }
            if ("معکوس" in notesLower || "فشار" in notesLower || "reverse" in notesLower) {
                scores[FaultClassificationType.REVERSE] = scores[FaultClassificationType.REVERSE]!! + 25f
            }
            if ("راندگی" in notesLower || "تراست" in notesLower || "thrust" in notesLower) {
                scores[FaultClassificationType.THRUST] = scores[FaultClassificationType.THRUST]!! + 28f
            }
            if ("امتداد" in notesLower || "افقی" in notesLower || "راست‌گرد" in notesLower || "چپ‌گرد" in notesLower || "strike" in notesLower) {
                scores[FaultClassificationType.STRIKE_SLIP] = scores[FaultClassificationType.STRIKE_SLIP]!! + 28f
            }
            if ("برش" in notesLower || "خرد" in notesLower || "گوج" in notesLower || "breccia" in notesLower) {
                scores[FaultClassificationType.FRACTURE_ZONE] = scores[FaultClassificationType.FRACTURE_ZONE]!! + 25f
            }
        }

        val ranked = scores.entries
            .map { (type, raw) -> type to max(5f, raw) }
            .sortedByDescending { it.second }

        val bestType = ranked.first().first
        val bestScore = ranked.first().second
        val maxTheoretical = if (metrics != null && fieldClues.hasAnyClue()) 115f else 85f
        val bestConf = ((bestScore / maxTheoretical) * 95f).roundToInt().coerceIn(38, 96)

        val alternatives = ranked.drop(1).take(3).map { (t, sc) ->
            FaultCandidateSummary(
                nameFa = t.titleFa,
                confidencePercent = min(bestConf - 3, ((sc / maxTheoretical) * 95f).roundToInt()).coerceIn(22, 89),
                reason = reasons[t]?.firstOrNull() ?: t.regimeFa
            )
        }

        val resolvedDip = when {
            metrics != null -> metrics.detectedFaultDipDeg
            fieldClues.dipAngle == FaultDipClue.LOW_ANGLE -> 28f
            fieldClues.dipAngle == FaultDipClue.NEAR_VERTICAL -> 84f
            bestType == FaultClassificationType.THRUST -> 28f
            bestType == FaultClassificationType.STRIKE_SLIP -> 85f
            bestType == FaultClassificationType.NORMAL -> 62f
            else -> 55f
        }

        val (displacementText, hazardsText, tipsText) = faultGuideDetails(bestType)

        return FaultAnalysisResult(
            faultType = bestType,
            faultNameFa = bestType.titleFa,
            faultNameEn = bestType.titleEn,
            tectonicRegimeFa = bestType.regimeFa,
            confidencePercent = bestConf,
            measuredDipDeg = resolvedDip,
            displacementSummary = displacementText,
            visualEvidenceSummary = metrics?.toPersianSummary()
                ?: "تحلیل ساختاری بر اساس مشاهدات و نشانه‌های صحرایی گسل",
            engineeringHazards = hazardsText,
            fieldVerificationTips = tipsText,
            colorHex = bestType.colorHex,
            structureKind = bestType.structureKind,
            isOfflineResult = true,
            overlayBitmap = overlayBmp,
            alternatives = alternatives
        )
    }

    private fun analyzeWithNativeOpenCv(bitmap: Bitmap): Pair<FaultVisionMetrics, Bitmap> {
        val maxDim = 480
        val scale = min(1f, maxDim.toFloat() / max(bitmap.width, bitmap.height).coerceAtLeast(1))
        val w = (bitmap.width * scale).roundToInt().coerceAtLeast(64)
        val h = (bitmap.height * scale).roundToInt().coerceAtLeast(64)
        val workBmp = if (w != bitmap.width || h != bitmap.height) {
            Bitmap.createScaledBitmap(bitmap, w, h, true)
        } else {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        }

        val rgbaMat = Mat()
        val grayMat = Mat()
        val blurMat = Mat()
        val edgeMat = Mat()
        val linesMat = Mat()

        try {
            Utils.bitmapToMat(workBmp, rgbaMat)
            Imgproc.cvtColor(rgbaMat, grayMat, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.GaussianBlur(grayMat, blurMat, Size(5.0, 5.0), 1.4)

            // Adaptive Canny thresholds based on median/mean intensity
            val meanVal = Core.mean(blurMat).`val`[0]
            val lower = max(20.0, 0.55 * meanVal)
            val upper = min(240.0, 1.45 * meanVal)
            Imgproc.Canny(blurMat, edgeMat, lower, upper)

            val minLineLen = (min(w, h) * 0.14).coerceAtLeast(24.0)
            Imgproc.HoughLinesP(edgeMat, linesMat, 1.0, PI / 180.0, 38, minLineLen, 14.0)

            val detectedLines = mutableListOf<LineSeg>()
            for (i in 0 until linesMat.rows()) {
                val vec = linesMat.get(i, 0) ?: continue
                if (vec.size >= 4) {
                    detectedLines += LineSeg(
                        vec[0].toFloat(),
                        vec[1].toFloat(),
                        vec[2].toFloat(),
                        vec[3].toFloat()
                    )
                }
            }

            // Edge density around center corridor
            val edgeNonZero = Core.countNonZero(edgeMat).toFloat()
            val edgeDensity = (edgeNonZero / (w * h).coerceAtLeast(1)).coerceIn(0f, 1f)

            val (primaryFault, beddingLines, faultDipDeg, beddingAngleDeg) =
                classifyLineaments(detectedLines, w, h)

            // Extract gray array for wall offset cross-correlation
            val grayBytes = ByteArray(w * h)
            grayMat.get(0, 0, grayBytes)
            val grayFloats = FloatArray(w * h) { (grayBytes[it].toInt() and 0xFF) / 255f }
            val hwUpProb = estimateHangingWallShift(grayFloats, w, h, primaryFault)

            // Draw OpenCV visual overlay directly onto rgbaMat
            beddingLines.take(8).forEach { seg ->
                Imgproc.line(
                    rgbaMat,
                    Point(seg.x1.toDouble(), seg.y1.toDouble()),
                    Point(seg.x2.toDouble(), seg.y2.toDouble()),
                    Scalar(0.0, 229.0, 255.0, 255.0), // Cyan strata lines
                    2
                )
            }
            Imgproc.line(
                rgbaMat,
                Point(primaryFault.x1.toDouble(), primaryFault.y1.toDouble()),
                Point(primaryFault.x2.toDouble(), primaryFault.y2.toDouble()),
                Scalar(255.0, 45.0, 45.0, 255.0), // Red fault plane
                4
            )

            val overlayOut = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(rgbaMat, overlayOut)

            val metrics = FaultVisionMetrics(
                engineLabel = "OpenCV 4.10 (Canny + HoughLinesP)",
                usedNativeOpenCv = true,
                detectedFaultDipDeg = faultDipDeg,
                detectedBeddingAngleDeg = beddingAngleDeg,
                hangingWallUpProbability = hwUpProb,
                fractureDensity = edgeDensity,
                edgeLineCount = detectedLines.size
            )
            return metrics to overlayOut
        } finally {
            rgbaMat.release()
            grayMat.release()
            blurMat.release()
            edgeMat.release()
            linesMat.release()
            if (workBmp !== bitmap) {
                workBmp.recycle()
            }
        }
    }

    private fun analyzeWithKotlinFallback(bitmap: Bitmap): Pair<FaultVisionMetrics, Bitmap> {
        val maxDim = 240
        val scale = min(1f, maxDim.toFloat() / max(bitmap.width, bitmap.height).coerceAtLeast(1))
        val w = (bitmap.width * scale).roundToInt().coerceAtLeast(48)
        val h = (bitmap.height * scale).roundToInt().coerceAtLeast(48)
        val workBmp = if (w != bitmap.width || h != bitmap.height) {
            Bitmap.createScaledBitmap(bitmap, w, h, true)
        } else {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        }

        val pixels = IntArray(w * h)
        workBmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val gray = FloatArray(w * h) { idx ->
            val c = pixels[idx]
            (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
        }

        // Sobel gradient magnitudes & orientations to infer dominant fault dip & fracture density
        val angleHist = FloatArray(18) // 0..180 deg in 10-deg bins
        var edgeHits = 0
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val gx = -gray[(y - 1) * w + (x - 1)] + gray[(y - 1) * w + (x + 1)] -
                    2f * gray[y * w + (x - 1)] + 2f * gray[y * w + (x + 1)] -
                    gray[(y + 1) * w + (x - 1)] + gray[(y + 1) * w + (x + 1)]
                val gy = -gray[(y - 1) * w + (x - 1)] - 2f * gray[(y - 1) * w + x] - gray[(y - 1) * w + (x + 1)] +
                    gray[(y + 1) * w + (x - 1)] + 2f * gray[(y + 1) * w + x] + gray[(y + 1) * w + (x + 1)]
                val mag = hypot(gx, gy)
                if (mag > 0.28f) {
                    edgeHits++
                    // Edge tangent is perpendicular to gradient
                    var edgeAng = Math.toDegrees(atan2(gx.toDouble(), (-gy).toDouble())).toFloat()
                    if (edgeAng < 0f) edgeAng += 180f
                    val bin = (edgeAng / 10f).toInt().coerceIn(0, 17)
                    angleHist[bin] += mag
                }
            }
        }

        // Primary non-horizontal structural bin (>= 25 deg dip)
        var bestBin = 6 // 60 deg fallback
        var bestWeight = 0.01f
        for (b in 2..15) {
            val dipFromHoriz = min(b * 10f + 5f, 180f - (b * 10f + 5f))
            if (dipFromHoriz >= 22f && angleHist[b] > bestWeight) {
                bestWeight = angleHist[b]
                bestBin = b
            }
        }
        val faultAngleDeg = bestBin * 10f + 5f
        val faultDipDeg = min(faultAngleDeg, 180f - faultAngleDeg).coerceIn(18f, 88f)
        val rad = Math.toRadians(faultAngleDeg.toDouble())
        val cx = w / 2f
        val cy = h / 2f
        val halfLen = min(w, h) * 0.42f
        val primaryFault = LineSeg(
            cx - cos(rad).toFloat() * halfLen,
            cy - sin(rad).toFloat() * halfLen,
            cx + cos(rad).toFloat() * halfLen,
            cy + sin(rad).toFloat() * halfLen
        )

        val hwUpProb = estimateHangingWallShift(gray, w, h, primaryFault)
        val edgeDensity = (edgeHits.toFloat() / (w * h)).coerceIn(0f, 1f)

        val overlayOut = workBmp.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(overlayOut)
        val faultPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 45, 45)
            strokeWidth = 4f
        }
        canvas.drawLine(primaryFault.x1, primaryFault.y1, primaryFault.x2, primaryFault.y2, faultPaint)

        if (workBmp !== bitmap) {
            workBmp.recycle()
        }

        val metrics = FaultVisionMetrics(
            engineLabel = "Offline CV Engine (Edge + Lineament)",
            usedNativeOpenCv = false,
            detectedFaultDipDeg = faultDipDeg,
            detectedBeddingAngleDeg = 8f,
            hangingWallUpProbability = hwUpProb,
            fractureDensity = edgeDensity,
            edgeLineCount = (edgeHits / 25).coerceAtLeast(1)
        )
        return metrics to overlayOut
    }

    private fun classifyLineaments(
        lines: List<LineSeg>,
        w: Int,
        h: Int
    ): QuadResult {
        if (lines.isEmpty()) {
            val defaultSeg = LineSeg(w * 0.35f, h * 0.1f, w * 0.65f, h * 0.9f)
            return QuadResult(defaultSeg, emptyList(), defaultSeg.dipFromHorizontalDeg, 5f)
        }
        // Separate near-horizontal bedding lines (<= 22 deg) from cross-cutting fault candidates (> 22 deg)
        val faultCandidates = lines.filter { it.dipFromHorizontalDeg > 22f }
        val beddingLines = lines.filter { it.dipFromHorizontalDeg <= 22f }

        val primaryFault = (faultCandidates.maxByOrNull { it.length }
            ?: lines.maxByOrNull { it.length }!!)
        val beddingAvg = if (beddingLines.isNotEmpty()) {
            beddingLines.map { it.dipFromHorizontalDeg }.average().toFloat()
        } else 5f

        return QuadResult(
            primaryFault = primaryFault,
            beddingLines = beddingLines,
            faultDipDeg = primaryFault.dipFromHorizontalDeg.coerceIn(12f, 89f),
            beddingAngleDeg = beddingAvg
        )
    }

    private data class QuadResult(
        val primaryFault: LineSeg,
        val beddingLines: List<LineSeg>,
        val faultDipDeg: Float,
        val beddingAngleDeg: Float
    )

    /**
     * Estimates whether the hanging wall shifted UP (> 0.5) or DOWN (< 0.5) relative to footwall
     * using normalized cross-correlation (NCC) of horizontal-averaged bedding luminance profiles
     * on left and right sides of the primary fault trace.
     */
    private fun estimateHangingWallShift(
        gray: FloatArray,
        w: Int,
        h: Int,
        fault: LineSeg
    ): Float {
        val leftProfile = FloatArray(h)
        val rightProfile = FloatArray(h)
        val dx = fault.x2 - fault.x1
        val dy = (fault.y2 - fault.y1).let { if (abs(it) < 1f) 1f else it }

        for (y in 0 until h) {
            val faultX = (fault.x1 + ((y - fault.y1) / dy) * dx).coerceIn(w * 0.2f, w * 0.8f)
            val lEnd = (faultX - 4f).toInt().coerceAtLeast(2)
            val rStart = (faultX + 4f).toInt().coerceAtMost(w - 3)

            var lSum = 0f
            for (x in 0 until lEnd) lSum += gray[y * w + x]
            leftProfile[y] = lSum / lEnd.coerceAtLeast(1)

            var rSum = 0f
            val rCount = (w - rStart).coerceAtLeast(1)
            for (x in rStart until w) rSum += gray[y * w + x]
            rightProfile[y] = rSum / rCount
        }

        val maxLag = (h * 0.28f).toInt().coerceIn(6, 48)
        var bestLag = 0
        var bestCorr = -2f

        for (lag in -maxLag..maxLag) {
            var sumL = 0f
            var sumR = 0f
            var n = 0
            for (y in maxLag until (h - maxLag)) {
                sumL += leftProfile[y]
                sumR += rightProfile[y + lag]
                n++
            }
            if (n <= 8) continue
            val meanL = sumL / n
            val meanR = sumR / n

            var num = 0f
            var denL = 0f
            var denR = 0f
            for (y in maxLag until (h - maxLag)) {
                val dl = leftProfile[y] - meanL
                val dr = rightProfile[y + lag] - meanR
                num += dl * dr
                denL += dl * dl
                denR += dr * dr
            }
            if (denL > 1e-4f && denR > 1e-4f) {
                val ncc = num / sqrt(denL * denR)
                if (ncc > bestCorr) {
                    bestCorr = ncc
                    bestLag = lag
                }
            }
        }

        // If right side is hanging wall (fault leans right as y increases, signedSlope > 0):
        // positive lag means rightProfile shifted down relative to leftProfile -> hanging wall DOWN (< 0.5)
        val rightIsHangingWall = fault.signedSlopeAngleDeg >= 0f
        val hangingShiftedDownPixels = if (rightIsHangingWall) bestLag else -bestLag
        return when {
            hangingShiftedDownPixels >= 3 -> 0.28f
            hangingShiftedDownPixels <= -3 -> 0.72f
            else -> 0.50f
        }
    }

    private fun faultGuideDetails(type: FaultClassificationType): Triple<String, String, String> = when (type) {
        FaultClassificationType.NORMAL -> Triple(
            "در رژیم کششی، بلوک فرادیواره (بالای صفحه گسل) نسبت به کف‌دیواره به سمت پایین لغزیده و باعث طویل‌شدن افقی پوسته می‌شود.",
            "احتمال ایجاد نشست نامتقارن در پی سازه‌ها، بازشدگی درزه‌ها و هدایت آب‌های زیرزمینی در مسیر صفحه گسل.",
            "جهت خمیدگی لایه‌ها (Drag Folds) نزدیک گسل را بررسی کنید و جابه‌جایی یک لایه شاخص (Marker Bed) را در دو طرف صفحه گسل بسنجید."
        )
        FaultClassificationType.REVERSE -> Triple(
            "در رژیم فشاری، بلوک فرادیواره نسبت به کف‌دیواره به سمت بالا رانده شده است (زاویه شیب گسل معمولاً ۴۵ تا ۷۰ درجه).",
            "تنش‌های افقی بالا، ناپایداری دیواره ترانشه‌ها و احتمال تمرکز تنش و ریزش سقف در حفاری تونل‌ها.",
            "تکرار لایه‌های قدیمی‌تر روی لایه‌های جوان‌تر را کنترل کرده و شیب سطح گسل را با کلینومتر گوشی اندازه بگیرید."
        )
        FaultClassificationType.THRUST -> Triple(
            "در گسل راندگی (کم‌شیب < ۴۵°)، بلوک فرادیواره با جابه‌جایی زیاد روی کف‌دیواره لغزیده و راندگی شدید ایجاد کرده است.",
            "زون خردشده گسترده در امتداد سطح راندگی، ریزش صفحه‌ای بزرگ‌مقیاس در شیروانی‌ها و فشار زیاد روی نگهداری تونل.",
            "لایه‌های هم‌سن تکراری و سطح راندگی کم‌شیب زیرین را ردیابی کنید؛ در شیب زیر ۳۰° تقریباً همیشه راندگی فشاری است."
        )
        FaultClassificationType.STRIKE_SLIP -> Triple(
            "جابه‌جایی اصلی موازی امتداد گسل و به‌صورت افقی (راست‌گرد یا چپ‌گرد) بوده و جابه‌جایی عمودی بسیار ناچیز است.",
            "زون برشی قائم عریض، خردشدگی سنگ بستر و پتانسیل لرزه‌خیزی فعال در گسل‌های جوان.",
            "خش‌لغزهای افقی (Slickensides) و جابه‌جایی افقی آبراه‌ها یا رگه‌ها را در نمای بالا (نقشه ماهواره‌ای) بررسی کنید."
        )
        FaultClassificationType.FRACTURE_ZONE -> Triple(
            "تراکم بالای شکستگی‌ها، درزه‌های مزدوج و حضور برش گسلی یا گوج رسی بدون یک صفحه لغزش منفرد مشخص دیده می‌شود.",
            "نفوذپذیری بالا یا آب‌بندی موضعی به دلیل گوج رسی، کاهش شدید RMR/Q-index و خطر ریزش فوری در حفاری.",
            "ضخامت زون خردشده را اندازه بگیرید، رطوبت/تراوش آب در گوج را ثبت کنید و نمونه‌برداری کانه‌زایی انجام دهید."
        )
    }
}
