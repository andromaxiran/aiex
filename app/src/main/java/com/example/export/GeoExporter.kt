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
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object GeoExporter {

    private fun exportDir(context: Context): File {
        val dir = File(context.filesDir, "exports")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun timestamp(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    // ========== 1. خروجی‌های مستقل مقطع زمین‌شناسی و لایه‌ها ==========

    fun exportSectionPng(
        context: Context,
        project: ProjectEntity,
        layers: List<GeoLayerItem>,
        structures: List<GeoStructureItem>
    ): File {
        val width = 1600
        val height = 1000
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        GeoSectionRenderer.drawSectionSheet(
            canvas = canvas,
            width = width.toFloat(),
            height = height.toFloat(),
            project = project,
            layers = layers,
            structures = structures
        )
        val file = File(exportDir(context), "GeoLayer_Section_${project.id}_${timestamp()}.png")
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        return file
    }

    fun exportSectionPdf(
        context: Context,
        project: ProjectEntity,
        layers: List<GeoLayerItem>,
        structures: List<GeoStructureItem>
    ): File {
        val doc = PdfDocument()
        val pageWidth = 1120
        val pageHeight = 790
        val page1 = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create())
        GeoSectionRenderer.drawSectionSheet(
            canvas = page1.canvas,
            width = pageWidth.toFloat(),
            height = pageHeight.toFloat(),
            project = project,
            layers = layers,
            structures = structures
        )
        doc.finishPage(page1)

        if (layers.isNotEmpty() || structures.isNotEmpty()) {
            val page2 = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 2).create())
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
            c.drawText("جدول مشخصات مهندسی لایه‌ها و ساختارها - ${project.name}", 55f, 55f, titlePaint)
            var y = 100f
            layers.forEachIndexed { idx, l ->
                if (y > pageHeight - 60f) return@forEachIndexed
                c.drawText(
                    "${idx + 1}. ${l.name} | سنگ: ${l.rockTypeName} | ضخامت: ${l.thicknessMeters}m | عمق: ${l.topDepthMeters}m | شیب: ${l.dipAngleDeg}° | امتداد: ${l.strikeAzimuthDeg}°",
                    55f, y, bodyPaint
                )
                y += 24f
            }
            if (structures.isNotEmpty()) {
                y += 14f
                c.drawText("ساختارهای زمین‌شناسی (گسل‌ها / چین‌ها / دگرسانی):", 55f, y, titlePaint)
                y += 26f
                structures.forEachIndexed { idx, st ->
                    if (y > pageHeight - 50f) return@forEachIndexed
                    c.drawText(
                        "${idx + 1}. ${st.name} | نوع: ${st.kind.titleFa} | شیب: ${st.dipAngleDeg}°",
                        55f, y, bodyPaint
                    )
                    y += 22f
                }
            }
            doc.finishPage(page2)
        }

        val file = File(exportDir(context), "GeoLayer_Section_${project.id}_${timestamp()}.pdf")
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
        val file = File(exportDir(context), "GeoLayer_Section_${project.id}_${timestamp()}.svg")
        file.writeText(sb.toString(), Charsets.UTF_8)
        return file
    }

    fun exportLayersCsv(
        context: Context,
        project: ProjectEntity,
        layers: List<GeoLayerItem>,
        structures: List<GeoStructureItem>
    ): File {
        val sb = StringBuilder()
        sb.append('\uFEFF')
        sb.append("نوع,نام,سنگ/ساختار,ضخامت(m),عمق رویه(m),شیب(deg),امتداد(deg),توضیحات\n")
        layers.forEach {
            sb.append("لایه,\"${it.name}\",\"${it.rockTypeName}\",${it.thicknessMeters},${it.topDepthMeters},${it.dipAngleDeg},${it.strikeAzimuthDeg},\"${it.notes}\"\n")
        }
        structures.forEach {
            sb.append("ساختار,\"${it.name}\",\"${it.kind.titleFa}\",0,0,${it.dipAngleDeg},0,\"\"\n")
        }
        val file = File(exportDir(context), "GeoLayer_Layers_${project.id}_${timestamp()}.csv")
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

        val file = File(exportDir(context), "GeoLayer_Section_${project.id}_${timestamp()}.dxf")
        file.writeText(sb.toString(), Charsets.UTF_8)
        return file
    }

    // ========== 2. خروجی‌های مستقل لاگ گمانه و عیار ==========

    fun exportBoreholesPdf(
        context: Context,
        project: ProjectEntity,
        boreholes: List<BoreholeData>
    ): File {
        val doc = PdfDocument()
        val pageWidth = 1120
        val pageHeight = 790

        if (boreholes.isEmpty()) {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create())
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 20f }
            page.canvas.drawColor(Color.WHITE)
            page.canvas.drawText("هیچ گمانه‌ای برای پروژه ${project.name} ثبت نشده است.", 60f, 90f, p)
            doc.finishPage(page)
        } else {
            boreholes.forEachIndexed { idx, bh ->
                val page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, idx + 1).create())
                GeoSectionRenderer.drawBoreholeLogSheet(
                    canvas = page.canvas,
                    width = pageWidth.toFloat(),
                    height = pageHeight.toFloat(),
                    project = project,
                    borehole = bh
                )
                doc.finishPage(page)
            }
        }

        val file = File(exportDir(context), "GeoLayer_Boreholes_${project.id}_${timestamp()}.pdf")
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun exportBoreholeLogPng(
        context: Context,
        project: ProjectEntity,
        borehole: BoreholeData
    ): File {
        val width = 1400
        val height = 1000
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        GeoSectionRenderer.drawBoreholeLogSheet(
            canvas = canvas,
            width = width.toFloat(),
            height = height.toFloat(),
            project = project,
            borehole = borehole
        )
        val file = File(exportDir(context), "GeoLayer_Log_${borehole.boreholeCode}_${timestamp()}.png")
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        return file
    }

    fun exportBoreholesCsv(
        context: Context,
        project: ProjectEntity,
        boreholes: List<BoreholeData>
    ): File {
        val sb = StringBuilder()
        sb.append('\uFEFF')
        sb.append("کد گمانه,X,Y,Z,عمق کل(m),زاویه(deg),آزیموت(deg),نوع رکورد,از عمق(m),تا عمق(m),نام سنگ / کد نمونه,عنصر / توضیحات,عیار\n")
        boreholes.forEach { b ->
            b.intervals.forEach { iv ->
                sb.append("\"${b.boreholeCode}\",${b.eastingX},${b.northingY},${b.elevationZ},${b.totalDepthM},${b.inclinationDeg},${b.azimuthDeg},لیتولوژی,${iv.fromDepthM},${iv.toDepthM},\"${iv.rockName}\",\"${iv.description}\",\n")
            }
            b.samples.forEach { s ->
                sb.append("\"${b.boreholeCode}\",${b.eastingX},${b.northingY},${b.elevationZ},${b.totalDepthM},${b.inclinationDeg},${b.azimuthDeg},نمونه عیار,${s.fromDepthM},${s.toDepthM},\"${s.sampleCode}\",\"${s.elementName}\",${s.gradeValue}\n")
            }
            if (b.intervals.isEmpty() && b.samples.isEmpty()) {
                sb.append("\"${b.boreholeCode}\",${b.eastingX},${b.northingY},${b.elevationZ},${b.totalDepthM},${b.inclinationDeg},${b.azimuthDeg},دهانه گمانه,0,0,\"\",\"\",\n")
            }
        }
        val file = File(exportDir(context), "GeoLayer_Boreholes_${project.id}_${timestamp()}.csv")
        file.writeText(sb.toString(), Charsets.UTF_8)
        return file
    }

    // ========== 3. پشتیبان‌گیری کامل پروژه ==========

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

    // ========== 4. خروجی نقشه میدانی (GeoJSON / KML) ==========

    fun exportFieldMapGeoJson(
        context: Context,
        project: ProjectEntity,
        features: List<FieldMapFeature>,
        fileTag: String? = null
    ): File {
        val featureArray = JSONArray()
        features.forEach { f ->
            if (f.coordinates.isEmpty()) return@forEach
            val geometry = JSONObject().apply {
                when (f.type) {
                    MapFeatureType.POINT -> {
                        put("type", "Point")
                        put("coordinates", JSONArray().apply {
                            put(f.coordinates.first().lon)
                            put(f.coordinates.first().lat)
                        })
                    }
                    MapFeatureType.POLYLINE, MapFeatureType.TRACK -> {
                        put("type", "LineString")
                        put("coordinates", JSONArray().apply {
                            f.coordinates.forEach { p ->
                                put(JSONArray().apply { put(p.lon); put(p.lat) })
                            }
                        })
                    }
                    MapFeatureType.POLYGON -> {
                        put("type", "Polygon")
                        val ring = JSONArray().apply {
                            f.coordinates.forEach { p ->
                                put(JSONArray().apply { put(p.lon); put(p.lat) })
                            }
                            if (f.coordinates.size >= 3) {
                                val first = f.coordinates.first()
                                put(JSONArray().apply { put(first.lon); put(first.lat) })
                            }
                        }
                        put("coordinates", JSONArray().apply { put(ring) })
                    }
                }
            }
            val props = JSONObject().apply {
                put("name", f.name)
                put("featureType", f.type.name)
                put("color", String.format("#%06X", 0xFFFFFF and f.colorHex.toInt()))
                put("notes", f.notes)
                put("photoCount", f.photoPaths.size)
            }
            featureArray.put(JSONObject().apply {
                put("type", "Feature")
                put("properties", props)
                put("geometry", geometry)
            })
        }
        val root = JSONObject().apply {
            put("type", "FeatureCollection")
            put("name", project.name)
            put("features", featureArray)
        }
        val suffix = fileTag?.let { "_${sanitizeFileName(it)}" }.orEmpty()
        val file = File(exportDir(context), "ZaminLayeh_Map_${project.id}${suffix}_${timestamp()}.geojson")
        file.writeText(root.toString(2), Charsets.UTF_8)
        return file
    }

    fun exportFieldMapKml(
        context: Context,
        project: ProjectEntity,
        features: List<FieldMapFeature>,
        fileTag: String? = null
    ): File {
        val suffix = fileTag?.let { "_${sanitizeFileName(it)}" }.orEmpty()
        val file = File(exportDir(context), "ZaminLayeh_Map_${project.id}${suffix}_${timestamp()}.kml")
        file.writeText(buildKmlString(project, features, includeKmzPhotoRefs = false), Charsets.UTF_8)
        return file
    }

    fun exportRoadAlignmentKml(
        context: Context,
        project: ProjectEntity,
        result: com.example.domain.calc.RoadAlignmentResult,
        routeName: String
    ): File {
        val safeName = routeName.ifBlank { "مسیر بهینه راهسازی" }
        val file = File(exportDir(context), "ZaminLayeh_Road_${project.id}_${sanitizeFileName(safeName)}_${timestamp()}.kml")
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append("\n")
        sb.append("""<kml xmlns="http://www.opengis.net/kml/2.2">""").append("\n")
        sb.append("  <Document>\n")
        sb.append("    <name>${escapeXml(safeName)} - ${escapeXml(project.name)}</name>\n")
        sb.append(
            """    <Style id="roadRouteStyle"><LineStyle><color>ff0098ff</color><width>5</width></LineStyle></Style>"""
        ).append("\n")

        if (result.pathPoints.isNotEmpty()) {
            val startPt = result.pathPoints.first()
            val endPt = result.pathPoints.last()
            sb.append("    <Placemark>\n")
            sb.append("      <name>نقطه شروع (A)</name>\n")
            sb.append("      <description>ارتفاع DEM: ${"%.1f".format(startPt.elevationM)} متر</description>\n")
            sb.append("      <Point><coordinates>${startPt.lon},${startPt.lat},${startPt.elevationM}</coordinates></Point>\n")
            sb.append("    </Placemark>\n")

            sb.append("    <Placemark>\n")
            sb.append("      <name>نقطه مقصد (B)</name>\n")
            sb.append("      <description>ارتفاع DEM: ${"%.1f".format(endPt.elevationM)} متر</description>\n")
            sb.append("      <Point><coordinates>${endPt.lon},${endPt.lat},${endPt.elevationM}</coordinates></Point>\n")
            sb.append("    </Placemark>\n")

            sb.append("    <Placemark>\n")
            sb.append("      <name>${escapeXml(safeName)}</name>\n")
            sb.append("      <styleUrl>#roadRouteStyle</styleUrl>\n")
            sb.append("      <description>${escapeXml(result.aiEngineeringSummaryFa)}</description>\n")
            sb.append("      <LineString>\n")
            sb.append("        <tessellate>1</tessellate>\n")
            sb.append("        <altitudeMode>clampToGround</altitudeMode>\n")
            sb.append("        <coordinates>")
            result.pathPoints.forEach { p ->
                sb.append("${p.lon},${p.lat},${"%.1f".format(Locale.US, p.elevationM)} ")
            }
            sb.append("</coordinates>\n")
            sb.append("      </LineString>\n")
            sb.append("    </Placemark>\n")
        }
        sb.append("  </Document>\n</kml>\n")
        file.writeText(sb.toString(), Charsets.UTF_8)
        return file
    }

    fun exportFieldMapKmz(
        context: Context,
        project: ProjectEntity,
        features: List<FieldMapFeature>,
        fileTag: String? = null
    ): File {
        val suffix = fileTag?.let { "_${sanitizeFileName(it)}" }.orEmpty()
        val file = File(exportDir(context), "ZaminLayeh_Map_${project.id}${suffix}_${timestamp()}.kmz")
        val kmlBytes = buildKmlString(project, features, includeKmzPhotoRefs = true).toByteArray(Charsets.UTF_8)
        val addedEntries = mutableSetOf<String>()
        ZipOutputStream(FileOutputStream(file)).use { zos ->
            zos.putNextEntry(ZipEntry("doc.kml"))
            zos.write(kmlBytes)
            zos.closeEntry()

            features.forEach { f ->
                f.photoPaths.forEach { path ->
                    val photoFile = File(path)
                    if (photoFile.exists() && photoFile.isFile) {
                        val entryName = "files/${photoFile.name}"
                        if (addedEntries.add(entryName)) {
                            zos.putNextEntry(ZipEntry(entryName))
                            photoFile.inputStream().use { it.copyTo(zos) }
                            zos.closeEntry()
                        }
                    }
                }
            }
        }
        return file
    }

    private fun sanitizeFileName(raw: String): String =
        raw.trim().replace(Regex("[^\\p{L}\\p{N}_-]+"), "_").take(28).ifBlank { "feature" }

    private fun buildKmlString(
        project: ProjectEntity,
        features: List<FieldMapFeature>,
        includeKmzPhotoRefs: Boolean
    ): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append("\n")
        sb.append("""<kml xmlns="http://www.opengis.net/kml/2.2">""").append("\n")
        sb.append("  <Document>\n")
        sb.append("    <name>${escapeXml(project.name)}</name>\n")
        features.forEach { f ->
            if (f.coordinates.isEmpty()) return@forEach
            sb.append("    <Placemark>\n")
            sb.append("      <name>${escapeXml(f.name)}</name>\n")
            val validPhotos = if (includeKmzPhotoRefs) {
                f.photoPaths.mapNotNull { path -> File(path).takeIf { it.exists() && it.isFile }?.name }
            } else emptyList()
            if (validPhotos.isNotEmpty()) {
                val htmlBody = buildString {
                    if (f.notes.isNotBlank()) append(escapeXml(f.notes)).append("<br/>")
                    validPhotos.forEach { name ->
                        append("""<img src="files/${escapeXml(name)}" width="320" /><br/>""")
                    }
                }
                sb.append("      <description><![CDATA[$htmlBody]]></description>\n")
            } else if (f.notes.isNotBlank()) {
                sb.append("      <description>${escapeXml(f.notes)}</description>\n")
            }
            val coordsText = buildString {
                f.coordinates.forEach { p -> append("${p.lon},${p.lat},0 ") }
                if (f.type == MapFeatureType.POLYGON && f.coordinates.size >= 3) {
                    val first = f.coordinates.first()
                    append("${first.lon},${first.lat},0")
                }
            }.trim()
            when (f.type) {
                MapFeatureType.POINT -> sb.append("      <Point><coordinates>$coordsText</coordinates></Point>\n")
                MapFeatureType.POLYLINE, MapFeatureType.TRACK -> sb.append("      <LineString><tessellate>1</tessellate><coordinates>$coordsText</coordinates></LineString>\n")
                MapFeatureType.POLYGON -> sb.append("      <Polygon><outerBoundaryIs><LinearRing><coordinates>$coordsText</coordinates></LinearRing></outerBoundaryIs></Polygon>\n")
            }
            sb.append("    </Placemark>\n")
        }
        sb.append("  </Document>\n</kml>\n")
        return sb.toString()
    }

    fun shareFile(context: Context, file: File, mimeType: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "اشتراک‌گذاری فایل زمین‌لایه"))
    }

    private fun escapeXml(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
