package com.example.export

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.data.local.entity.ProjectEntity
import com.example.domain.model.*
import com.example.ui.components.GeoSectionRenderer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object GeoExporter {

    private fun exportDir(context: Context): File {
        val dir = File(context.filesDir, "exports")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun timestamp(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    fun exportPng(
        context: Context,
        project: ProjectEntity,
        layers: List<GeoLayerItem>,
        structures: List<GeoStructureItem>,
        boreholes: List<BoreholeData>
    ): File {
        val width = 1600
        val height = 1000
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        GeoSectionRenderer.drawFullEngineeringSheet(
            canvas = canvas,
            width = width.toFloat(),
            height = height.toFloat(),
            project = project,
            layers = layers,
            structures = structures,
            boreholes = boreholes
        )
        val file = File(exportDir(context), "GeoLayer_${project.id}_${timestamp()}.png")
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        return file
    }

    fun exportPdf(
        context: Context,
        project: ProjectEntity,
        layers: List<GeoLayerItem>,
        structures: List<GeoStructureItem>,
        boreholes: List<BoreholeData>
    ): File {
        val doc = PdfDocument()
        val pageWidth = 1120
        val pageHeight = 790
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = doc.startPage(pageInfo)

        GeoSectionRenderer.drawFullEngineeringSheet(
            canvas = page.canvas,
            width = pageWidth.toFloat(),
            height = pageHeight.toFloat(),
            project = project,
            layers = layers,
            structures = structures,
            boreholes = boreholes
        )
        doc.finishPage(page)

        if (boreholes.isNotEmpty()) {
            val page2Info = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 2).create()
            val page2 = doc.startPage(page2Info)
            val c = page2.canvas
            c.drawColor(Color.WHITE)
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0D47A1")
                textSize = 22f
                isFakeBoldText = true
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 14f
            }
            c.drawText("گزارش فنی گمانه‌های پروژه: ${project.name}", 60f, 55f, titlePaint)
            var y = 100f
            boreholes.forEach { bh ->
                if (y > pageHeight - 60f) return@forEach
                c.drawText(
                    "گمانه ${bh.boreholeCode} | X=${bh.eastingX}, Y=${bh.northingY}, Z=${bh.elevationZ} | عمق=${bh.totalDepthM}m | زاویه=${bh.inclinationDeg}° | آزیموت=${bh.azimuthDeg}°",
                    60f, y, bodyPaint
                )
                y += 26f
                bh.intervals.forEach { iv ->
                    if (y > pageHeight - 40f) return@forEach
                    c.drawText(
                        "   • ${iv.fromDepthM}m تا ${iv.toDepthM}m : ${iv.rockName} (${iv.description})",
                        80f, y, bodyPaint
                    )
                    y += 20f
                }
                bh.samples.forEach { s ->
                    if (y > pageHeight - 40f) return@forEach
                    c.drawText(
                        "   ★ نمونه ${s.sampleCode} [${s.fromDepthM}-${s.toDepthM}m]: ${s.elementName} = ${s.gradeValue}",
                        80f, y, bodyPaint
                    )
                    y += 20f
                }
                y += 14f
            }
            doc.finishPage(page2)
        }

        val file = File(exportDir(context), "GeoLayer_${project.id}_${timestamp()}.pdf")
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun exportSvg(
        context: Context,
        project: ProjectEntity,
        layers: List<GeoLayerItem>,
        structures: List<GeoStructureItem>
    ): File {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append("\n")
        sb.append("""<svg xmlns="http://www.w3.org/2000/svg" width="1200" height="800" viewBox="0 0 1200 800">""").append("\n")
        sb.append("""  <rect width="1200" height="800" fill="#FAFAFA"/>""").append("\n")
        sb.append("""  <text x="40" y="36" font-size="20" font-family="sans-serif" fill="#0D47A1">GeoLayer - ${escapeXml(project.name)} (1:${project.scaleDenominator})</text>""").append("\n")

        layers.filter { it.isVisible && it.points.size >= 3 }.forEach { layer ->
            val hex = String.format("#%06X", (0xFFFFFF and layer.colorHex.toInt()))
            val pts = layer.points.joinToString(" ") { "${it.x},${it.y}" }
            sb.append("""  <polygon points="$pts" fill="$hex" fill-opacity="0.72" stroke="#212121" stroke-width="2"/>""").append("\n")
            val cx = layer.points.map { it.x }.average()
            val cy = layer.points.map { it.y }.average()
            sb.append("""  <text x="$cx" y="$cy" font-size="13" fill="#000000" text-anchor="middle">${escapeXml(layer.name)} (${layer.dipAngleDeg}°)</text>""").append("\n")
        }

        structures.filter { it.isVisible && it.points.size >= 2 }.forEach { st ->
            val hex = String.format("#%06X", (0xFFFFFF and st.colorHex.toInt()))
            val pts = st.points.joinToString(" ") { "${it.x},${it.y}" }
            val dash = if (st.kind.name.contains("FAULT")) """stroke-dasharray="10,5" """ else ""
            if (st.kind == StructureKind.ALTERATION_ZONE || st.kind == StructureKind.MINERALIZATION_ZONE) {
                sb.append("""  <polygon points="$pts" fill="$hex" fill-opacity="0.35" stroke="$hex" stroke-width="2" stroke-dasharray="6,4"/>""").append("\n")
            } else {
                sb.append("""  <polyline points="$pts" fill="none" stroke="$hex" stroke-width="3" $dash/>""").append("\n")
            }
        }

        sb.append("</svg>")
        val file = File(exportDir(context), "GeoLayer_${project.id}_${timestamp()}.svg")
        file.writeText(sb.toString(), Charsets.UTF_8)
        return file
    }

    fun exportCsv(
        context: Context,
        project: ProjectEntity,
        layers: List<GeoLayerItem>,
        boreholes: List<BoreholeData>
    ): File {
        val sb = StringBuilder()
        sb.append('\uFEFF')
        sb.append("بخش,شناسه/نام,سنگ/نوع,ضخامت(m),عمق رویه(m),شیب(deg),امتداد(deg),توضیحات\n")
        layers.forEach {
            sb.append("لایه,\"${it.name}\",\"${it.rockTypeName}\",${it.thicknessMeters},${it.topDepthMeters},${it.dipAngleDeg},${it.strikeAzimuthDeg},\"${it.notes}\"\n")
        }
        sb.append("\nگمانه,X,Y,Z,عمق کل(m),زاویه(deg),آزیموت(deg),بازه لیتولوژی/نمونه\n")
        boreholes.forEach { b ->
            b.intervals.forEach { iv ->
                sb.append("\"${b.boreholeCode}\",${b.eastingX},${b.northingY},${b.elevationZ},${b.totalDepthM},${b.inclinationDeg},${b.azimuthDeg},\"${iv.fromDepthM}-${iv.toDepthM}m: ${iv.rockName}\"\n")
            }
            b.samples.forEach { s ->
                sb.append("\"${b.boreholeCode}\",${b.eastingX},${b.northingY},${b.elevationZ},${b.totalDepthM},${b.inclinationDeg},${b.azimuthDeg},\"نمونه ${s.sampleCode} (${s.fromDepthM}-${s.toDepthM}m): ${s.elementName}=${s.gradeValue}\"\n")
            }
        }
        val file = File(exportDir(context), "GeoLayer_${project.id}_${timestamp()}.csv")
        file.writeText(sb.toString(), Charsets.UTF_8)
        return file
    }

    fun exportDxf(
        context: Context,
        project: ProjectEntity,
        layers: List<GeoLayerItem>,
        structures: List<GeoStructureItem>
    ): File {
        val sb = StringBuilder()
        fun addPair(code: Int, value: Any) {
            sb.append(code).append('\n').append(value).append('\n')
        }
        addPair(0, "SECTION"); addPair(2, "HEADER"); addPair(0, "ENDSEC")
        addPair(0, "SECTION"); addPair(2, "ENTITIES")

        layers.filter { it.isVisible && it.points.size >= 2 }.forEach { layer ->
            addPair(0, "LWPOLYLINE")
            addPair(8, layer.name.replace(" ", "_"))
            addPair(90, layer.points.size)
            addPair(70, 1)
            layer.points.forEach { p ->
                addPair(10, p.x.toDouble())
                addPair(20, (800f - p.y).toDouble())
            }
        }

        structures.filter { it.isVisible && it.points.size >= 2 }.forEach { st ->
            addPair(0, "LWPOLYLINE")
            addPair(8, st.kind.name)
            addPair(90, st.points.size)
            addPair(70, if (st.kind == StructureKind.ALTERATION_ZONE || st.kind == StructureKind.MINERALIZATION_ZONE) 1 else 0)
            st.points.forEach { p ->
                addPair(10, p.x.toDouble())
                addPair(20, (800f - p.y).toDouble())
            }
        }

        addPair(0, "ENDSEC")
        addPair(0, "EOF")

        val file = File(exportDir(context), "GeoLayer_${project.id}_${timestamp()}.dxf")
        file.writeText(sb.toString(), Charsets.UTF_8)
        return file
    }

    fun exportProjectBackupJson(
        context: Context,
        project: ProjectEntity,
        layers: List<GeoLayerItem>,
        structures: List<GeoStructureItem>,
        boreholes: List<BoreholeData>
    ): File {
        val root = JSONObject().apply {
            put("app", "GeoLayer")
            put("version", "1.0")
            put("projectName", project.name)
            put("regionName", project.regionName)
            put("description", project.description)
            put("scaleDenominator", project.scaleDenominator)
            put("layers", JSONArray().apply {
                layers.forEach { l ->
                    put(JSONObject().apply {
                        put("name", l.name)
                        put("rock", l.rockTypeName)
                        put("color", l.colorHex)
                        put("hatch", l.hatchPattern.name)
                        put("thickness", l.thicknessMeters)
                        put("topDepth", l.topDepthMeters)
                        put("dip", l.dipAngleDeg)
                        put("strike", l.strikeAzimuthDeg)
                        put("points", GeoJsonCodec.encodePoints(l.points))
                    })
                }
            })
            put("structures", JSONArray().apply {
                structures.forEach { s ->
                    put(JSONObject().apply {
                        put("name", s.name)
                        put("kind", s.kind.name)
                        put("color", s.colorHex)
                        put("dip", s.dipAngleDeg)
                        put("points", GeoJsonCodec.encodePoints(s.points))
                    })
                }
            })
            put("boreholes", JSONArray().apply {
                boreholes.forEach { b ->
                    put(JSONObject().apply {
                        put("code", b.boreholeCode)
                        put("x", b.eastingX)
                        put("y", b.northingY)
                        put("z", b.elevationZ)
                        put("depth", b.totalDepthM)
                        put("inc", b.inclinationDeg)
                        put("az", b.azimuthDeg)
                        put("intervals", GeoJsonCodec.encodeIntervals(b.intervals))
                        put("samples", GeoJsonCodec.encodeSamples(b.samples))
                    })
                }
            })
        }
        val file = File(exportDir(context), "GeoLayer_Backup_${project.id}_${timestamp()}.json")
        file.writeText(root.toString(2), Charsets.UTF_8)
        return file
    }

    fun shareFile(context: Context, file: File, mimeType: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "اشتراک‌گذاری فایل GeoLayer"))
    }

    private fun escapeXml(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
