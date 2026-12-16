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
}
