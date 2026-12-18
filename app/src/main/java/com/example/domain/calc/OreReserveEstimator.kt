package com.example.domain.calc

import com.example.domain.model.BoreholeData
import kotlin.math.*

enum class ReserveEstimationMethod(val titleFa: String) {
    BLOCK_MODEL_IDW("مدل بلوکی سه‌بعدی (IDW²)"),
    POLYGONAL_HULL("حجم منشوری / چندضلعی نفوذ")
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
    val boreholeCount: Int,
    val mineralizedBoreholeCount: Int,
    val cutoffGrade: Double,
    val specificGravity: Double,
    val influenceAreaSqM: Double,
    val avgOreThicknessM: Double,
    val oreVolumeCubicM: Double,
    val oreTonnageTonnes: Double,
    val meanGrade: Double,
    val maxGrade: Double,
    val containedMetalAmount: Double,
    val containedMetalUnit: String,
    val wasteVolumeCubicM: Double,
    val strippingRatio: Double,
    val oreBlockCount: Int,
    val totalGridBlocks: Int,
    val confidenceLabel: String,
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
        method: ReserveEstimationMethod = ReserveEstimationMethod.BLOCK_MODEL_IDW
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

        boreholes.forEach { bh ->
            val incRad = Math.toRadians(bh.inclinationDeg.toDouble())
            val azRad = Math.toRadians(bh.azimuthDeg.toDouble())
            val ux = cos(incRad) * sin(azRad)
            val uy = cos(incRad) * cos(azRad)
            val uz = -sin(incRad)

            val matchingSamples = bh.samples.filter {
                it.elementName.trim().equals(targetElement.trim(), ignoreCase = true)
            }

            var bhOreLen = 0.0
            var bhWeightedSum = 0.0
            var bhMax = 0.0
            var bhOreCount = 0
            var shallowestOreDepth = Double.MAX_VALUE

            matchingSamples.forEach { s ->
                val len = abs(s.toDepthM - s.fromDepthM).toDouble().coerceAtLeast(0.1)
                val midDepth = (s.fromDepthM + s.toDepthM) / 2.0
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
                    shallowestOreDepth = min(shallowestOreDepth, min(s.fromDepthM, s.toDepthM).toDouble())
                }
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

        // Compute horizontal footprint area (Convex Hull + collar influence buffer)
        val collarPts = boreholes.map { it.eastingX to it.northingY }
        val footprintArea = computeInfluenceAreaSqM(collarPts, margin)

        // Compute 3D bounding domain in metric space from sample & borehole extents
        val domainMinX = min(minE, composites.minOf { it.x }) - margin
        val domainMaxX = max(maxE, composites.maxOf { it.x }) + margin
        val domainMinY = min(minN, composites.minOf { it.y }) - margin
        val domainMaxY = max(maxN, composites.maxOf { it.y }) + margin
        val domainMinZ = composites.minOf { it.z } - 12.0
        val domainMaxZ = max(maxCollarZ, composites.maxOf { it.z })

        val nx = 8
        val ny = 8
        val nz = 6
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

        val maxSearchRadius = hypot(domainMaxX - domainMinX, domainMaxY - domainMinY).coerceAtLeast(150.0)

        for (ix in 0 until nx) {
            val bx = domainMinX + (ix + 0.5) * dx
            for (iy in 0 until ny) {
                val by = domainMinY + (iy + 0.5) * dy
                // Check if horizontal block center is inside influence perimeter
                val minHorizDistToCollar = collarPts.minOf { (cx, cy) -> hypot(bx - cx, by - cy) }
                val allowedDist = max(margin * 1.45, spanHoriz * 0.65)
                if (minHorizDistToCollar > allowedDist) continue

                for (iz in 0 until nz) {
                    val bz = domainMinZ + (iz + 0.5) * dz
                    val estGrade = interpolateIdw3D(bx, by, bz, composites, maxSearchRadius)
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
                            ((dx / maxDepth) * 0.72).toFloat().coerceIn(0.05f, 0.25f)
                        } else {
                            ((dx / spanHoriz) * 0.85).toFloat().coerceIn(0.05f, 0.28f)
                        }
                        val hsZ = if (boreholes.size == 1 || spanHoriz < 1.01) {
                            ((dy / maxDepth) * 0.72).toFloat().coerceIn(0.05f, 0.25f)
                        } else {
                            ((dy / spanHoriz) * 0.85).toFloat().coerceIn(0.05f, 0.28f)
                        }
                        val hsY = ((dz / maxDepth) * 0.92).toFloat().coerceIn(0.04f, 0.22f)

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

        val confidenceLabel = when {
            boreholes.size >= 4 && mineralizedBoreholes >= 3 -> "ذخیره احتمالی تا قطعی (پوشش چندگمانه‌ای خوب)"
            boreholes.size in 2..3 && mineralizedBoreholes >= 1 -> "ذخیره ممکن / احتمالی (نیازمند تکمیل شبکه حفاری)"
            else -> "برآورد اولیه تک‌گمانه‌ای (توصیه به حفر گمانه‌های بیشتر)"
        }

        val note = buildString {
            append("تعداد کل نمونه‌های آنالیزشده: ${composites.size} | ")
            append("گمانه‌های دارای عیار بالای حد ($cutoffGrade $unit): $mineralizedBoreholes از ${boreholes.size}")
            if (boreholes.size < 3) {
                append(" • برای محاسبه دقیق‌تر هندسه توده معدنی، حداقل ۳ گمانه غیرهم‌خط تعریف کنید.")
            }
        }

        return OreReserveEstimate(
            elementName = targetElement,
            unitLabel = unit,
            method = method,
            boreholeCount = boreholes.size,
            mineralizedBoreholeCount = mineralizedBoreholes,
            cutoffGrade = cutoffGrade,
            specificGravity = sg,
            influenceAreaSqM = footprintArea,
            avgOreThicknessM = avgThickness,
            oreVolumeCubicM = volumeCubicM,
            oreTonnageTonnes = tonnage,
            meanGrade = meanGrade,
            maxGrade = maxGrade,
            containedMetalAmount = metalAmount,
            containedMetalUnit = metalUnit,
            wasteVolumeCubicM = wasteVol,
            strippingRatio = stripRatio,
            oreBlockCount = idwOreBlockCount,
            totalGridBlocks = nx * ny * nz,
            confidenceLabel = confidenceLabel,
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
        maxHorizRadius: Double
    ): Double? {
        var weightSum = 0.0
        var weightedGradeSum = 0.0
        val effectiveRadius = maxHorizRadius * 1.35

        samples.forEach { s ->
            val dx = x - s.x
            val dy = y - s.y
            // Slight vertical anisotropy weight (mineralization varies faster vertically than horizontally)
            val dz = (z - s.z) * 1.4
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
            // 2 points or collinear points: corridor length * 2*buffer + end circles
            val span = points.maxOf { p1 ->
                points.maxOf { p2 -> hypot(p1.first - p2.first, p1.second - p2.second) }
            }
            span * (2.0 * bufferM) + PI * bufferM * bufferM
        }
    }

    private fun convexHull(points: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
        val pts = points.distinctBy { "%.3f,%.3f".format(it.first, it.second) }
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
