package com.example.domain.calc

import com.example.domain.model.BoreholeData
import java.util.Locale
import kotlin.math.*

enum class ReserveEstimationMethod(val titleFa: String) {
    BLOCK_MODEL_IDW("مدل بلوکی سه‌بعدی (IDW²)"),
    POLYGONAL_HULL("حجم منشوری / چندضلعی نفوذ")
}

enum class BlockGridResolution(
    val nx: Int,
    val ny: Int,
    val nz: Int,
    val titleFa: String
) {
    COARSE(8, 8, 6, "۸×۸×۶ (سریع)"),
    STANDARD(12, 12, 8, "۱۲×۱۲×۸ (استاندارد)"),
    FINE(16, 16, 10, "۱۶×۱۶×۱۰ (ریز)")
}

data class OreBlock3D(
    val glX: Float,
    val glY: Float,
    val glZ: Float,
    val halfSizeX: Float,
    val halfSizeY: Float,
    val halfSizeZ: Float,
    val estimatedGrade: Float,
    val normalizedGrade: Float
)

data class BoreholeOreIntercept(
    val boreholeCode: String,
    val oreThicknessM: Double,
    val weightedMeanGrade: Double,
    val maxGrade: Double,
    val sampleCount: Int
)

data class OreReserveEstimate(
    val elementName: String,
    val unitLabel: String,
    val method: ReserveEstimationMethod,
    val gridResolution: BlockGridResolution,
    val boreholeCount: Int,
    val mineralizedBoreholeCount: Int,
    val totalCompositeCount: Int,
    val cutoffGrade: Double,
    val specificGravity: Double,
    val influenceRadiusM: Double,
    val searchRadiusM: Double,
    val anisotropyRatioZ: Double,
    val influenceAreaSqM: Double,
    val avgOreThicknessM: Double,
    val oreVolumeCubicM: Double,
    val oreTonnageTonnes: Double,
    val tonnageLowerBound: Double,
    val tonnageUpperBound: Double,
    val meanGrade: Double,
    val gradeLowerBound: Double,
    val gradeUpperBound: Double,
    val uncertaintyPercent: Double,
    val maxGrade: Double,
    val containedMetalAmount: Double,
    val containedMetalUnit: String,
    val wasteVolumeCubicM: Double,
    val strippingRatio: Double,
    val oreBlockCount: Int,
    val totalGridBlocks: Int,
    val minBoreholeSpacingM: Double,
    val avgNearestSpacingM: Double,
    val maxCollarSpanM: Double,
    val boreholeDensityPerHa: Double,
    val screeningStatusLabel: String,
    val qaWarnings: List<String>,
    val assumptionsSummary: String,
    val engineeringDisclaimer: String,
    val notes: String,
    val boreholeIntercepts: List<BoreholeOreIntercept>,
    val oreBlocks3D: List<OreBlock3D>
)

private data class SampleComposite3D(
    val x: Double,
    val y: Double,
    val z: Double,
    val grade: Double,
    val lengthM: Double,
    val boreholeCode: String
)

object OreReserveEstimator {

    private const val VERTICAL_ANISOTROPY_FACTOR = 1.4

