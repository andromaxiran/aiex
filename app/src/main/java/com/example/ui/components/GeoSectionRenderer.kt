package com.example.ui.components

import android.graphics.*
import com.example.data.local.entity.ProjectEntity
import com.example.domain.model.*
import kotlin.math.max

object GeoSectionRenderer {

    fun createHatchShader(baseColor: Int, pattern: HatchPattern): BitmapShader? {
        if (pattern == HatchPattern.SOLID) return null
        val size = 32
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(baseColor)

        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(145, 30, 30, 30)
            strokeWidth = 2f
            style = Paint.Style.STROKE
        }

        when (pattern) {
            HatchPattern.HORIZONTAL -> {
                c.drawLine(0f, 8f, size.toFloat(), 8f, p)
                c.drawLine(0f, 24f, size.toFloat(), 24f, p)
            }
            HatchPattern.BRICK -> {
                c.drawLine(0f, 16f, size.toFloat(), 16f, p)
                c.drawLine(0f, 31f, size.toFloat(), 31f, p)
                c.drawLine(16f, 0f, 16f, 16f, p)
                c.drawLine(0f, 16f, 0f, 32f, p)
            }
            HatchPattern.DOTS -> {
                p.style = Paint.Style.FILL
                c.drawCircle(8f, 8f, 2.2f, p)
                c.drawCircle(24f, 12f, 2.2f, p)
                c.drawCircle(14f, 25f, 2.2f, p)
                c.drawCircle(28f, 27f, 2.2f, p)
            }
            HatchPattern.CROSSES -> {
                c.drawLine(6f, 10f, 14f, 10f, p); c.drawLine(10f, 6f, 10f, 14f, p)
                c.drawLine(20f, 24f, 28f, 24f, p); c.drawLine(24f, 20f, 24f, 28f, p)
            }
            HatchPattern.DIAGONAL -> {
                c.drawLine(0f, size.toFloat(), size.toFloat(), 0f, p)
                c.drawLine(-16f, 16f, 16f, -16f, p)
                c.drawLine(16f, 48f, 48f, 16f, p)
            }
            HatchPattern.CROSS_HATCH -> {
                c.drawLine(0f, size.toFloat(), size.toFloat(), 0f, p)
                c.drawLine(0f, 0f, size.toFloat(), size.toFloat(), p)
            }
            HatchPattern.SOLID -> Unit
        }
        return BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    fun drawLayersAndStructures(
        canvas: Canvas,
        layers: List<GeoLayerItem>,
        structures: List<GeoStructureItem>,
        selectedLayerId: String? = null,
        showNodes: Boolean = false
    ) {
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = Color.parseColor("#212121")
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 22f
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }

        layers.filter { it.isVisible && it.points.size >= 2 }.forEach { layer ->
            val path = Path().apply {
                moveTo(layer.points.first().x, layer.points.first().y)
                for (i in 1 until layer.points.size) {
                    lineTo(layer.points[i].x, layer.points[i].y)
                }
                if (layer.points.size >= 3) close()
            }

            val fillColor = layer.colorHex.toInt()
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                val shader = createHatchShader(
                    Color.argb(200, Color.red(fillColor), Color.green(fillColor), Color.blue(fillColor)),
                    layer.hatchPattern
                )
                if (shader != null) {
                    this.shader = shader
                } else {
                    color = Color.argb(195, Color.red(fillColor), Color.green(fillColor), Color.blue(fillColor))
                }
            }

            if (layer.points.size >= 3) {
                canvas.drawPath(path, fillPaint)
            }
            strokePaint.color = if (layer.id == selectedLayerId) Color.parseColor("#FF6F00") else Color.parseColor("#212121")
            strokePaint.strokeWidth = if (layer.id == selectedLayerId) 4f else 2.2f
            canvas.drawPath(path, strokePaint)

            val cx = layer.points.map { it.x }.average().toFloat()
            val cy = layer.points.map { it.y }.average().toFloat()
            canvas.drawText("${layer.name} (${layer.dipAngleDeg.toInt()}°)", cx, cy, labelPaint)

