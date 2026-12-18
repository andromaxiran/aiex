package com.example.domain.calc

import com.example.data.local.entity.ClinoMeasurementEntity
import com.example.domain.model.FieldMapFeature
import com.example.domain.model.LatLonPoint
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

data class DemGrid(
    val cols: Int,
    val rows: Int,
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double,
    val elevations: FloatArray,
    val minElevM: Float,
    val maxElevM: Float,
    val sourceLabel: String,
    val isRealImportedDem: Boolean
) {
    fun latOfRow(r: Int): Double {
        if (rows <= 1) return (minLat + maxLat) * 0.5
        val t = r.toDouble() / (rows - 1).toDouble()
        return maxLat - t * (maxLat - minLat)
    }

    fun lonOfCol(c: Int): Double {
        if (cols <= 1) return (minLon + maxLon) * 0.5
        val t = c.toDouble() / (cols - 1).toDouble()
        return minLon + t * (maxLon - minLon)
    }

    fun rowOfLat(lat: Double): Int {
        if (rows <= 1 || maxLat <= minLat) return 0
        val t = (maxLat - lat) / (maxLat - minLat)
        return (t * (rows - 1)).roundToInt().coerceIn(0, rows - 1)
    }

    fun colOfLon(lon: Double): Int {
        if (cols <= 1 || maxLon <= minLon) return 0
        val t = (lon - minLon) / (maxLon - minLon)
        return (t * (cols - 1)).roundToInt().coerceIn(0, cols - 1)
    }

    fun cellWidthMeters(): Double {
        val midLat = (minLat + maxLat) * 0.5
        val totalW = GeoCalculator.haversineMeters(midLat, minLon, midLat, maxLon)
        return totalW / (cols - 1).coerceAtLeast(1)
    }

    fun cellHeightMeters(): Double {
        val midLon = (minLon + maxLon) * 0.5
        val totalH = GeoCalculator.haversineMeters(minLat, midLon, maxLat, midLon)
        return totalH / (rows - 1).coerceAtLeast(1)
    }

    fun elevationAtCell(r: Int, c: Int): Float {
        val rr = r.coerceIn(0, rows - 1)
        val cc = c.coerceIn(0, cols - 1)
        val v = elevations[rr * cols + cc]
        return if (v.isFinite()) v else minElevM
    }

    fun sampleElevation(lat: Double, lon: Double): Float {
        if (rows <= 0 || cols <= 0) return 0f
        if (maxLat <= minLat || maxLon <= minLon) return elevationAtCell(0, 0)
        val rFloat = ((maxLat - lat) / (maxLat - minLat) * (rows - 1)).coerceIn(0.0, (rows - 1).toDouble())
        val cFloat = ((lon - minLon) / (maxLon - minLon) * (cols - 1)).coerceIn(0.0, (cols - 1).toDouble())
        val r0 = floor(rFloat).toInt().coerceIn(0, rows - 1)
        val c0 = floor(cFloat).toInt().coerceIn(0, cols - 1)
        val r1 = (r0 + 1).coerceAtMost(rows - 1)
        val c1 = (c0 + 1).coerceAtMost(cols - 1)
        val dr = (rFloat - r0).toFloat()
        val dc = (cFloat - c0).toFloat()

        val e00 = elevationAtCell(r0, c0)
        val e01 = elevationAtCell(r0, c1)
        val e10 = elevationAtCell(r1, c0)
        val e11 = elevationAtCell(r1, c1)

        val top = e00 * (1f - dc) + e01 * dc
        val bot = e10 * (1f - dc) + e11 * dc
        return top * (1f - dr) + bot * dr
    }

    fun containsPoint(pt: LatLonPoint): Boolean =
        pt.lat in minLat..maxLat && pt.lon in minLon..maxLon
}

object DemTerrainParser {

