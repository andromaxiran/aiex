package com.example.domain.calc

import com.example.domain.model.FieldMapFeature
import com.example.domain.model.LatLonPoint
import java.util.PriorityQueue
import kotlin.math.*

enum class RoadOptimizationMode(val titleFa: String, val subtitleFa: String) {
    BALANCED(
        "متعادل مهندسی",
        "توازن بین طول مسیر، شیب طولی و حجم خاک‌برداری"
    ),
    MIN_GRADE(
        "حداقل شیب (معدنی)",
        "کاهش حداکثری شیب برای کامیون‌های معدنی و جاده کوهستانی"
    ),
    LOW_CUT_FILL(
        "کمترین خاک‌برداری",
        "پیروی از خطوط تراز زمین برای کاهش برش سنگ و ترانشه"
    ),
    SHORTEST(
        "کوتاه‌ترین مسیر مجاز",
        "کوتاه‌ترین مسیر در محدوده حداکثر شیب مجاز"
    )
}

data class RoadDesignConfig(
    val mode: RoadOptimizationMode = RoadOptimizationMode.BALANCED,
    val maxGradePercent: Float = 10f,
    val roadWidthM: Float = 8f,
    val avoidFaultZones: Boolean = true,
    val allowSwitchbacks: Boolean = true
)

data class RoadProfilePoint(
    val lat: Double,
    val lon: Double,
    val elevationM: Float,
    val distanceFromStartM: Double,
    val segmentGradePercent: Float
)

data class RoadAlignmentResult(
    val pathPoints: List<RoadProfilePoint>,
    val totalLength3DM: Double,
    val horizontalLengthM: Double,
    val straightDistanceM: Double,
    val sinuosityRatio: Double,
    val maxGradePercent: Double,
    val avgGradePercent: Double,
    val totalAscentM: Double,
    val totalDescentM: Double,
    val estimatedEarthworkM3: Double,
    val switchbackCount: Int,
    val faultCrossingsAvoided: Int,
    val suitabilityScorePercent: Int,
    val aiEngineeringSummaryFa: String,
    val aiRecommendationsFa: List<String>,
    val demSourceLabel: String
)

object OfflineRoadAlignmentEngine {

    // 16-connected neighborhood (8 cardinal/diagonal + 8 knight-moves for smoother grades & angles)
    private val DIRS = arrayOf(
        -1 to 0, -1 to 1, 0 to 1, 1 to 1,
        1 to 0, 1 to -1, 0 to -1, -1 to -1,
        -2 to 1, -1 to 2, 1 to 2, 2 to 1,
        2 to -1, 1 to -2, -1 to -2, -2 to -1
    )

    private data class Node(
        val cell: Int,
        val dir: Int,
        val gCost: Double,
        val fCost: Double
    ) : Comparable<Node> {
        override fun compareTo(other: Node): Int = fCost.compareTo(other.fCost)
    }

