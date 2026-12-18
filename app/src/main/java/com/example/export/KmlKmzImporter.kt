package com.example.export

import android.content.Context
import android.net.Uri
import android.util.Xml
import com.example.domain.model.FieldMapFeature
import com.example.domain.model.LatLonPoint
import com.example.domain.model.MapFeatureType
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.util.zip.ZipInputStream

object KmlKmzImporter {

    private const val MAX_KML_BYTES = 10 * 1024 * 1024 // 10 MB per file limit
    private const val MAX_TOTAL_UNCOMPRESSED_BYTES = 15 * 1024 * 1024 // 15 MB total KMZ cap
    private const val MAX_ZIP_ENTRIES = 200

    fun readFeaturesFromUri(context: Context, uri: Uri, projectId: Long): List<FieldMapFeature> {
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { input ->
            readBounded(input, MAX_KML_BYTES)
        } ?: error("فایل انتخاب‌شده قابل خواندن نیست.")

        if (rawBytes.isEmpty()) error("فایل خالی است.")

        val kmlText = if (isZipArchive(rawBytes)) {
            extractKmlFromKmz(rawBytes)
        } else {
            rawBytes.toString(Charsets.UTF_8)
        }

        val features = parseKmlString(kmlText, projectId)
        if (features.isEmpty()) {
            error("هیچ نقطه، مسیر یا چندضلعی معتبری در فایل KML/KMZ یافت نشد.")
        }
        return features
    }

    private fun isZipArchive(bytes: ByteArray): Boolean {
        return bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() && // 'P'
            bytes[1] == 0x4B.toByte()    // 'K'
    }

    private fun isSafeZipEntryName(name: String): Boolean {
        if (name.isBlank() || name.startsWith("/") || name.startsWith("\\") || name.contains("\\")) {
            return false
        }
        val segments = name.split('/')
        return segments.none { it == ".." || it.contains(':') }
    }

    private fun extractKmlFromKmz(kmzBytes: ByteArray): String {
        var firstKml: String? = null
        var entryCount = 0
        var totalUncompressedBytes = 0
        ZipInputStream(ByteArrayInputStream(kmzBytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entryCount++
                if (entryCount > MAX_ZIP_ENTRIES) {
                    error("تعداد فایل‌های داخل بسته KMZ بیش از حد مجاز است.")
                }
                val entryName = entry.name ?: ""
                if (!isSafeZipEntryName(entryName)) {
                    error("مسیر نامعتبر یا ناامن در بسته KMZ شناسایی شد: $entryName")
                }
                if (!entry.isDirectory && entryName.lowercase().endsWith(".kml")) {
                    val remaining = (MAX_TOTAL_UNCOMPRESSED_BYTES - totalUncompressedBytes).coerceAtLeast(0)
                    val contentBytes = readBounded(zis, minOf(MAX_KML_BYTES, remaining))
                    totalUncompressedBytes += contentBytes.size
                    val text = contentBytes.toString(Charsets.UTF_8)
                    if (entryName.equals("doc.kml", ignoreCase = true) ||
                        entryName.lowercase().endsWith("/doc.kml")
                    ) {
                        return text
                    }
                    if (firstKml == null) firstKml = text
                }
                zis.closeEntry()
            }
        }
        return firstKml ?: error("فایل .kml داخل بسته KMZ پیدا نشد.")
    }