    fun parseDemBytes(
        bytes: ByteArray,
        fileName: String,
        referenceCenterLon: Double = 55.87,
        focusStart: LatLonPoint? = null,
        focusEnd: LatLonPoint? = null
    ): DemGrid {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".hgt") -> parseSrtmHgt(bytes, fileName, focusStart, focusEnd)
            lower.endsWith(".tif") || lower.endsWith(".tiff") -> parseUncompressedGeoTiff(bytes, fileName, referenceCenterLon)
            lower.endsWith(".asc") || lower.endsWith(".grd") -> parseEsriAsciiGrid(bytes.toString(Charsets.UTF_8), fileName, referenceCenterLon)
            lower.endsWith(".csv") || lower.endsWith(".txt") || lower.endsWith(".xyz") -> parseXyzCsv(bytes.toString(Charsets.UTF_8), fileName, referenceCenterLon)
            else -> {
                val head = bytes.copyOfRange(0, min(bytes.size, 256)).toString(Charsets.UTF_8).lowercase()
                if ("ncols" in head && "nrows" in head) {
                    parseEsriAsciiGrid(bytes.toString(Charsets.UTF_8), fileName, referenceCenterLon)
                } else {
                    parseXyzCsv(bytes.toString(Charsets.UTF_8), fileName, referenceCenterLon)
                }
            }
        }
    }

    fun parseEsriAsciiGrid(
        text: String,
        sourceName: String = "DEM (.asc)",
        referenceCenterLon: Double = 55.87
    ): DemGrid {
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        var ncols = 0
        var nrows = 0
        var xllCorner: Double? = null
        var yllCorner: Double? = null
        var xllCenter: Double? = null
        var yllCenter: Double? = null
        var cellSizeX = 0.0
        var cellSizeY = 0.0
        var nodata = -9999.0
        var dataStartLine = 0

        for (i in lines.indices) {
            val tokens = lines[i].split(Regex("\\s+"))
            if (tokens.size >= 2) {
                val key = tokens[0].lowercase()
                val v = tokens[1].toDoubleOrNull()
                when (key) {
                    "ncols" -> { ncols = v?.toInt() ?: 0; dataStartLine = i + 1 }
                    "nrows" -> { nrows = v?.toInt() ?: 0; dataStartLine = i + 1 }
                    "xllcorner" -> { xllCorner = v; dataStartLine = i + 1 }
                    "yllcorner" -> { yllCorner = v; dataStartLine = i + 1 }
                    "xllcenter" -> { xllCenter = v; dataStartLine = i + 1 }
                    "yllcenter" -> { yllCenter = v; dataStartLine = i + 1 }
                    "cellsize" -> { cellSizeX = v ?: 0.0; cellSizeY = v ?: 0.0; dataStartLine = i + 1 }
                    "dx" -> { cellSizeX = v ?: cellSizeX; dataStartLine = i + 1 }
                    "dy" -> { cellSizeY = v ?: cellSizeY; dataStartLine = i + 1 }
                    "nodata_value", "nodata" -> { nodata = v ?: -9999.0; dataStartLine = i + 1 }
                    else -> if (tokens[0].toDoubleOrNull() != null) break
                }
            }
        }

        require(ncols >= 3 && nrows >= 3 && cellSizeX > 0.0) {
            "فرمت سرآیند فایل DEM (.asc) معتبر نیست."
        }
        if (cellSizeY <= 0.0) cellSizeY = cellSizeX

        val rawVals = FloatArray(ncols * nrows) { Float.NaN }
        var idx = 0
        for (i in dataStartLine until lines.size) {
            val parts = lines[i].split(Regex("\\s+"))
            for (p in parts) {
                if (idx >= rawVals.size) break
                val d = p.toDoubleOrNull() ?: continue
                rawVals[idx++] = if (abs(d - nodata) < 1e-4 || d < -10000.0) Float.NaN else d.toFloat()
            }
            if (idx >= rawVals.size) break
        }
        require(idx >= ncols * nrows / 2) { "داده‌های ارتفاعی فایل ASCII DEM ناقص است." }

        val rawMinX = xllCorner ?: ((xllCenter ?: 0.0) - cellSizeX * 0.5)
        val rawMinY = yllCorner ?: ((yllCenter ?: 0.0) - cellSizeY * 0.5)
        val rawMaxX = rawMinX + ncols * cellSizeX
        val rawMaxY = rawMinY + nrows * cellSizeY

        val (minLat, minLon) = normalizeToWgs84(rawMinX, rawMinY, referenceCenterLon)
        val (maxLat, maxLon) = normalizeToWgs84(rawMaxX, rawMaxY, referenceCenterLon)

        return downsampleIfNeeded(
            cols = ncols,
            rows = nrows,
            minLat = min(minLat, maxLat),
            maxLat = max(minLat, maxLat),
            minLon = min(minLon, maxLon),
            maxLon = max(minLon, maxLon),
            raw = rawVals,
            sourceLabel = sourceName,
            isReal = true
        )
    }

    fun parseSrtmHgt(
        bytes: ByteArray,
        fileName: String,
        focusStart: LatLonPoint? = null,
        focusEnd: LatLonPoint? = null
    ): DemGrid {
        val sampleCount = bytes.size / 2
        val dim = sqrt(sampleCount.toDouble()).roundToInt()
        require(dim * dim == sampleCount && (dim == 1201 || dim == 3601)) {
            "ابعاد فایل HGT استاندارد (SRTM 1201×1201 یا 3601×3601) نیست."
        }

        val regex = Regex("([NS])(\\d{2})([EW])(\\d{3})", RegexOption.IGNORE_CASE)
        val match = regex.find(fileName)
        val baseLat: Double
        val baseLon: Double
        if (match != null) {
            val ns = match.groupValues[1].uppercase()
            val latDeg = match.groupValues[2].toDouble()
            val ew = match.groupValues[3].uppercase()
            val lonDeg = match.groupValues[4].toDouble()
            baseLat = if (ns == "S") -latDeg else latDeg
            baseLon = if (ew == "W") -lonDeg else lonDeg
        } else {
            val refLat = focusStart?.lat ?: focusEnd?.lat ?: 29.0
            val refLon = focusStart?.lon ?: focusEnd?.lon ?: 55.0
            baseLat = floor(refLat)
            baseLon = floor(refLon)
        }

        val tileMinLat = baseLat
        val tileMaxLat = baseLat + 1.0
        val tileMinLon = baseLon
        val tileMaxLon = baseLon + 1.0

        // Crop to focused corridor if Start & End fall inside the 1x1 deg tile
        val subMinLat: Double
        val subMaxLat: Double
        val subMinLon: Double
        val subMaxLon: Double
        if (focusStart != null && focusEnd != null &&
            focusStart.lat in tileMinLat..tileMaxLat && focusStart.lon in tileMinLon..tileMaxLon &&
            focusEnd.lat in tileMinLat..tileMaxLat && focusEnd.lon in tileMinLon..tileMaxLon
        ) {
            val pad = max(0.03, max(abs(focusEnd.lat - focusStart.lat), abs(focusEnd.lon - focusStart.lon)) * 0.4)
            subMinLat = max(tileMinLat, min(focusStart.lat, focusEnd.lat) - pad)
            subMaxLat = min(tileMaxLat, max(focusStart.lat, focusEnd.lat) + pad)
            subMinLon = max(tileMinLon, min(focusStart.lon, focusEnd.lon) - pad)
            subMaxLon = min(tileMaxLon, max(focusStart.lon, focusEnd.lon) + pad)
        } else {
            subMinLat = tileMinLat
            subMaxLat = tileMaxLat
            subMinLon = tileMinLon
            subMaxLon = tileMaxLon
        }

        val outSize = 96
        val out = FloatArray(outSize * outSize)
        var minZ = Float.MAX_VALUE
        var maxZ = -Float.MAX_VALUE
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)

        for (r in 0 until outSize) {
            val lat = subMaxLat - (r.toDouble() / (outSize - 1)) * (subMaxLat - subMinLat)
            val srcR = ((tileMaxLat - lat) * (dim - 1)).roundToInt().coerceIn(0, dim - 1)
            for (c in 0 until outSize) {
                val lon = subMinLon + (c.toDouble() / (outSize - 1)) * (subMaxLon - subMinLon)
                val srcC = ((lon - tileMinLon) * (dim - 1)).roundToInt().coerceIn(0, dim - 1)
                val shortVal = buf.getShort((srcR * dim + srcC) * 2).toInt()
                val z = if (shortVal <= -32760) Float.NaN else shortVal.toFloat()
                out[r * outSize + c] = z
                if (z.isFinite()) {
                    if (z < minZ) minZ = z
                    if (z > maxZ) maxZ = z
                }
            }
        }

        if (!minZ.isFinite() || minZ > maxZ) {
            minZ = 0f; maxZ = 100f
        }
        fillNanNeighbors(out, outSize, outSize, minZ)
        return DemGrid(
            cols = outSize,
            rows = outSize,
            minLat = subMinLat,
            maxLat = subMaxLat,
            minLon = subMinLon,
            maxLon = subMaxLon,
            elevations = out,
            minElevM = minZ,
            maxElevM = maxZ,
            sourceLabel = "SRTM HGT ($fileName)",
            isRealImportedDem = true
        )
    }

    fun parseXyzCsv(
        text: String,
        sourceName: String = "نقاط ارتفاعی CSV/XYZ",
        referenceCenterLon: Double = 55.87
    ): DemGrid {
        data class XyzPt(val lat: Double, val lon: Double, val z: Float)
        val pts = mutableListOf<XyzPt>()
        var headerTokens: List<String> = emptyList()

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val parts = line.split(',', ';', '\t', ' ').map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.size < 3) continue
            val n0 = parts[0].toDoubleOrNull()
            val n1 = parts[1].toDoubleOrNull()
            val n2 = parts[2].toDoubleOrNull()
            if (n0 == null || n1 == null || n2 == null) {
                if (headerTokens.isEmpty()) headerTokens = parts.map { it.lowercase() }
                continue
            }
            val firstIsLon = headerTokens.isNotEmpty() &&
                (headerTokens[0].contains("lon") || headerTokens[0].contains("x") || headerTokens[0].contains("east"))
            val (lat, lon) = if (abs(n0) > 180.0 || abs(n1) > 180.0) {
                val (easting, northing) = if (n0 < 1_000_000 && n1 > 1_000_000) n0 to n1 else n1 to n0
                normalizeToWgs84(easting, northing, referenceCenterLon)
            } else if (firstIsLon || (abs(n0) > 45.0 && abs(n1) <= 45.0 && n0 > n1)) {
                // Likely lon, lat, z
                n1 to n0
            } else {
                // lat, lon, z
                n0 to n1
            }
            if (lat in -90.0..90.0 && lon in -180.0..180.0) {
                pts += XyzPt(lat, lon, n2.toFloat())
            }
        }

        require(pts.size >= 4) { "حداقل ۴ نقطه ارتفاعی معتبر (Lat, Lon, Elevation) برای ساخت DEM لازم است." }

        val minLat = pts.minOf { it.lat }
        val maxLat = pts.maxOf { it.lat }.coerceAtLeast(minLat + 0.002)
        val minLon = pts.minOf { it.lon }
        val maxLon = pts.maxOf { it.lon }.coerceAtLeast(minLon + 0.002)

        val gridSize = 64
        val elevations = FloatArray(gridSize * gridSize)
        var minZ = Float.MAX_VALUE
        var maxZ = -Float.MAX_VALUE

        for (r in 0 until gridSize) {
            val lat = maxLat - (r.toDouble() / (gridSize - 1)) * (maxLat - minLat)
            for (c in 0 until gridSize) {
                val lon = minLon + (c.toDouble() / (gridSize - 1)) * (maxLon - minLon)
                var wSum = 0.0
                var vzSum = 0.0
                var exactZ: Float? = null
                for (p in pts) {
                    val dLat = lat - p.lat
                    val dLon = lon - p.lon
                    val d2 = dLat * dLat + dLon * dLon
                    if (d2 < 1e-12) {
                        exactZ = p.z
                        break
                    }
                    val w = 1.0 / d2
                    wSum += w
                    vzSum += w * p.z
                }
                val z = exactZ ?: (vzSum / wSum.coerceAtLeast(1e-12)).toFloat()
                elevations[r * gridSize + c] = z
                if (z < minZ) minZ = z
                if (z > maxZ) maxZ = z
            }
        }

        return DemGrid(
            cols = gridSize,
            rows = gridSize,
            minLat = minLat,
            maxLat = maxLat,
            minLon = minLon,
            maxLon = maxLon,
            elevations = elevations,
            minElevM = minZ,
            maxElevM = maxZ,
            sourceLabel = "$sourceName (${pts.size} نقطه)",
            isRealImportedDem = true
        )
    }

    fun parseUncompressedGeoTiff(
        bytes: ByteArray,
        sourceName: String = "GeoTIFF DEM",
        referenceCenterLon: Double = 55.87
    ): DemGrid {
        require(bytes.size > 16) { "فایل TIFF معتبر نیست." }
        val order = when {
            bytes[0] == 'I'.code.toByte() && bytes[1] == 'I'.code.toByte() -> ByteOrder.LITTLE_ENDIAN
            bytes[0] == 'M'.code.toByte() && bytes[1] == 'M'.code.toByte() -> ByteOrder.BIG_ENDIAN
            else -> error("فرمت باینری GeoTIFF شناسایی نشد.")
        }
        val buf = ByteBuffer.wrap(bytes).order(order)
        val magic = buf.getShort(2).toInt() and 0xFFFF
        require(magic == 42) { "تنها فایل‌های GeoTIFF استاندارد پشتیبانی می‌شوند." }
        val ifdOffset = buf.getInt(4)
        require(ifdOffset in 8 until bytes.size - 2) { "ساختار IFD در GeoTIFF نامعتبر است." }
        val entryCount = buf.getShort(ifdOffset).toInt() and 0xFFFF

        var width = 0
        var height = 0
        var bitsPerSample = 16
        var sampleFormat = 2 // 1=uint, 2=int, 3=float
        var compression = 1
        var stripOffsets = IntArray(0)
        var rowsPerStrip = Int.MAX_VALUE
        var pixelScale = doubleArrayOf(0.0, 0.0, 0.0)
        var tiePoints = DoubleArray(0)

        fun typeSize(t: Int): Int = when (t) {
            1, 2, 6, 7 -> 1
            3, 8 -> 2
            4, 9, 11 -> 4
            5, 10, 12 -> 8
            else -> 1
        }

        fun readInts(tagOffset: Int, type: Int, count: Int): IntArray {
            val totalBytes = count * typeSize(type)
            val dataOff = if (totalBytes <= 4) tagOffset + 8 else buf.getInt(tagOffset + 8)
            return IntArray(count) { i ->
                val p = dataOff + i * typeSize(type)
                if (p + typeSize(type) > bytes.size) 0
                else when (type) {
                    3 -> buf.getShort(p).toInt() and 0xFFFF
                    4 -> buf.getInt(p)
                    else -> buf.getShort(p).toInt() and 0xFFFF
                }
            }
        }

        fun readDoubles(tagOffset: Int, type: Int, count: Int): DoubleArray {
            val totalBytes = count * typeSize(type)
            val dataOff = if (totalBytes <= 4) tagOffset + 8 else buf.getInt(tagOffset + 8)
            return DoubleArray(count) { i ->
                val p = dataOff + i * 8
                if (p + 8 > bytes.size) 0.0
                else if (type == 12) buf.getDouble(p)
                else 0.0
            }
        }

        for (i in 0 until entryCount) {
            val off = ifdOffset + 2 + i * 12
            if (off + 12 > bytes.size) break
            val tag = buf.getShort(off).toInt() and 0xFFFF
            val type = buf.getShort(off + 2).toInt() and 0xFFFF
            val count = buf.getInt(off + 4)
            when (tag) {
                256 -> width = readInts(off, type, 1).firstOrNull() ?: 0
                257 -> height = readInts(off, type, 1).firstOrNull() ?: 0
                258 -> bitsPerSample = readInts(off, type, 1).firstOrNull() ?: 16
                259 -> compression = readInts(off, type, 1).firstOrNull() ?: 1
                273 -> stripOffsets = readInts(off, type, count)
                278 -> rowsPerStrip = readInts(off, type, 1).firstOrNull() ?: Int.MAX_VALUE
                339 -> sampleFormat = readInts(off, type, 1).firstOrNull() ?: 2
                33550 -> pixelScale = readDoubles(off, type, count)
                33922 -> tiePoints = readDoubles(off, type, count)
            }
        }

        require(compression == 1) { "فایل GeoTIFF فشرده است؛ لطفاً آن را بدون فشرده‌سازی (Uncompressed) یا با فرمت ASCII (.asc) ذخیره کنید." }
        require(width >= 4 && height >= 4 && stripOffsets.isNotEmpty()) { "داده‌های پیکسلی در GeoTIFF یافت نشد." }

        val bytesPerSample = (bitsPerSample / 8).coerceIn(1, 4)
        val raw = FloatArray(width * height) { Float.NaN }
        var rowIdx = 0
        for (stripOffset in stripOffsets) {
            var rInStrip = 0
            var pos = stripOffset
            while (rInStrip < rowsPerStrip && rowIdx < height) {
                for (c in 0 until width) {
                    if (pos + bytesPerSample > bytes.size) break
                    val z = when {
                        bitsPerSample == 32 && sampleFormat == 3 -> buf.getFloat(pos)
                        bitsPerSample == 16 && sampleFormat == 1 -> (buf.getShort(pos).toInt() and 0xFFFF).toFloat()
                        bitsPerSample == 16 -> buf.getShort(pos).toFloat()
                        bitsPerSample == 32 -> buf.getInt(pos).toFloat()
                        else -> (bytes[pos].toInt() and 0xFF).toFloat()
                    }
                    raw[rowIdx * width + c] = if (!z.isFinite() || z < -5000f || z > 12000f) Float.NaN else z
                    pos += bytesPerSample
                }
                rowIdx++
                rInStrip++
            }
        }

        val scaleX = pixelScale.getOrNull(0)?.takeIf { it > 0.0 } ?: 0.00027778
        val scaleY = pixelScale.getOrNull(1)?.takeIf { it > 0.0 } ?: 0.00027778
        val tieX = if (tiePoints.size >= 6) tiePoints[3] else 55.82
        val tieY = if (tiePoints.size >= 6) tiePoints[4] else 29.99

        val rawMaxY = tieY
        val rawMinY = tieY - height * scaleY
        val rawMinX = tieX
        val rawMaxX = tieX + width * scaleX

        val (minLat, minLon) = normalizeToWgs84(rawMinX, rawMinY, referenceCenterLon)
        val (maxLat, maxLon) = normalizeToWgs84(rawMaxX, rawMaxY, referenceCenterLon)

        return downsampleIfNeeded(
            cols = width,
            rows = height,
            minLat = min(minLat, maxLat),
            maxLat = max(minLat, maxLat),
            minLon = min(minLon, maxLon),
            maxLon = max(minLon, maxLon),
            raw = raw,
            sourceLabel = "GeoTIFF ($sourceName)",
            isReal = true
        )
    }

    /**
     * Generates a realistic, deterministic topographic DEM grid around Start & End
     * incorporating any known GPS altitudes recorded in project clino measurements.
     */
    fun generateCorridorTerrainDem(
        start: LatLonPoint,
        end: LatLonPoint,
        clinoMeasurements: List<ClinoMeasurementEntity> = emptyList(),
        mapFeatures: List<FieldMapFeature> = emptyList(),
        gridSize: Int = 64
    ): DemGrid {
        val dLat = abs(end.lat - start.lat).coerceAtLeast(0.012)
        val dLon = abs(end.lon - start.lon).coerceAtLeast(0.012)
        val padLat = max(0.005, dLat * 0.38)
        val padLon = max(0.005, dLon * 0.38)

        val minLat = min(start.lat, end.lat) - padLat
        val maxLat = max(start.lat, end.lat) + padLat
        val minLon = min(start.lon, end.lon) - padLon
        val maxLon = max(start.lon, end.lon) + padLon

        val avgKnownAlt = clinoMeasurements.mapNotNull { it.altitudeM }.takeIf { it.isNotEmpty() }?.average()
            ?: 1680.0
        val baseElev = avgKnownAlt.toFloat()

        // Seed terrain ridges & valley roughly perpendicular/oblique to the corridor
        val seed = ((start.lat * 1000.0).roundToInt() * 31 + (end.lon * 1000.0).roundToInt())
        val phase1 = (seed % 360) * 0.01745f
        val elevations = FloatArray(gridSize * gridSize)
        var minZ = Float.MAX_VALUE
        var maxZ = -Float.MAX_VALUE

        for (r in 0 until gridSize) {
            val v = r.toFloat() / (gridSize - 1) // 0=North, 1=South
            for (c in 0 until gridSize) {
                val u = c.toFloat() / (gridSize - 1) // 0=West, 1=East
                // Two mountain ridges + saddle pass + gentle regional slope
                val ridge1 = 155f * exp(-(((u - 0.50f) * 3.1f + (v - 0.50f) * 1.4f)).pow(2))
                val saddleCarve = -95f * exp(-(((u - 0.34f) * 4.2f).pow(2) + ((v - 0.36f) * 4.2f).pow(2)))
                val spur2 = 120f * exp(-(((u - 0.68f) * 3.6f).pow(2) + ((v - 0.66f) * 3.4f).pow(2)))
                val harmonic = 36f * sin(u * 9.0f + phase1) * cos(v * 7.5f) +
                    22f * cos((u + v) * 11.0f)
                val regionalSlope = (u * 85f) + ((1f - v) * 55f)

                var z = baseElev + ridge1 + saddleCarve + spur2 + harmonic + regionalSlope

                // Local influence from nearby clino GPS altitude points
                val lat = maxLat - v * (maxLat - minLat)
                val lon = minLon + u * (maxLon - minLon)
                for (cm in clinoMeasurements) {
                    val cLat = cm.latitude
                    val cLon = cm.longitude
                    val cAlt = cm.altitudeM
                    if (cLat != null && cLon != null && cAlt != null) {
                        val distDeg2 = (lat - cLat).pow(2) + (lon - cLon).pow(2)
                        val w = exp(-distDeg2 / 0.00008).toFloat()
                        z = z * (1f - 0.7f * w) + cAlt.toFloat() * (0.7f * w)
                    }
                }
                elevations[r * gridSize + c] = z
                if (z < minZ) minZ = z
                if (z > maxZ) maxZ = z
            }
        }

        return DemGrid(
            cols = gridSize,
            rows = gridSize,
            minLat = minLat,
            maxLat = maxLat,
            minLon = minLon,
            maxLon = maxLon,
            elevations = elevations,
            minElevM = minZ,
            maxElevM = maxZ,
            sourceLabel = "مدل توپوگرافی کریدور آفلاین (قابل جایگزینی با فایل DEM)",
            isRealImportedDem = false
        )
    }

    private fun downsampleIfNeeded(
        cols: Int,
        rows: Int,
        minLat: Double,
        maxLat: Double,
        minLon: Double,
        maxLon: Double,
        raw: FloatArray,
        sourceLabel: String,
        isReal: Boolean
    ): DemGrid {
        val targetCols = cols.coerceAtMost(96)
        val targetRows = rows.coerceAtMost(96)
        val out = FloatArray(targetCols * targetRows)
        var minZ = Float.MAX_VALUE
        var maxZ = -Float.MAX_VALUE

        for (r in 0 until targetRows) {
            val srcR = ((r.toDouble() / (targetRows - 1).coerceAtLeast(1)) * (rows - 1)).roundToInt().coerceIn(0, rows - 1)
            for (c in 0 until targetCols) {
                val srcC = ((c.toDouble() / (targetCols - 1).coerceAtLeast(1)) * (cols - 1)).roundToInt().coerceIn(0, cols - 1)
                val v = raw[srcR * cols + srcC]
                out[r * targetCols + c] = v
                if (v.isFinite()) {
                    if (v < minZ) minZ = v
                    if (v > maxZ) maxZ = v
                }
            }
        }
        if (!minZ.isFinite() || minZ > maxZ) {
            minZ = 0f; maxZ = 100f
        }
        fillNanNeighbors(out, targetCols, targetRows, minZ)
        return DemGrid(
            cols = targetCols,
            rows = targetRows,
            minLat = minLat,
            maxLat = maxLat,
            minLon = minLon,
            maxLon = maxLon,
            elevations = out,
            minElevM = minZ,
            maxElevM = maxZ,
            sourceLabel = sourceLabel,
            isRealImportedDem = isReal
        )
    }

    private fun fillNanNeighbors(arr: FloatArray, cols: Int, rows: Int, fallback: Float) {
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val idx = r * cols + c
                if (!arr[idx].isFinite()) {
                    var sum = 0f
                    var cnt = 0
                    for (dr in -1..1) {
                        for (dc in -1..1) {
                            val nr = r + dr
                            val nc = c + dc
                            if (nr in 0 until rows && nc in 0 until cols) {
                                val v = arr[nr * cols + nc]
                                if (v.isFinite()) { sum += v; cnt++ }
                            }
                        }
                    }
                    arr[idx] = if (cnt > 0) sum / cnt else fallback
                }
            }
        }
    }

    /**
     * Converts either geographic (lon, lat) or UTM projected (easting, northing) coordinates to WGS84 (lat, lon).
     */
    private fun normalizeToWgs84(x: Double, y: Double, referenceCenterLon: Double): Pair<Double, Double> {
        if (abs(x) <= 180.0 && abs(y) <= 90.0) {
            return y to x
        }
        // Standard WGS84 UTM -> LatLon conversion (Zone inferred from referenceCenterLon, e.g., 55.8 -> Zone 40N)
        val zone = (((referenceCenterLon + 180.0) / 6.0).toInt() + 1).coerceIn(1, 60)
        val a = 6378137.0
        val eccSquared = 0.00669438
        val k0 = 0.9996
        val e1 = (1.0 - sqrt(1.0 - eccSquared)) / (1.0 + sqrt(1.0 - eccSquared))
        val easting = x - 500000.0
        val northing = y
        val m = northing / k0
        val mu = m / (a * (1.0 - eccSquared / 4.0 - 3.0 * eccSquared * eccSquared / 64.0 - 5.0 * eccSquared.pow(3) / 256.0))
        val phi1Rad = mu +
            (3.0 * e1 / 2.0 - 27.0 * e1.pow(3) / 32.0) * sin(2.0 * mu) +
            (21.0 * e1 * e1 / 16.0 - 55.0 * e1.pow(4) / 32.0) * sin(4.0 * mu) +
            (151.0 * e1.pow(3) / 96.0) * sin(6.0 * mu)
        val n1 = a / sqrt(1.0 - eccSquared * sin(phi1Rad).pow(2))
        val t1 = tan(phi1Rad).pow(2)
        val c1 = (eccSquared / (1.0 - eccSquared)) * cos(phi1Rad).pow(2)
        val r1 = a * (1.0 - eccSquared) / (1.0 - eccSquared * sin(phi1Rad).pow(2)).pow(1.5)
        val d = easting / (n1 * k0)
        val ep2 = eccSquared / (1.0 - eccSquared)

        val latRad = phi1Rad - (n1 * tan(phi1Rad) / r1) * (
            d * d / 2.0 -
                (5.0 + 3.0 * t1 + 10.0 * c1 - 4.0 * c1 * c1 - 9.0 * ep2) * d.pow(4) / 24.0 +
                (61.0 + 90.0 * t1 + 298.0 * c1 + 45.0 * t1 * t1 - 252.0 * ep2 - 3.0 * c1 * c1) * d.pow(6) / 720.0
            )
        val longOrigin = (zone - 1) * 6.0 - 180.0 + 3.0
        val lonRad = (d - (1.0 + 2.0 * t1 + c1) * d.pow(3) / 6.0 +
            (5.0 - 2.0 * c1 + 28.0 * t1 - 3.0 * c1 * c1 + 8.0 * ep2 + 24.0 * t1 * t1) * d.pow(5) / 120.0) / cos(phi1Rad)
        val lat = Math.toDegrees(latRad).coerceIn(-89.9, 89.9)
        val lon = (longOrigin + Math.toDegrees(lonRad)).coerceIn(-179.9, 179.9)
        return lat to lon
    }
}