            if (showNodes && layer.id == selectedLayerId) {
                val nodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#FF6F00")
                    style = Paint.Style.FILL
                }
                layer.points.forEach { pt ->
                    canvas.drawCircle(pt.x, pt.y, 10f, nodePaint)
                }
            }
        }

        structures.filter { it.isVisible && it.points.size >= 2 }.forEach { st ->
            val stColor = st.colorHex.toInt()
            val path = Path().apply {
                moveTo(st.points.first().x, st.points.first().y)
                for (i in 1 until st.points.size) {
                    lineTo(st.points[i].x, st.points[i].y)
                }
                if (st.kind == StructureKind.ALTERATION_ZONE || st.kind == StructureKind.MINERALIZATION_ZONE) {
                    close()
                }
            }

            if (st.kind == StructureKind.ALTERATION_ZONE || st.kind == StructureKind.MINERALIZATION_ZONE) {
                val zoneFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    val shader = createHatchShader(
                        Color.argb(110, Color.red(stColor), Color.green(stColor), Color.blue(stColor)),
                        HatchPattern.CROSS_HATCH
                    )
                    this.shader = shader
                }
                canvas.drawPath(path, zoneFill)
                val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = stColor
                    strokeWidth = 3f
                    pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
                }
                canvas.drawPath(path, border)
            } else {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = stColor
                    strokeWidth = 4.5f
                    if (st.kind.name.contains("FAULT")) {
                        pathEffect = DashPathEffect(floatArrayOf(18f, 8f), 0f)
                    }
                }
                canvas.drawPath(path, p)
            }

            val lx = st.points.first().x
            val ly = st.points.first().y - 10f
            val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = stColor
                textSize = 20f
                isFakeBoldText = true
            }
            canvas.drawText(st.name, lx, ly, txt)
        }
    }

    /**
     * شیت مهندسی مستقل برای ترسیم مقطع و لایه‌های زمین‌شناسی (بدون اختلاط با لاگ گمانه)
     */
    fun drawSectionSheet(
        canvas: Canvas,
        width: Float,
        height: Float,
        project: ProjectEntity,
        layers: List<GeoLayerItem>,
        structures: List<GeoStructureItem>
    ) {
        canvas.drawColor(Color.WHITE)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#263238")
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRect(20f, 20f, width - 20f, height - 20f, borderPaint)

        val headerHeight = 95f
        canvas.drawLine(20f, 20f + headerHeight, width - 20f, 20f + headerHeight, borderPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0D47A1")
            textSize = 24f
            isFakeBoldText = true
        }
        val infoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#37474F")
            textSize = 15f
        }
        canvas.drawText("گزارش مقطع زمین‌شناسی زمین‌لایه | پروژه: ${project.name}", 45f, 58f, titlePaint)
        canvas.drawText(
            "منطقه: ${project.regionName}   |   مقیاس: 1:${project.scaleDenominator}   |   آزیموت مقطع: ${project.sectionAzimuthDeg}°   |   تعداد لایه: ${layers.size}",
            45f, 92f, infoPaint
        )

        canvas.save()
        canvas.clipRect(22f, 118f, width - 22f, height - 115f)
        canvas.translate(30f, 125f)
        val gridPaint = Paint().apply {
            color = Color.parseColor("#ECEFF1")
            strokeWidth = 1f
        }
        for (gx in 0..width.toInt() step 50) {
            canvas.drawLine(gx.toFloat(), 0f, gx.toFloat(), height - 240f, gridPaint)
        }
        for (gy in 0..(height - 240).toInt() step 50) {
            canvas.drawLine(0f, gy.toFloat(), width - 60f, gy.toFloat(), gridPaint)
        }
        drawLayersAndStructures(canvas, layers, structures)
        canvas.restore()

        val legendTop = height - 110f
        canvas.drawLine(20f, legendTop, width - 20f, legendTop, borderPaint)
        canvas.drawText("راهنمای واحدهای زمین‌شناسی و ساختارها:", 40f, legendTop + 26f, infoPaint)
        var lx = 40f
        var ly = legendTop + 42f
        layers.take(8).forEach { layer ->
            if (lx + 220f > width - 30f) {
                lx = 40f
                ly += 30f
            }
            val swatch = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = layer.colorHex.toInt()
                style = Paint.Style.FILL
            }
            canvas.drawRect(lx, ly, lx + 24f, ly + 20f, swatch)
            canvas.drawRect(lx, ly, lx + 24f, ly + 20f, borderPaint)
            canvas.drawText("${layer.name} (${layer.rockTypeName})", lx + 30f, ly + 15f, infoPaint)
            lx += 230f
        }
    }

    /**
     * شیت مهندسی مستقل برای گزارش گرافیکی و جدول لاگ یک گمانه
     */
    fun drawBoreholeLogSheet(
        canvas: Canvas,
        width: Float,
        height: Float,
        project: ProjectEntity,
        borehole: BoreholeData
    ) {
        canvas.drawColor(Color.WHITE)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#263238")
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        canvas.drawRect(20f, 20f, width - 20f, height - 20f, borderPaint)
        canvas.drawLine(20f, 110f, width - 20f, 110f, borderPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#00695C")
            textSize = 24f
            isFakeBoldText = true
        }
        val infoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#263238")
            textSize = 15f
        }
        val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#37474F")
            textSize = 13f
        }

        canvas.drawText("گزارش لاگ گرافیکی گمانه ${borehole.boreholeCode} | پروژه: ${project.name}", 42f, 56f, titlePaint)
        canvas.drawText(
            "مختصات دهانه: X=${borehole.eastingX}, Y=${borehole.northingY}, Z=${borehole.elevationZ}   |   عمق کل: ${borehole.totalDepthM}m   |   زاویه: ${borehole.inclinationDeg}°   |   آزیموت: ${borehole.azimuthDeg}°",
            42f, 90f, infoPaint
        )

        val topY = 160f
        val chartH = height - 220f
        val totalDepth = maxOf(
            10f,
            borehole.totalDepthM,
            borehole.intervals.maxOfOrNull { it.toDepthM } ?: 0f,
            borehole.samples.maxOfOrNull { it.toDepthM } ?: 0f
        )
        val colX = 110f
        val colW = 120f

        canvas.drawText("عمق (m)", 42f, topY - 16f, infoPaint)
        canvas.drawText("ستون لیتولوژی", colX + 10f, topY - 16f, infoPaint)
        canvas.drawText("نمودار عیار نمونه‌ها", colX + colW + 170f, topY - 16f, infoPaint)

        val step = (totalDepth / 6f).coerceAtLeast(10f)
        var d = 0f
        while (d <= totalDepth + 0.01f) {
            val y = topY + (d / totalDepth) * chartH
            canvas.drawText("${d.toInt()}m", 46f, y + 5f, smallPaint)
            canvas.drawLine(colX - 10f, y, colX, y, borderPaint)
            d += step
        }

        borehole.intervals.forEach { iv ->
            val y1 = topY + (iv.fromDepthM / totalDepth) * chartH
            val y2 = topY + (iv.toDepthM / totalDepth) * chartH
            val c = iv.colorHex.toInt()
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                val sh = createHatchShader(c, iv.hatchPattern)
                if (sh != null) shader = sh else color = c
            }
            canvas.drawRect(colX, y1, colX + colW, y2, fill)
            canvas.drawRect(colX, y1, colX + colW, y2, borderPaint)
            val label = "${iv.rockName} (${iv.fromDepthM}-${iv.toDepthM}m)"
            canvas.drawText(label, colX + colW + 14f, (y1 + y2) / 2f + 5f, smallPaint)
        }

        val maxGrade = (borehole.samples.maxOfOrNull { it.gradeValue } ?: 1f).coerceAtLeast(0.1f)
        val barStartX = colX + colW + 210f
        val barMaxW = (width - barStartX - 180f).coerceAtLeast(120f)
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFB300")
            style = Paint.Style.FILL
        }
        borehole.samples.forEach { s ->
            val y1 = topY + (s.fromDepthM / totalDepth) * chartH
            val y2 = topY + (s.toDepthM / totalDepth) * chartH
            val bw = (s.gradeValue / maxGrade) * barMaxW
            canvas.drawRect(barStartX, y1 + 2f, barStartX + bw, y2 - 2f, barPaint)
            canvas.drawRect(barStartX, y1 + 2f, barStartX + bw, y2 - 2f, borderPaint)
            canvas.drawText("${s.sampleCode}: ${s.elementName}=${s.gradeValue}", barStartX + bw + 8f, (y1 + y2) / 2f + 5f, smallPaint)
        }
    }
}