    fun optimizeAlignment(
        dem: DemGrid,
        start: LatLonPoint,
        end: LatLonPoint,
        config: RoadDesignConfig = RoadDesignConfig(),
        mapFeatures: List<FieldMapFeature> = emptyList()
    ): RoadAlignmentResult {
        val rows = dem.rows
        val cols = dem.cols
        val totalCells = rows * cols
        val sRow = dem.rowOfLat(start.lat)
        val sCol = dem.colOfLon(start.lon)
        val eRow = dem.rowOfLat(end.lat)
        val eCol = dem.colOfLon(end.lon)
        val startCell = sRow * cols + sCol
        val goalCell = eRow * cols + eCol

        val cellW = dem.cellWidthMeters().coerceAtLeast(2.0)
        val cellH = dem.cellHeightMeters().coerceAtLeast(2.0)

        // Precompute cross-slope ruggedness & geological hazard penalty per cell
        val crossSlopeMap = FloatArray(totalCells)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val zL = dem.elevationAtCell(r, (c - 1).coerceAtLeast(0))
                val zR = dem.elevationAtCell(r, (c + 1).coerceAtMost(cols - 1))
                val zU = dem.elevationAtCell((r - 1).coerceAtLeast(0), c)
                val zD = dem.elevationAtCell((r + 1).coerceAtMost(rows - 1), c)
                val dzdx = (zR - zL) / (2.0 * cellW)
                val dzdy = (zD - zU) / (2.0 * cellH)
                crossSlopeMap[r * cols + c] = hypot(dzdx, dzdy).toFloat()
            }
        }

        val hazardFeatures = if (config.avoidFaultZones) {
            mapFeatures.filter { f ->
                val txt = (f.name + " " + f.notes).lowercase()
                "گسل" in txt || "fault" in txt || "خرد" in txt || "لغزش" in txt || "slide" in txt
            }
        } else {
            emptyList()
        }

        val hazardPenalty = FloatArray(totalCells)
        if (hazardFeatures.isNotEmpty()) {
            val hazardRadiusM = max(40.0, cellW * 2.5)
            for (r in 0 until rows) {
                val lat = dem.latOfRow(r)
                for (c in 0 until cols) {
                    val lon = dem.lonOfCol(c)
                    var minDist = Double.MAX_VALUE
                    for (hf in hazardFeatures) {
                        for (pt in hf.coordinates) {
                            val d = GeoCalculator.haversineMeters(lat, lon, pt.lat, pt.lon)
                            if (d < minDist) minDist = d
                        }
                    }
                    if (minDist < hazardRadiusM) {
                        val factor = ((hazardRadiusM - minDist) / hazardRadiusM).toFloat()
                        hazardPenalty[r * cols + c] = 2.5f * factor
                    }
                }
            }
        }

        val dirAngles = DoubleArray(DIRS.size) { d ->
            atan2(DIRS[d].first.toDouble() * cellH, DIRS[d].second.toDouble() * cellW)
        }

        val distWeight: Double
        val gradeWeight: Double
        val cutFillWeight: Double
        val turnWeight: Double
        when (config.mode) {
            RoadOptimizationMode.BALANCED -> {
                distWeight = 1.0; gradeWeight = 2.6; cutFillWeight = 1.3; turnWeight = 0.45
            }
            RoadOptimizationMode.MIN_GRADE -> {
                distWeight = 0.72; gradeWeight = 4.6; cutFillWeight = 1.2; turnWeight = 0.25
            }
            RoadOptimizationMode.LOW_CUT_FILL -> {
                distWeight = 0.85; gradeWeight = 2.3; cutFillWeight = 3.2; turnWeight = 0.4
            }
            RoadOptimizationMode.SHORTEST -> {
                distWeight = 1.6; gradeWeight = 1.6; cutFillWeight = 0.6; turnWeight = 0.55
            }
        }

        // Heuristic distance in meters to goal cell
        fun heuristic(cell: Int): Double {
            val r = cell / cols
            val c = cell % cols
            val dr = (eRow - r) * cellH
            val dc = (eCol - c) * cellW
            return hypot(dr, dc) * distWeight
        }

        val gScore = DoubleArray(totalCells) { Double.POSITIVE_INFINITY }
        val cameFrom = IntArray(totalCells) { -1 }
        val dirOf = IntArray(totalCells) { -1 }
        val visited = BooleanArray(totalCells)

        val open = PriorityQueue<Node>()
        gScore[startCell] = 0.0
        open.add(Node(startCell, -1, 0.0, heuristic(startCell)))

        val maxGradeFrac = (config.maxGradePercent.coerceIn(2f, 25f) / 100.0)
        var expansions = 0
        val maxExpansions = totalCells * 8

        while (open.isNotEmpty() && expansions < maxExpansions) {
            val cur = open.poll() ?: break
            if (visited[cur.cell]) continue
            visited[cur.cell] = true
            expansions++

            if (cur.cell == goalCell) break

            val cr = cur.cell / cols
            val cc = cur.cell % cols
            val curZ = dem.elevationAtCell(cr, cc).toDouble()

            for (dIdx in DIRS.indices) {
                val (dr, dc) = DIRS[dIdx]
                val nr = cr + dr
                val nc = cc + dc
                if (nr !in 0 until rows || nc !in 0 until cols) continue
                val nextCell = nr * cols + nc
                if (visited[nextCell]) continue

                val horizDist = hypot(dr * cellH, dc * cellW)
                val nextZ = dem.elevationAtCell(nr, nc).toDouble()
                val dz = nextZ - curZ
                val gradeFrac = abs(dz) / horizDist.coerceAtLeast(1.0)

                val gradeRatio = gradeFrac / maxGradeFrac.coerceAtLeast(0.02)
                val gradePenalty = if (gradeRatio <= 1.0) {
                    gradeRatio.pow(2.0) * gradeWeight
                } else {
                    val excess = gradeRatio - 1.0
                    gradeWeight + (excess * excess * 18.0 + excess * 6.0) * gradeWeight
                }

                val avgCrossSlope = (crossSlopeMap[cur.cell] + crossSlopeMap[nextCell]) * 0.5
                val cutFillCost = avgCrossSlope * (config.roadWidthM / 8.0) * cutFillWeight

                val turnPenaltyFactor = if (cur.dir >= 0) {
                    var diff = abs(dirAngles[dIdx] - dirAngles[cur.dir])
                    if (diff > PI) diff = 2.0 * PI - diff
                    val turnNorm = diff / PI // 0..1
                    val switchbackScale = if (config.allowSwitchbacks) 1.0 else 2.6
                    if (turnNorm > 0.55) {
                        turnNorm * turnWeight * 2.2 * switchbackScale
                    } else {
                        turnNorm * turnWeight * switchbackScale
                    }
                } else 0.0

                val geoHazard = ((hazardPenalty[cur.cell] + hazardPenalty[nextCell]) * 0.5).toDouble()

                val stepCost = horizDist * (distWeight + gradePenalty + cutFillCost + geoHazard + turnPenaltyFactor)
                val tentativeG = cur.gCost + stepCost
                if (tentativeG < gScore[nextCell]) {
                    gScore[nextCell] = tentativeG
                    cameFrom[nextCell] = cur.cell
                    dirOf[nextCell] = dIdx
                    open.add(Node(nextCell, dIdx, tentativeG, tentativeG + heuristic(nextCell)))
                }
            }
        }

        // Reconstruct raw cell path
        val rawCells = mutableListOf<Int>()
        if (cameFrom[goalCell] != -1 || goalCell == startCell) {
            var curr = goalCell
            while (curr != -1) {
                rawCells += curr
                if (curr == startCell) break
                curr = cameFrom[curr]
            }
            rawCells.reverse()
        } else {
            rawCells += startCell
            rawCells += goalCell
        }

        val rawLatLon = buildList {
            add(start)
            for (i in 1 until rawCells.lastIndex) {
                val cell = rawCells[i]
                add(LatLonPoint(dem.latOfRow(cell / cols), dem.lonOfCol(cell % cols)))
            }
            if (rawCells.size > 1 || GeoCalculator.haversineMeters(start.lat, start.lon, end.lat, end.lon) > 1.0) {
                add(end)
            }
        }

        val smoothed = smoothAlignment(rawLatLon, dem, config.maxGradePercent)
        val profile = buildProfilePoints(smoothed, dem)
        return summarizeAlignment(profile, dem, start, end, config, hazardFeatures)
    }

    private fun smoothAlignment(
        points: List<LatLonPoint>,
        dem: DemGrid,
        maxGradePercent: Float
    ): List<LatLonPoint> {
        if (points.size <= 2) return points
        // One conservative Chaikin smoothing pass, preserving endpoints and skipping corners that spike grade
        val result = mutableListOf<LatLonPoint>()
        result += points.first()
        for (i in 1 until points.lastIndex) {
            val prev = points[i - 1]
            val cur = points[i]
            val next = points[i + 1]
            val avgLat = prev.lat * 0.22 + cur.lat * 0.56 + next.lat * 0.22
            val avgLon = prev.lon * 0.22 + cur.lon * 0.56 + next.lon * 0.22
            val zPrev = dem.sampleElevation(prev.lat, prev.lon)
            val zSmooth = dem.sampleElevation(avgLat, avgLon)
            val d = GeoCalculator.haversineMeters(prev.lat, prev.lon, avgLat, avgLon).coerceAtLeast(1.0)
            val g = abs(zSmooth - zPrev) / d * 100.0
            if (g <= maxGradePercent * 1.15) {
                result += LatLonPoint(avgLat, avgLon)
            } else {
                result += cur
            }
        }
        result += points.last()
        return result
    }

    private fun buildProfilePoints(points: List<LatLonPoint>, dem: DemGrid): List<RoadProfilePoint> {
        if (points.isEmpty()) return emptyList()
        val out = mutableListOf<RoadProfilePoint>()
        var cumDist = 0.0
        var prevZ = dem.sampleElevation(points.first().lat, points.first().lon)
        out += RoadProfilePoint(points.first().lat, points.first().lon, prevZ, 0.0, 0f)

        for (i in 1 until points.size) {
            val p0 = points[i - 1]
            val p1 = points[i]
            val d = GeoCalculator.haversineMeters(p0.lat, p0.lon, p1.lat, p1.lon)
            val z = dem.sampleElevation(p1.lat, p1.lon)
            cumDist += d
            val gradePct = if (d > 0.5) ((z - prevZ) / d * 100.0).toFloat() else 0f
            out += RoadProfilePoint(p1.lat, p1.lon, z, cumDist, gradePct)
            prevZ = z
        }
        return out
    }

    private fun summarizeAlignment(
        profile: List<RoadProfilePoint>,
        dem: DemGrid,
        start: LatLonPoint,
        end: LatLonPoint,
        config: RoadDesignConfig,
        hazardFeatures: List<FieldMapFeature>
    ): RoadAlignmentResult {
        var length3D = 0.0
        var horizLen = 0.0
        var ascent = 0.0
        var descent = 0.0
        var maxGrade = 0.0
        var gradeWeightedSum = 0.0
        var earthworkM3 = 0.0
        var switchbacks = 0

        val cellW = dem.cellWidthMeters().coerceAtLeast(5.0)
        for (i in 1 until profile.size) {
            val a = profile[i - 1]
            val b = profile[i]
            val dh = b.distanceFromStartM - a.distanceFromStartM
            val dz = (b.elevationM - a.elevationM).toDouble()
            horizLen += dh
            length3D += hypot(dh, dz)
            if (dz > 0) ascent += dz else descent += abs(dz)
            val absG = abs(b.segmentGradePercent.toDouble())
            if (absG > maxGrade) maxGrade = absG
            gradeWeightedSum += absG * dh

            // Estimate sidehill cut/fill prism area = 0.25 * sideSlope * W^2
            val zN = dem.sampleElevation(b.lat + 0.0001, b.lon)
            val zS = dem.sampleElevation(b.lat - 0.0001, b.lon)
            val sideSlope = (abs(zN - zS) / 22.0).coerceIn(0.02, 1.2)
            val prismArea = 0.25 * sideSlope * config.roadWidthM * config.roadWidthM
            earthworkM3 += prismArea * dh
        }

        // Count sharp directional turns (> 75 deg) representing switchback hairpins
        for (i in 1 until profile.lastIndex) {
            val p0 = profile[i - 1]
            val p1 = profile[i]
            val p2 = profile[i + 1]
            val b1 = atan2(p1.lat - p0.lat, p1.lon - p0.lon)
            val b2 = atan2(p2.lat - p1.lat, p2.lon - p1.lon)
            var dTheta = abs(b2 - b1)
            if (dTheta > PI) dTheta = 2.0 * PI - dTheta
            if (Math.toDegrees(dTheta) >= 70.0) {
                switchbacks++
            }
        }

        val straightDist = GeoCalculator.haversineMeters(start.lat, start.lon, end.lat, end.lon).coerceAtLeast(1.0)
        val sinuosity = (horizLen / straightDist).coerceAtLeast(1.0)
        val avgGrade = if (horizLen > 1.0) gradeWeightedSum / horizLen else 0.0

        val gradeOverLimit = (maxGrade - config.maxGradePercent).coerceAtLeast(0.0)
        val score = (96.0 - gradeOverLimit * 5.0 - (sinuosity - 1.0) * 14.0 - switchbacks * 1.5)
            .roundToInt()
            .coerceIn(42, 98)

        val recommendations = buildList {
            if (maxGrade <= config.maxGradePercent) {
                add("حداکثر شیب مسیر (${"%.1f".format(maxGrade)}%) کاملاً در محدوده مجاز طرح (${config.maxGradePercent.toInt()}%) قرار دارد.")
            } else {
                add("در یک قطعه کوهستانی شیب محلی به ${"%.1f".format(maxGrade)}% می‌رسد؛ اضافه کردن ترانشه برشی یا یک پیچ برگشتی توصیه می‌شود.")
            }
            if (switchbacks > 0) {
                add("برای کنترل شیب، تعداد $switchbacks پیچ برگشتی (Switchback) پیشنهاد شد؛ حداقل شعاع قوس را متناسب با عرض ${config.roadWidthM.toInt()} متر رعایت کنید.")
            }
            if (hazardFeatures.isNotEmpty() && config.avoidFaultZones) {
                add("حریم ${hazardFeatures.size} عارضه گسلی/ناپایدار نقشه در الگوریتم پرهیز مهندسی لحاظ شد.")
            }
            add("در نقاط عبور از دره‌های توپوگرافی، احداث آبرو (کالورت) و زهکش جانبی برای جلوگیری از شستشوی بستر جاده ضروری است.")
        }

        val summary = buildString {
            append("مسیر بهینه به طول ${"%.0f".format(length3D)} متر (ضریب پیچش ${"%.2f".format(sinuosity)}) ")
            append("با حداکثر شیب ${"%.1f".format(maxGrade)}% و اختلاف ارتفاع صعود/نزول +${"%.0f".format(ascent)}/-${"%.0f".format(descent)} متر ")
            append("روی مدل توپوگرافی (${dem.sourceLabel}) محاسبه شد.")
        }

        return RoadAlignmentResult(
            pathPoints = profile,
            totalLength3DM = length3D,
            horizontalLengthM = horizLen,
            straightDistanceM = straightDist,
            sinuosityRatio = sinuosity,
            maxGradePercent = maxGrade,
            avgGradePercent = avgGrade,
            totalAscentM = ascent,
            totalDescentM = descent,
            estimatedEarthworkM3 = earthworkM3,
            switchbackCount = switchbacks,
            faultCrossingsAvoided = hazardFeatures.size,
            suitabilityScorePercent = score,
            aiEngineeringSummaryFa = summary,
            aiRecommendationsFa = recommendations,
            demSourceLabel = dem.sourceLabel
        )
    }
}
