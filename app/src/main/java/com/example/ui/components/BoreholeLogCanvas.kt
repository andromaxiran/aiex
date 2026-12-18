package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import com.example.domain.model.BoreholeData
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

@Composable
fun BoreholeLogCanvas(
    borehole: BoreholeData,
    modifier: Modifier = Modifier
) {
    val effectiveDepth = maxOf(
        10f,
        borehole.totalDepthM,
        borehole.intervals.maxOfOrNull { it.toDepthM } ?: 0f,
        borehole.samples.maxOfOrNull { it.toDepthM } ?: 0f
    )
    val layerCount = max(borehole.intervals.size, borehole.samples.size)
    val dynamicHeightDp = (300f + layerCount * 48f).coerceIn(320f, 2400f).dp

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(dynamicHeightDp)
            .background(Color.White)
    ) {
        val totalDepth = effectiveDepth
        val topPad = 40f
        val bottomPad = 24f
        val usableH = (size.height - topPad - bottomPad).coerceAtLeast(100f)
        val colX = 95f
        val colW = 110f

        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.BLACK
                textSize = 24f
            }
            val smallPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.DKGRAY
                textSize = 20f
            }
            val borderPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.DKGRAY
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = 2f
            }
            val gridPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.parseColor("#ECEFF1")
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = 1.5f
            }
            nc.drawText("ستون لیتولوژی ${borehole.boreholeCode}", colX, 24f, textPaint)
            nc.drawText("نمودار عیار", colX + colW + 45f, 24f, textPaint)

            val targetTicks = (usableH / 85f).toInt().coerceIn(5, 25)
            val rawStep = totalDepth / targetTicks
            val step = when {
                rawStep <= 1f -> 1f
                rawStep <= 2f -> 2f
                rawStep <= 5f -> 5f
                rawStep <= 10f -> 10f
                rawStep <= 20f -> 20f
                rawStep <= 25f -> 25f
                rawStep <= 50f -> 50f
                else -> 100f
            }
            var d = 0f
            while (d <= totalDepth + 0.01f) {
                val y = topPad + (d / totalDepth) * usableH
                nc.drawText("${d.toInt()}m", 16f, y + 6f, smallPaint)
                nc.drawLine(colX - 8f, y, colX, y, borderPaint)
                nc.drawLine(colX + colW, y, size.width - 16f, y, gridPaint)
                d += step
            }

            borehole.intervals.forEach { iv ->
                val y1 = topPad + (iv.fromDepthM / totalDepth) * usableH
                val y2 = (topPad + (iv.toDepthM / totalDepth) * usableH).coerceAtLeast(y1 + 2f)
                val c = iv.colorHex.toInt()
                val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    style = android.graphics.Paint.Style.FILL
                    val sh = GeoSectionRenderer.createHatchShader(c, iv.hatchPattern)
                    if (sh != null) shader = sh else color = c
                }
                nc.drawRect(colX, y1, colX + colW, y2, fill)
                nc.drawRect(colX, y1, colX + colW, y2, borderPaint)
                nc.drawText(iv.rockName, colX + colW + 14f, (y1 + y2) / 2f + 6f, textPaint)
            }

            val maxGrade = (borehole.samples.maxOfOrNull { it.gradeValue } ?: 1f).coerceAtLeast(0.1f)
            val chartStartX = colX + colW + 130f
            val chartMaxW = (size.width - chartStartX - 30f).coerceAtLeast(60f)
            val barPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.parseColor("#FFB300")
                style = android.graphics.Paint.Style.FILL
            }
            borehole.samples.forEach { s ->
                val y1 = topPad + (s.fromDepthM / totalDepth) * usableH
                val y2 = (topPad + (s.toDepthM / totalDepth) * usableH).coerceAtLeast(y1 + 4f)
                val barW = (s.gradeValue / maxGrade) * chartMaxW
                nc.drawRect(chartStartX, y1 + 2f, chartStartX + barW, y2 - 2f, barPaint)
                nc.drawText("${s.gradeValue}", chartStartX + barW + 6f, (y1 + y2) / 2f + 6f, textPaint)
            }
        }
    }
}

@Composable
fun MultiBoreholeSectionCanvas(
    boreholes: List<BoreholeData>,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(260.dp)
            .background(Color(0xFFF5F7FA))
    ) {
        if (boreholes.isEmpty()) return@Canvas
        val minX = boreholes.minOf { it.eastingX }
        val maxX = boreholes.maxOf { it.eastingX }.let { if (it == minX) minX + 100.0 else it }
        val maxZ = boreholes.maxOf { it.elevationZ }
        val maxDepth = boreholes.maxOf { it.totalDepthM }.coerceAtLeast(50f)

        val padX = 65f
        val padY = 45f
        val usableW = size.width - 2 * padX
        val usableH = size.height - 2 * padY

        val sorted = boreholes.sortedBy { it.eastingX }
        val collars = sorted.map { bh ->
            val sx = padX + (((bh.eastingX - minX) / (maxX - minX)) * usableW).toFloat()
            val sy = padY + ((maxZ - bh.elevationZ) * 1.2).toFloat().coerceIn(0f, 60f)
            bh to Offset(sx, sy)
        }
        for (i in 0 until collars.lastIndex) {
            drawLine(Color(0xFF5D4037), collars[i].second, collars[i + 1].second, strokeWidth = 3f)
        }

        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            val txt = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.BLACK
                textSize = 24f
                isFakeBoldText = true
            }
            collars.forEach { (bh, start) ->
                val rad = Math.toRadians(bh.inclinationDeg.toDouble())
                val scaleD = usableH / (maxDepth + 30f)
                val dir = if (bh.azimuthDeg in 180f..360f) -1f else 1f
                val totalLen = bh.totalDepthM * scaleD

                nc.drawText("${bh.boreholeCode} (${bh.elevationZ.toInt()}m)", start.x - 28f, start.y - 12f, txt)

                if (bh.intervals.isEmpty()) {
                    val endX = start.x + dir * (totalLen * cos(rad)).toFloat()
                    val endY = start.y + (totalLen * sin(rad)).toFloat()
                    drawLine(Color(0xFF1565C0), start, Offset(endX, endY), strokeWidth = 8f)
                } else {
                    bh.intervals.forEach { iv ->
                        val sLen = iv.fromDepthM * scaleD
                        val eLen = iv.toDepthM * scaleD
                        val p1 = Offset(start.x + dir * (sLen * cos(rad)).toFloat(), start.y + (sLen * sin(rad)).toFloat())
                        val p2 = Offset(start.x + dir * (eLen * cos(rad)).toFloat(), start.y + (eLen * sin(rad)).toFloat())
                        drawLine(Color(iv.colorHex), p1, p2, strokeWidth = 14f)
                    }
                }
            }
        }
    }
}