    private fun readBounded(input: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) error("حجم فایل بیش از حد مجاز است.")
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    fun parseKmlString(kmlXml: String, projectId: Long): List<FieldMapFeature> {
        val cleanedXml = kmlXml.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        if (cleanedXml.contains("<!DOCTYPE", ignoreCase = true) ||
            cleanedXml.contains("<!ENTITY", ignoreCase = true)
        ) {
            error("تعریف‌های ناامن XML (DOCTYPE/ENTITY) در فایل KML مجاز نیستند.")
        }
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(StringReader(cleanedXml))

        val stylesColorMap = mutableMapOf<String, Long>()
        val results = mutableListOf<FieldMapFeature>()

        var currentStyleId: String? = null
        var inPlacemark = false
        var placemarkName = ""
        var placemarkDesc = ""
        var placemarkStyleUrl = ""
        var inlineColorHex: Long? = null

        var inPolygon = false
        var inLineString = false
        var inPoint = false
        var inGxTrack = false
        val gxTrackCoords = mutableListOf<LatLonPoint>()

        val tagStack = ArrayDeque<String>()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val localName = (parser.name ?: "").substringAfter(':')
                    tagStack.addLast(localName)

                    when (localName) {
                        "Style" -> {
                            if (!inPlacemark) {
                                currentStyleId = parser.getAttributeValue(null, "id")
                            }
                        }
                        "Placemark" -> {
                            inPlacemark = true
                            placemarkName = ""
                            placemarkDesc = ""
                            placemarkStyleUrl = ""
                            inlineColorHex = null
                            gxTrackCoords.clear()
                        }
                        "Point" -> inPoint = true
                        "LineString" -> inLineString = true
                        "Polygon" -> inPolygon = true
                        "Track" -> {
                            inGxTrack = true
                            gxTrackCoords.clear()
                        }
                        "name" -> {
                            if (inPlacemark) {
                                placemarkName = safeNextText(parser).trim()
                                tagStack.removeLastOrNull()
                            }
                        }
                        "description" -> {
                            if (inPlacemark) {
                                placemarkDesc = stripHtmlTags(safeNextText(parser)).trim()
                                tagStack.removeLastOrNull()
                            }
                        }
                        "styleUrl" -> {
                            if (inPlacemark) {
                                placemarkStyleUrl = safeNextText(parser).trim().removePrefix("#")
                                tagStack.removeLastOrNull()
                            }
                        }
                        "color" -> {
                            val rawColor = safeNextText(parser).trim()
                            tagStack.removeLastOrNull()
                            val parsed = parseKmlColor(rawColor)
                            if (parsed != null) {
                                if (inPlacemark) {
                                    inlineColorHex = parsed
                                } else {
                                    currentStyleId?.let { stylesColorMap[it] = parsed }
                                }
                            }
                        }
                        "coordinates" -> {
                            if (inPlacemark) {
                                val coordText = safeNextText(parser)
                                tagStack.removeLastOrNull()
                                val pts = parseCoordinatesBlock(coordText)
                                val resolvedColor = inlineColorHex ?: stylesColorMap[placemarkStyleUrl]
                                when {
                                    inPolygon && pts.size >= 3 -> {
                                        val normalized = if (pts.size >= 4 && pts.first() == pts.last()) {
                                            pts.dropLast(1)
                                        } else {
                                            pts
                                        }
                                        if (normalized.size >= 3) {
                                            results.add(
                                                FieldMapFeature(
                                                    projectId = projectId,
                                                    name = placemarkName.ifBlank { "محدوده چندضلعی" },
                                                    type = MapFeatureType.POLYGON,
                                                    colorHex = resolvedColor ?: 0xFF00ACC1L,
                                                    coordinates = normalized,
                                                    notes = placemarkDesc
                                                )
                                            )
                                        }
                                    }
                                    inLineString && pts.size >= 2 -> {
                                        results.add(
                                            FieldMapFeature(
                                                projectId = projectId,
                                                name = placemarkName.ifBlank { "مسیر خطی" },
                                                type = MapFeatureType.POLYLINE,
                                                colorHex = resolvedColor ?: 0xFFE53935L,
                                                coordinates = pts,
                                                notes = placemarkDesc
                                            )
                                        )
                                    }
                                    inPoint && pts.isNotEmpty() -> {
                                        results.add(
                                            FieldMapFeature(
                                                projectId = projectId,
                                                name = placemarkName.ifBlank { "نقطه نقشه" },
                                                type = MapFeatureType.POINT,
                                                colorHex = resolvedColor ?: 0xFFFFB300L,
                                                coordinates = listOf(pts.first()),
                                                notes = placemarkDesc
                                            )
                                        )
                                    }
                                }
                            }
                        }
                        "coord" -> {
                            if (inPlacemark && inGxTrack) {
                                val raw = safeNextText(parser).trim()
                                tagStack.removeLastOrNull()
                                parseSpaceSeparatedCoord(raw)?.let { gxTrackCoords.add(it) }
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val localName = (parser.name ?: "").substringAfter(':')
                    tagStack.removeLastOrNull()
                    when (localName) {
                        "Style" -> if (!inPlacemark) currentStyleId = null
                        "Point" -> inPoint = false
                        "LineString" -> inLineString = false
                        "Polygon" -> inPolygon = false
                        "Track" -> {
                            if (inPlacemark && inGxTrack && gxTrackCoords.size >= 2) {
                                val resolvedColor = inlineColorHex ?: stylesColorMap[placemarkStyleUrl]
                                results.add(
                                    FieldMapFeature(
                                        projectId = projectId,
                                        name = placemarkName.ifBlank { "ترک GPS" },
                                        type = MapFeatureType.TRACK,
                                        colorHex = resolvedColor ?: 0xFFFF5722L,
                                        coordinates = gxTrackCoords.toList(),
                                        notes = placemarkDesc
                                    )
                                )
                            }
                            inGxTrack = false
                            gxTrackCoords.clear()
                        }
                        "Placemark" -> inPlacemark = false
                    }
                }
            }
            event = parser.next()
        }
        return results
    }

    private fun safeNextText(parser: XmlPullParser): String {
        return runCatching { parser.nextText() ?: "" }.getOrDefault("")
    }

    internal fun parseCoordinatesBlock(raw: String): List<LatLonPoint> {
        if (raw.isBlank()) return emptyList()
        val tokens = raw.trim().split(Regex("\\s+"))
        return buildList {
            for (token in tokens) {
                val parts = token.split(',')
                if (parts.size >= 2) {
                    val lon = parts[0].toDoubleOrNull()
                    val lat = parts[1].toDoubleOrNull()
                    if (lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0) {
                        add(LatLonPoint(lat = lat, lon = lon))
                    }
                }
            }
        }
    }

    private fun parseSpaceSeparatedCoord(raw: String): LatLonPoint? {
        val parts = raw.split(Regex("\\s+"))
        if (parts.size < 2) return null
        val lon = parts[0].toDoubleOrNull() ?: return null
        val lat = parts[1].toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return LatLonPoint(lat = lat, lon = lon)
    }

    // KML color format is aabbggrr -> convert to 0xFFrrggbb
    private fun parseKmlColor(kmlHex: String): Long? {
        val clean = kmlHex.trim().removePrefix("#")
        if (clean.length != 8) return null
        val bb = clean.substring(2, 4).toIntOrNull(16) ?: return null
        val gg = clean.substring(4, 6).toIntOrNull(16) ?: return null
        val rr = clean.substring(6, 8).toIntOrNull(16) ?: return null
        return 0xFF000000L or ((rr.toLong() shl 16) or (gg.toLong() shl 8) or bb.toLong())
    }

    private fun stripHtmlTags(raw: String): String {
        return raw.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("[ \\t]+"), " ")
            .trim()
    }
}