    fun availableElements(boreholes: List<BoreholeData>): List<String> {
        return boreholes
            .flatMap { it.samples }
            .map { it.elementName.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    fun estimate(
        boreholes: List<BoreholeData>,
        elementName: String,
        cutoffGrade: Double = 0.3,
        specificGravity: Double = 2.70,
        bufferMarginM: Double = 25.0,
        method: ReserveEstimationMethod = ReserveEstimationMethod.BLOCK_MODEL_IDW,
        gridResolution: BlockGridResolution = BlockGridResolution.STANDARD
    ): OreReserveEstimate? {
        if (boreholes.isEmpty()) return null

        val targetElement = elementName.ifBlank {
            availableElements(boreholes).firstOrNull() ?: return null
        }

        val sg = specificGravity.coerceIn(1.2, 6.0)
        val margin = bufferMarginM.coerceIn(5.0, 250.0)
        val unit = parseUnit(targetElement)

        val composites = mutableListOf<SampleComposite3D>()
        val intercepts = mutableListOf<BoreholeOreIntercept>()
        val overburdenDepths = mutableListOf<Double>()
        val qaWarnings = mutableListOf<String>()

        boreholes.forEach { bh ->
            val incRad = Math.toRadians(bh.inclinationDeg.toDouble())
            val azRad = Math.toRadians(bh.azimuthDeg.toDouble())
            val ux = cos(incRad) * sin(azRad)
            val uy = cos(incRad) * cos(azRad)
            val uz = -sin(incRad)

            val matchingSamples = bh.samples
                .filter { it.elementName.trim().equals(targetElement.trim(), ignoreCase = true) }
                .sortedBy { min(it.fromDepthM, it.toDepthM) }

            if (matchingSamples.isEmpty()) {
                qaWarnings += "گمانه ${bh.boreholeCode}: فاقد داده آنالیز برای عنصر $targetElement است."
            }

            // QA/QC check on sample intervals (overlaps, invalid lengths, depth beyond totalDepthM)
            var prevEnd = -1f
            var hasZeroOrNegativeLen = false
            var hasOverlap = false
            var exceedsDepth = false

            var bhOreLen = 0.0
            var bhWeightedSum = 0.0
            var bhMax = 0.0
            var bhOreCount = 0
            var shallowestOreDepth = Double.MAX_VALUE

            matchingSamples.forEach { s ->
                val dFrom = min(s.fromDepthM, s.toDepthM)
                val dTo = max(s.fromDepthM, s.toDepthM)
                if ((s.toDepthM - s.fromDepthM) <= 0.01f) hasZeroOrNegativeLen = true
                if (prevEnd >= 0f && dFrom < prevEnd - 0.05f) hasOverlap = true
                if (dTo > bh.totalDepthM + 0.5f) exceedsDepth = true
                prevEnd = max(prevEnd, dTo)

                val len = (dTo - dFrom).toDouble().coerceAtLeast(0.1)
                val midDepth = (dFrom + dTo) / 2.0
                val sx = bh.eastingX + midDepth * ux
                val sy = bh.northingY + midDepth * uy
                val sz = bh.elevationZ + midDepth * uz
                val g = s.gradeValue.toDouble().coerceAtLeast(0.0)

                composites += SampleComposite3D(
                    x = sx,
                    y = sy,
                    z = sz,
                    grade = g,
                    lengthM = len,
                    boreholeCode = bh.boreholeCode
                )

                if (g >= cutoffGrade) {
                    bhOreLen += len
                    bhWeightedSum += g * len
                    bhMax = max(bhMax, g)
                    bhOreCount++
                    shallowestOreDepth = min(shallowestOreDepth, dFrom.toDouble())
                }
            }

            if (hasZeroOrNegativeLen) {
                qaWarnings += "QA/QC گمانه ${bh.boreholeCode}: بازه نمونه‌برداری با طول صفر یا معکوس اصلاح موقت شد."
            }
            if (hasOverlap) {
                qaWarnings += "QA/QC گمانه ${bh.boreholeCode}: هم‌پوشانی عمق بین نمونه‌های عیار مشاهده شد."
            }
            if (exceedsDepth) {
                qaWarnings += "QA/QC گمانه ${bh.boreholeCode}: عمق نمونه از عمق کل ثبت‌شده (${bh.totalDepthM}m) بیشتر است."
            }

            if (bhOreCount > 0) {
                overburdenDepths += shallowestOreDepth
            }
            intercepts += BoreholeOreIntercept(
                boreholeCode = bh.boreholeCode,
                oreThicknessM = bhOreLen,
                weightedMeanGrade = if (bhOreLen > 0.0) bhWeightedSum / bhOreLen else 0.0,
                maxGrade = bhMax,
                sampleCount = matchingSamples.size
            )
        }

        if (composites.isEmpty()) return null

        val mineralizedBoreholes = intercepts.count { it.oreThicknessM > 0.0 }
        val minE = boreholes.minOf { it.eastingX }
        val maxE = boreholes.maxOf { it.eastingX }
        val minN = boreholes.minOf { it.northingY }
        val maxN = boreholes.maxOf { it.northingY }
        val minCollarZ = boreholes.minOf { it.elevationZ }
        val maxCollarZ = boreholes.maxOf { it.elevationZ }
        val maxDepth = boreholes.maxOf { it.totalDepthM }.toDouble().coerceAtLeast(10.0)

        val collarPts = boreholes.map { it.eastingX to it.northingY }
        val footprintArea = computeInfluenceAreaSqM(collarPts, margin)
        val spacingStats = computeSpacingStats(collarPts)
        val areaHectares = (footprintArea / 10_000.0).coerceAtLeast(0.01)
        val densityPerHa = boreholes.size / areaHectares

        // Outlier check across composite grades
        if (composites.size >= 4) {
            val sortedGrades = composites.map { it.grade }.sorted()
            val median = sortedGrades[sortedGrades.size / 2]
            val maxCompGrade = sortedGrades.last()
            if (median > 0.01 && maxCompGrade > median * 4.0) {
                qaWarnings += "وجود نمونه پرت با عیار بالا (${"%.2f".format(Locale.US, maxCompGrade)} در برابر میانه ${"%.2f".format(Locale.US, median)})؛ کنترل Capping توصیه می‌شود."
            }
        }

        if (boreholes.size < 3) {
            qaWarnings += "کمبود داده حفاری (${boreholes.size} گمانه): برای برآورد هندسی مطمئن‌تر، حداقل ۳ گمانه غیرهم‌خط لازم است."
        } else if (mineralizedBoreholes < 2) {
            qaWarnings += "تداوم جانبی کانی‌سازی نامشخص است؛ تنها $mineralizedBoreholes گمانه عیار بالای حد ($cutoffGrade $unit) دارد."
        }

        if (spacingStats.avgNearestM > margin * 2.5 && boreholes.size >= 2) {
            qaWarnings += "فاصله متوسط گمانه‌ها (${"%.0f".format(Locale.US, spacingStats.avgNearestM)}m) از دو برابر شعاع نفوذ (${"%.0f".format(Locale.US, margin)}m) بزرگ‌تر است؛ حفاری پرکننده (Infill) پیشنهاد می‌شود."
        }

        // Compute 3D bounding domain in metric space from sample & borehole extents
        val domainMinX = min(minE, composites.minOf { it.x }) - margin
        val domainMaxX = max(maxE, composites.maxOf { it.x }) + margin
        val domainMinY = min(minN, composites.minOf { it.y }) - margin
        val domainMaxY = max(maxN, composites.maxOf { it.y }) + margin
        val domainMinZ = composites.minOf { it.z } - 12.0
        val domainMaxZ = max(maxCollarZ, composites.maxOf { it.z })

        val nx = gridResolution.nx
        val ny = gridResolution.ny
        val nz = gridResolution.nz
        val dx = (domainMaxX - domainMinX).coerceAtLeast(10.0) / nx
        val dy = (domainMaxY - domainMinY).coerceAtLeast(10.0) / ny
        val dz = (domainMaxZ - domainMinZ).coerceAtLeast(10.0) / nz
        val singleBlockVol = dx * dy * dz

        // GL alignment constants matching Geo3DGLSurfaceView.drawRealBoreholes()
        val spanHoriz = max(maxE - minE, maxN - minN).coerceAtLeast(1.0)
        val midE = (minE + maxE) / 2.0
        val midN = (minN + maxN) / 2.0
        val avgCollarElev = boreholes.map { it.elevationZ }.average()
        val spanCollarZ = (maxCollarZ - minCollarZ).coerceAtLeast(1.0)
        val avgCollarSy = if (boreholes.size == 1 || (maxCollarZ - minCollarZ) < 0.01) {
            1.05f
        } else {
            boreholes.map { 0.75 + ((it.elevationZ - minCollarZ) / spanCollarZ) * 0.45 }.average().toFloat()
        }

        val oreBlockList = mutableListOf<OreBlock3D>()
        var idwOreBlockCount = 0
        var idwGradeSum = 0.0
        var idwMaxGrade = 0.0
        val rawPeakGrade = composites.maxOf { it.grade }.coerceAtLeast(cutoffGrade + 0.01)

        val maxHorizSearchRadius = hypot(domainMaxX - domainMinX, domainMaxY - domainMinY).coerceAtLeast(150.0)
        val effectiveSearchRadius = maxHorizSearchRadius * 1.35

        for (ix in 0 until nx) {
            val bx = domainMinX + (ix + 0.5) * dx
            for (iy in 0 until ny) {
                val by = domainMinY + (iy + 0.5) * dy
                val minHorizDistToCollar = collarPts.minOf { (cx, cy) -> hypot(bx - cx, by - cy) }
                val allowedDist = max(margin * 1.45, spanHoriz * 0.65)
                if (minHorizDistToCollar > allowedDist) continue

                for (iz in 0 until nz) {
                    val bz = domainMinZ + (iz + 0.5) * dz
                    val estGrade = interpolateIdw3D(bx, by, bz, composites, effectiveSearchRadius)
                    if (estGrade != null && estGrade >= cutoffGrade) {
                        idwOreBlockCount++
                        idwGradeSum += estGrade
                        idwMaxGrade = max(idwMaxGrade, estGrade)

                        val wx = if (boreholes.size == 1 || spanHoriz < 1.01) {
                            (((bx - midE) / maxDepth) * 1.6).toFloat()
                        } else {
                            (((bx - midE) / spanHoriz) * 1.8).toFloat()
                        }
                        val wz = if (boreholes.size == 1 || spanHoriz < 1.01) {
                            (-((by - midN) / maxDepth) * 1.6).toFloat()
                        } else {
                            (-((by - midN) / spanHoriz) * 1.8).toFloat()
                        }
                        val wy = (avgCollarSy - ((avgCollarElev - bz) / maxDepth) * 2.0).toFloat()

                        val hsX = if (boreholes.size == 1 || spanHoriz < 1.01) {
                            ((dx / maxDepth) * 0.72).toFloat().coerceIn(0.04f, 0.25f)
                        } else {
                            ((dx / spanHoriz) * 0.85).toFloat().coerceIn(0.04f, 0.28f)
                        }
                        val hsZ = if (boreholes.size == 1 || spanHoriz < 1.01) {
                            ((dy / maxDepth) * 0.72).toFloat().coerceIn(0.04f, 0.25f)
                        } else {
                            ((dy / spanHoriz) * 0.85).toFloat().coerceIn(0.04f, 0.28f)
                        }
                        val hsY = ((dz / maxDepth) * 0.92).toFloat().coerceIn(0.03f, 0.22f)

                        val norm = ((estGrade - cutoffGrade) / (rawPeakGrade - cutoffGrade).coerceAtLeast(0.05))
                            .toFloat().coerceIn(0f, 1f)

                        oreBlockList += OreBlock3D(
                            glX = wx,
                            glY = wy,
                            glZ = wz,
                            halfSizeX = hsX,
                            halfSizeY = hsY,
                            halfSizeZ = hsZ,
                            estimatedGrade = estGrade.toFloat(),
                            normalizedGrade = norm
                        )
                    }
                }
            }
        }

        val validIntercepts = intercepts.filter { it.oreThicknessM > 0.0 }
        val avgThickness = if (validIntercepts.isNotEmpty()) {
            validIntercepts.sumOf { it.oreThicknessM } / validIntercepts.size
        } else 0.0

        val polyMeanGrade = if (validIntercepts.sumOf { it.oreThicknessM } > 0.0) {
            validIntercepts.sumOf { it.weightedMeanGrade * it.oreThicknessM } /
                validIntercepts.sumOf { it.oreThicknessM }
        } else 0.0

        val volumeCubicM: Double
        val meanGrade: Double
        val maxGrade: Double

        if (method == ReserveEstimationMethod.BLOCK_MODEL_IDW && idwOreBlockCount > 0) {
            volumeCubicM = idwOreBlockCount * singleBlockVol
            meanGrade = idwGradeSum / idwOreBlockCount
            maxGrade = idwMaxGrade
        } else {
            volumeCubicM = footprintArea * avgThickness
            meanGrade = polyMeanGrade
            maxGrade = validIntercepts.maxOfOrNull { it.maxGrade } ?: 0.0
        }

        val tonnage = volumeCubicM * sg
        val (metalAmount, metalUnit) = computeContainedMetal(tonnage, meanGrade, unit)

        val avgOverburden = if (overburdenDepths.isNotEmpty()) overburdenDepths.average() else 0.0
        val wasteVol = footprintArea * avgOverburden
        val stripRatio = if (volumeCubicM > 1.0) wasteVol / volumeCubicM else 0.0

        // Quantitative relative uncertainty model based on drillhole count, sample dispersion, and spacing
        val compositeMean = composites.map { it.grade }.average().coerceAtLeast(1e-4)
        val compositeStd = sqrt(composites.map { (it.grade - compositeMean).pow(2) }.average())
        val gradeCv = (compositeStd / compositeMean).coerceIn(0.0, 2.0)

        var uncertaintyPct = when {
            boreholes.size == 1 -> 55.0
            boreholes.size == 2 -> 42.0
            boreholes.size == 3 -> 32.0
            else -> max(18.0, 34.0 - boreholes.size * 2.0)
        }
        uncertaintyPct += (gradeCv * 12.0)
        if (mineralizedBoreholes < boreholes.size) uncertaintyPct += 6.0
        if (method == ReserveEstimationMethod.POLYGONAL_HULL) uncertaintyPct += 5.0
        uncertaintyPct = uncertaintyPct.coerceIn(15.0, 68.0)

        val relFrac = uncertaintyPct / 100.0
        val tonnageLower = (tonnage * (1.0 - relFrac)).coerceAtLeast(0.0)
        val tonnageUpper = tonnage * (1.0 + relFrac)
        val gradeLower = (meanGrade * (1.0 - relFrac * 0.55)).coerceAtLeast(0.0)
        val gradeUpper = meanGrade * (1.0 + relFrac * 0.55)

        val screeningStatusLabel = when {
            boreholes.size < 3 || mineralizedBoreholes < 2 ->
                "برآورد اولیه کم‌داده — نیازمند حفاری تکمیلی (عدم کفایت برای طبقه‌بندی رسمی)"
            else ->
                "مدل‌سازی اولیه عددی (فاقد اعتبار طبقه‌بندی رسمی قطعی/احتمالی)"
        }

        val assumptionsSummary = buildString {
            append("روش: ${method.titleFa} | شبکه بلوکی: ${gridResolution.titleFa} ")
            append("| شعاع جست‌وجوی IDW: ${"%.0f".format(Locale.US, effectiveSearchRadius)}m ")
            append("| ضریب ناهمسانگردی عمودی: $VERTICAL_ANISOTROPY_FACTOR ")
            append("| حاشیه نفوذ افقی: ${"%.0f".format(Locale.US, margin)}m ")
            append("| چگالی یکنواخت فرضی: ${"%.2f".format(Locale.US, sg)} t/m³")
        }

        val disclaimerFa = "توجه مهندسی: این خروجی یک برآورد اولیه نرم‌افزاری بر پایه درون‌یابی هندسی (${method.titleFa}) است و به تنهایی مبنای طبقه‌بندی استاندارد ذخیره (قطعی/احتمالی مطابق JORC، NI 43-101 یا ضوابط نظام مهندسی معدن) محسوب نمی‌شود. گزارش رسمی نیازمند ممیزی QA/QC، دامنه‌بندی زمین‌شناسی، واریوگرافی/کریجینگ و تأیید کارشناس ذی‌صلاح است."

        val note = buildString {
            append("تعداد کل نمونه‌ها: ${composites.size} | ")
            append("گمانه‌های دارای عیار بالای حد ($cutoffGrade $unit): $mineralizedBoreholes از ${boreholes.size}")
        }

        return OreReserveEstimate(
            elementName = targetElement,
            unitLabel = unit,
            method = method,
            gridResolution = gridResolution,
            boreholeCount = boreholes.size,
            mineralizedBoreholeCount = mineralizedBoreholes,
            totalCompositeCount = composites.size,
            cutoffGrade = cutoffGrade,
            specificGravity = sg,
            influenceRadiusM = margin,
            searchRadiusM = effectiveSearchRadius,
            anisotropyRatioZ = VERTICAL_ANISOTROPY_FACTOR,
            influenceAreaSqM = footprintArea,
            avgOreThicknessM = avgThickness,
            oreVolumeCubicM = volumeCubicM,
            oreTonnageTonnes = tonnage,
            tonnageLowerBound = tonnageLower,
            tonnageUpperBound = tonnageUpper,
            meanGrade = meanGrade,
            gradeLowerBound = gradeLower,
            gradeUpperBound = gradeUpper,
            uncertaintyPercent = uncertaintyPct,
            maxGrade = maxGrade,
            containedMetalAmount = metalAmount,
            containedMetalUnit = metalUnit,
            wasteVolumeCubicM = wasteVol,
            strippingRatio = stripRatio,
            oreBlockCount = idwOreBlockCount,
            totalGridBlocks = nx * ny * nz,
            minBoreholeSpacingM = spacingStats.minM,
            avgNearestSpacingM = spacingStats.avgNearestM,
            maxCollarSpanM = spacingStats.maxSpanM,
            boreholeDensityPerHa = densityPerHa,
            screeningStatusLabel = screeningStatusLabel,
            qaWarnings = qaWarnings,
            assumptionsSummary = assumptionsSummary,
            engineeringDisclaimer = disclaimerFa,
            notes = note,
            boreholeIntercepts = intercepts,
            oreBlocks3D = oreBlockList
        )
    }

    private fun interpolateIdw3D(
        x: Double,
        y: Double,
        z: Double,
        samples: List<SampleComposite3D>,
        effectiveRadius: Double
    ): Double? {
        var weightSum = 0.0
        var weightedGradeSum = 0.0

        samples.forEach { s ->
            val dx = x - s.x
            val dy = y - s.y
            val dz = (z - s.z) * VERTICAL_ANISOTROPY_FACTOR
            val dist = sqrt(dx * dx + dy * dy + dz * dz)
            if (dist < 1.5) {
                return s.grade
            }
            if (dist <= effectiveRadius) {
                val w = (s.lengthM.coerceAtLeast(1.0)) / (dist * dist)
                weightSum += w
                weightedGradeSum += w * s.grade
            }
        }
        return if (weightSum > 0.0) weightedGradeSum / weightSum else null
    }

    private data class SpacingStats(
        val minM: Double,
        val avgNearestM: Double,
        val maxSpanM: Double
    )

    private fun computeSpacingStats(points: List<Pair<Double, Double>>): SpacingStats {
        if (points.size < 2) return SpacingStats(0.0, 0.0, 0.0)
        var minPair = Double.MAX_VALUE
        var maxPair = 0.0
        var nearestSum = 0.0

        for (i in points.indices) {
            var nearest = Double.MAX_VALUE
            for (j in points.indices) {
                if (i == j) continue
                val d = hypot(points[i].first - points[j].first, points[i].second - points[j].second)
                minPair = min(minPair, d)
                maxPair = max(maxPair, d)
                nearest = min(nearest, d)
            }
            if (nearest < Double.MAX_VALUE) nearestSum += nearest
        }
        return SpacingStats(
            minM = if (minPair < Double.MAX_VALUE) minPair else 0.0,
            avgNearestM = nearestSum / points.size,
            maxSpanM = maxPair
        )
    }

    private fun computeInfluenceAreaSqM(
        points: List<Pair<Double, Double>>,
        bufferM: Double
    ): Double {
        if (points.isEmpty()) return 0.0
        if (points.size == 1) {
            return PI * bufferM * bufferM
        }
        val hull = convexHull(points)
        val polyArea = polygonArea(hull)
        val perimeter = polygonPerimeter(hull)
        return if (polyArea > 1.0) {
            polyArea + perimeter * bufferM + PI * bufferM * bufferM
        } else {
            val span = points.maxOf { p1 ->
                points.maxOf { p2 -> hypot(p1.first - p2.first, p1.second - p2.second) }
            }
            span * (2.0 * bufferM) + PI * bufferM * bufferM
        }
    }

    private fun convexHull(points: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
        val pts = points.distinctBy { "%.3f,%.3f".format(Locale.US, it.first, it.second) }
            .sortedWith(compareBy<Pair<Double, Double>> { it.first }.thenBy { it.second })
        if (pts.size <= 2) return pts

        fun cross(o: Pair<Double, Double>, a: Pair<Double, Double>, b: Pair<Double, Double>): Double =
            (a.first - o.first) * (b.second - o.second) - (a.second - o.second) * (b.first - o.first)

        val lower = mutableListOf<Pair<Double, Double>>()
        for (p in pts) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0) {
                lower.removeAt(lower.lastIndex)
            }
            lower.add(p)
        }
        val upper = mutableListOf<Pair<Double, Double>>()
        for (p in pts.reversed()) {
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0) {
                upper.removeAt(upper.lastIndex)
            }
            upper.add(p)
        }
        lower.removeAt(lower.lastIndex)
        upper.removeAt(upper.lastIndex)
        return lower + upper
    }

    private fun polygonArea(pts: List<Pair<Double, Double>>): Double {
        if (pts.size < 3) return 0.0
        var sum = 0.0
        for (i in pts.indices) {
            val j = (i + 1) % pts.size
            sum += pts[i].first * pts[j].second - pts[j].first * pts[i].second
        }
        return abs(sum) / 2.0
    }

    private fun polygonPerimeter(pts: List<Pair<Double, Double>>): Double {
        if (pts.size < 2) return 0.0
        var p = 0.0
        for (i in pts.indices) {
            val j = (i + 1) % pts.size
            p += hypot(pts[j].first - pts[i].first, pts[j].second - pts[i].second)
        }
        return p
    }

    private fun parseUnit(elementName: String): String {
        val lower = elementName.lowercase()
        return when {
            "g/t" in lower || "گرم" in lower -> "g/t"
            "ppm" in lower -> "ppm"
            "%" in lower || "درصد" in lower -> "%"
            else -> "%"
        }
    }

    private fun computeContainedMetal(tonnage: Double, grade: Double, unit: String): Pair<Double, String> {
        return when (unit) {
            "g/t", "ppm" -> {
                val grams = tonnage * grade
                if (grams >= 1_000_000.0) {
                    (grams / 1_000_000.0) to "تن"
                } else {
                    (grams / 1_000.0) to "کیلوگرم"
                }
            }
            else -> (tonnage * (grade / 100.0)) to "تن فلز خالص"
        }
    }
}
