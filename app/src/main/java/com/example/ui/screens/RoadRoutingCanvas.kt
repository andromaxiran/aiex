package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.calc.DemGrid
import com.example.domain.calc.RoadAlignmentResult
import com.example.domain.model.FieldMapFeature
import com.example.domain.model.LatLonPoint
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

@Composable
fun DemTopographicCanvas(
    dem: DemGrid?,
    startPoint: LatLonPoint,
    endPoint: LatLonPoint,
    alignment: RoadAlignmentResult?,
    maxAllowedGradePct: Float,
    mapFeatures: List<FieldMapFeature>,
    onTapLocation: (LatLonPoint) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(270.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF1F2B24))
    ) {
        if (dem == null) {
            Text(
                text = "مدل ارتفاعی DEM در حال آماده‌سازی است...",
                color = Color.White,
                modifier = Modifier.align(Alignment.Center)
            )
            return@Box
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .testTag("dem_topo_canvas")
                .pointerInput(dem) {
                    detectTapGestures { offset ->
                        val u = (offset.x / size.width.coerceAtLeast(1)).toDouble().coerceIn(0.0, 1.0)
                        val v = (offset.y / size.height.coerceAtLeast(1)).toDouble().coerceIn(0.0, 1.0)
                        val lat = dem.maxLat - v * (dem.maxLat - dem.minLat)
                        val lon = dem.minLon + u * (dem.maxLon - dem.minLon)
                        onTapLocation(LatLonPoint(lat, lon))
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            val cols = dem.cols
            val rows = dem.rows
            val elevRange = (dem.maxElevM - dem.minElevM).coerceAtLeast(1f)
            val cellW = w / (cols - 1).coerceAtLeast(1)
            val cellH = h / (rows - 1).coerceAtLeast(1)

            // 1. Hypsometric DEM grid shading
            val step = maxOf(1, cols / 48)
            var r = 0
            while (r < rows - 1) {
                var c = 0
                while (c < cols - 1) {
                    val z = dem.elevationAtCell(r, c)
                    val norm = ((z - dem.minElevM) / elevRange).coerceIn(0f, 1f)
                    drawRect(
                        color = hypsometricColor(norm),
                        topLeft = Offset(c * cellW, r * cellH),
                        size = Size(cellW * step + 1.5f, cellH * step + 1.5f)
                    )
                    c += step
                }
                r += step
            }

            // 2. Topographic contour lines (isolines)
            val contourLevels = 10
            val contourColor = Color(0x663E2723)
            for (lvl in 1 until contourLevels) {
                val iso = dem.minElevM + (elevRange * lvl / contourLevels.toFloat())
                var rr = 0
                while (rr < rows - 1) {
                    val nr = (rr + step).coerceAtMost(rows - 1)
                    var cc = 0
                    while (cc < cols - 1) {
                        val nc = (cc + step).coerceAtMost(cols - 1)
                        val z00 = dem.elevationAtCell(rr, cc)
                        val z10 = dem.elevationAtCell(rr, nc)
                        val z01 = dem.elevationAtCell(nr, cc)
                        val z11 = dem.elevationAtCell(nr, nc)

                        val pts = mutableListOf<Offset>()
                        fun interp(va: Float, vb: Float, xa: Float, ya: Float, xb: Float, yb: Float) {
                            if ((va < iso && vb >= iso) || (vb < iso && va >= iso)) {
                                val t = ((iso - va) / (vb - va).let { if (abs(it) < 1e-4f) 1e-4f else it }).coerceIn(0f, 1f)
                                pts += Offset(xa + t * (xb - xa), ya + t * (yb - ya))
                            }
                        }
                        val x0 = cc * cellW
                        val x1 = nc * cellW
                        val y0 = rr * cellH
                        val y1 = nr * cellH
                        interp(z00, z10, x0, y0, x1, y0)
                        interp(z10, z11, x1, y0, x1, y1)
                        interp(z01, z11, x0, y1, x1, y1)
                        interp(z00, z01, x0, y0, x0, y1)

                        if (pts.size >= 2) {
                            drawLine(contourColor, pts[0], pts[1], strokeWidth = if (lvl % 2 == 0) 1.8f else 0.9f)
                        }
                        cc += step
                    }
                    rr += step
                }
            }

            fun toCanvasOffset(pt: LatLonPoint): Offset {
                val u = ((pt.lon - dem.minLon) / (dem.maxLon - dem.minLon).coerceAtLeast(1e-6)).toFloat()
                val v = ((dem.maxLat - pt.lat) / (dem.maxLat - dem.minLat).coerceAtLeast(1e-6)).toFloat()
                return Offset(u.coerceIn(0f, 1f) * w, v.coerceIn(0f, 1f) * h)
            }

            // 3. Fault / hazard features inside DEM bounds
            mapFeatures.forEach { feat ->
                val txt = (feat.name + " " + feat.notes).lowercase()
                val isHazard = "گسل" in txt || "fault" in txt || "خرد" in txt || "لغزش" in txt
                if (isHazard && feat.coordinates.isNotEmpty()) {
                    feat.coordinates.forEach { pt ->
                        if (dem.containsPoint(pt)) {
                            val o = toCanvasOffset(pt)
                            drawCircle(Color(0xCCE53935), radius = 7f, center = o)
                            drawCircle(Color.White, radius = 7f, center = o, style = Stroke(width = 2f))
                        }
                    }
                }
            }

            // 4. Straight reference dashed/subtle line vs Optimal AI Route
            val startOff = toCanvasOffset(startPoint)
            val endOff = toCanvasOffset(endPoint)

            if (alignment != null && alignment.pathPoints.size >= 2) {
                val fullPath = Path().apply {
                    val p0 = toCanvasOffset(LatLonPoint(alignment.pathPoints[0].lat, alignment.pathPoints[0].lon))
                    moveTo(p0.x, p0.y)
                    for (i in 1 until alignment.pathPoints.size) {
                        val pi = toCanvasOffset(LatLonPoint(alignment.pathPoints[i].lat, alignment.pathPoints[i].lon))
                        lineTo(pi.x, pi.y)
                    }
                }
                // Crisp outer casing for contrast over contours
                drawPath(
                    path = fullPath,
                    color = Color.White,
                    style = Stroke(width = 10f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                for (i in 1 until alignment.pathPoints.size) {
                    val a = alignment.pathPoints[i - 1]
                    val b = alignment.pathPoints[i]
                    val pA = toCanvasOffset(LatLonPoint(a.lat, a.lon))
                    val pB = toCanvasOffset(LatLonPoint(b.lat, b.lon))
                    val gAbs = abs(b.segmentGradePercent)
                    val segColor = when {
                        gAbs <= maxAllowedGradePct * 0.65f -> Color(0xFF00C853)
                        gAbs <= maxAllowedGradePct -> Color(0xFFFF9100)
                        else -> Color(0xFFD50000)
                    }
                    drawLine(
                        color = segColor,
                        start = pA,
                        end = pB,
                        strokeWidth = 6f,
                        cap = StrokeCap.Round
                    )
                }
            }

            // 5. Start (A) and End (B) pins
            drawCircle(Color.White, radius = 14f, center = startOff)
            drawCircle(Color(0xFF2E7D32), radius = 10f, center = startOff)

            drawCircle(Color.White, radius = 14f, center = endOff)
            drawCircle(Color(0xFFC62828), radius = 10f, center = endOff)
        }

        // Elevation range badge overlay
        SurfaceBadge(
            text = "ارتفاع DEM: ${dem.minElevM.toInt()} تا ${dem.maxElevM.toInt()} متر",
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp)
        )
    }
}

@Composable
private fun SurfaceBadge(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xBB102018))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun RoadElevationProfileCanvas(
    alignment: RoadAlignmentResult,
    modifier: Modifier = Modifier
) {
    val pts = alignment.pathPoints
    if (pts.size < 2) return
    val minZ = pts.minOf { it.elevationM }
    val maxZ = pts.maxOf { it.elevationM }
    val zRange = (maxZ - minZ).coerceAtLeast(10f)
    val maxDist = pts.last().distanceFromStartM.coerceAtLeast(1.0)
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "پروفیل طولی ارتفاع مسیر (Elevation Profile)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                "${minZ.toInt()}m تا ${maxZ.toInt()}m",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(125.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .testTag("road_elevation_profile_canvas")
        ) {
            val padL = 12f
            val padR = 12f
            val padT = 14f
            val padB = 14f
            val plotW = (size.width - padL - padR).coerceAtLeast(10f)
            val plotH = (size.height - padT - padB).coerceAtLeast(10f)

            for (i in 0..3) {
                val gy = padT + (plotH * i / 3f)
                drawLine(gridColor, Offset(padL, gy), Offset(padL + plotW, gy), strokeWidth = 1f)
            }

            val linePath = Path()
            val fillPath = Path()
            pts.forEachIndexed { idx, pt ->
                val x = padL + ((pt.distanceFromStartM / maxDist).toFloat() * plotW)
                val y = padT + plotH - (((pt.elevationM - minZ) / zRange) * plotH)
                if (idx == 0) {
                    linePath.moveTo(x, y)
                    fillPath.moveTo(x, padT + plotH)
                    fillPath.lineTo(x, y)
                } else {
                    linePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            fillPath.lineTo(padL + plotW, padT + plotH)
            fillPath.close()

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(lineColor.copy(alpha = 0.35f), lineColor.copy(alpha = 0.04f))
                )
            )
            drawPath(
                path = linePath,
                color = lineColor,
                style = Stroke(width = 4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

private fun hypsometricColor(norm: Float): Color {
    val t = norm.coerceIn(0f, 1f)
    return when {
        t < 0.25f -> lerpColor(Color(0xFF2E6F40), Color(0xFF7CB342), t / 0.25f)
        t < 0.55f -> lerpColor(Color(0xFF7CB342), Color(0xFFD7B86A), (t - 0.25f) / 0.30f)
        t < 0.82f -> lerpColor(Color(0xFFD7B86A), Color(0xFF8D6E63), (t - 0.55f) / 0.27f)
        else -> lerpColor(Color(0xFF8D6E63), Color(0xFFF5F5F5), (t - 0.82f) / 0.18f)
    }
}

private fun lerpColor(a: Color, b: Color, t: Float): Color {
    val f = t.coerceIn(0f, 1f)
    return Color(
        red = a.red + (b.red - a.red) * f,
        green = a.green + (b.green - a.green) * f,
        blue = a.blue + (b.blue - a.blue) * f,
        alpha = 1f
    )
}
