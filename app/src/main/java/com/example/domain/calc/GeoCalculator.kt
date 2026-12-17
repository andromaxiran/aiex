package com.example.domain.calc

import com.example.domain.model.GeoPoint2D
import kotlin.math.*

object GeoCalculator {

    fun trueThicknessFromIntersection(
        apparentLength: Double,
        layerDipDeg: Double,
        holeInclinationDeg: Double = 90.0
    ): Double {
        val alpha = Math.toRadians(layerDipDeg)
        return if (abs(holeInclinationDeg - 90.0) < 0.01) {
            abs(apparentLength * cos(alpha))
        } else {
            abs(apparentLength * sin(Math.toRadians(layerDipDeg + holeInclinationDeg)))
        }
    }

    fun apparentDipDegrees(
        trueDipDeg: Double,
        strikeAzimuthDeg: Double,
        sectionAzimuthDeg: Double
    ): Double {
        val delta = Math.toRadians(strikeAzimuthDeg - sectionAzimuthDeg)
        val tanApp = tan(Math.toRadians(trueDipDeg)) * abs(sin(delta))
        return Math.toDegrees(atan(tanApp))
    }

    fun strikeFromDipDirection(dipDirectionDeg: Double): Double {
        return ((dipDirectionDeg - 90.0) % 360.0 + 360.0) % 360.0
    }

    fun dipDirectionFromStrike(strikeDeg: Double): Double {
        return ((strikeDeg + 90.0) % 360.0 + 360.0) % 360.0
    }

    data class DistanceResult(
        val horizontalDistM: Double,
        val slopeDist3DM: Double,
        val deltaElevationM: Double,
        val azimuthDeg: Double
    )

    fun distanceBetweenPoints(
        x1: Double, y1: Double, z1: Double,
        x2: Double, y2: Double, z2: Double
    ): DistanceResult {
        val dx = x2 - x1
        val dy = y2 - y1
        val dz = z2 - z1
        val horiz = hypot(dx, dy)
        val dist3d = sqrt(dx * dx + dy * dy + dz * dz)
        val az = (Math.toDegrees(atan2(dx, dy)) + 360.0) % 360.0
        return DistanceResult(horiz, dist3d, dz, az)
    }

    fun approximateVolumeEndArea(
        area1SqM: Double,
        area2SqM: Double,
        distanceBetweenSectionsM: Double
    ): Double {
        return ((area1SqM + area2SqM) / 2.0) * distanceBetweenSectionsM
    }

    fun mapCmToGroundMeters(mapCm: Double, scaleDenominator: Double): Double {
        return mapCm * (scaleDenominator / 100.0)
    }

    fun groundMetersToMapCm(groundMeters: Double, scaleDenominator: Double): Double {
        if (scaleDenominator <= 0.0) return 0.0
        return (groundMeters * 100.0) / scaleDenominator
    }

    fun polygonArea(points: List<GeoPoint2D>, metersPerPixel: Double): Double {
        if (points.size < 3) return 0.0
        var sum = 0.0
        for (i in points.indices) {
            val j = (i + 1) % points.size
            sum += (points[i].x.toDouble() * points[j].y.toDouble()) -
                (points[j].x.toDouble() * points[i].y.toDouble())
        }
        val pixelArea = abs(sum) / 2.0
        return pixelArea * metersPerPixel * metersPerPixel
    }

    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2.0).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2.0).pow(2)
        return 2.0 * r * atan2(sqrt(a), sqrt(1.0 - a))
    }

    fun polylineLengthMeters(points: List<com.example.domain.model.LatLonPoint>): Double {
        if (points.size < 2) return 0.0
        var total = 0.0
        for (i in 0 until points.lastIndex) {
            total += haversineMeters(points[i].lat, points[i].lon, points[i + 1].lat, points[i + 1].lon)
        }
        return total
    }

    fun geographicPolygonAreaSqMeters(points: List<com.example.domain.model.LatLonPoint>): Double {
        if (points.size < 3) return 0.0
        val r = 6371000.0
        var sum = 0.0
        for (i in points.indices) {
            val p1 = points[i]
            val p2 = points[(i + 1) % points.size]
            val lon1 = Math.toRadians(p1.lon)
            val lon2 = Math.toRadians(p2.lon)
            val lat1 = Math.toRadians(p1.lat)
            val lat2 = Math.toRadians(p2.lat)
            sum += (lon2 - lon1) * (2.0 + sin(lat1) + sin(lat2))
        }
        return abs(sum * r * r / 2.0)
    }
}
