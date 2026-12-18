package com.example.domain.calc

import com.example.domain.model.LatLonPoint
import java.util.Locale
import kotlin.math.*

data class UtmCoord(
    val easting: Double,
    val northing: Double,
    val zone: Int,
    val isNorth: Boolean
) {
    fun formatCompact(): String {
        val hemi = if (isNorth) "N" else "S"
        return String.format(Locale.US, "UTM %d%s • E %.0f  N %.0f", zone, hemi, easting, northing)
    }
}

object GeoCoordinateConverter {

    private const val WGS84_A = 6378137.0
    private const val WGS84_F = 1.0 / 298.257223563
    private val WGS84_E2 = 2.0 * WGS84_F - WGS84_F * WGS84_F
    private val WGS84_EP2 = WGS84_E2 / (1.0 - WGS84_E2)
    private const val K0 = 0.9996

    fun latLonToUtm(latDeg: Double, lonDeg: Double): UtmCoord {
        val latClamped = latDeg.coerceIn(-80.0, 84.0)
        val lonNorm = ((lonDeg + 180.0) % 360.0 + 360.0) % 360.0 - 180.0
        val zone = (((lonNorm + 180.0) / 6.0).toInt() + 1).coerceIn(1, 60)
        val lonOriginDeg = (zone - 1) * 6.0 - 180.0 + 3.0

        val lat = Math.toRadians(latClamped)
        val lon = Math.toRadians(lonNorm)
        val lon0 = Math.toRadians(lonOriginDeg)

        val sinLat = sin(lat)
        val cosLat = cos(lat)
        val tanLat = tan(lat)

        val n = WGS84_A / sqrt(1.0 - WGS84_E2 * sinLat * sinLat)
        val t = tanLat * tanLat
        val c = WGS84_EP2 * cosLat * cosLat
        val a = cosLat * (lon - lon0)

        val m = WGS84_A * (
            (1.0 - WGS84_E2 / 4.0 - 3.0 * WGS84_E2.pow(2) / 64.0 - 5.0 * WGS84_E2.pow(3) / 256.0) * lat -
                (3.0 * WGS84_E2 / 8.0 + 3.0 * WGS84_E2.pow(2) / 32.0 + 45.0 * WGS84_E2.pow(3) / 1024.0) * sin(2.0 * lat) +
                (15.0 * WGS84_E2.pow(2) / 256.0 + 45.0 * WGS84_E2.pow(3) / 1024.0) * sin(4.0 * lat) -
                (35.0 * WGS84_E2.pow(3) / 3072.0) * sin(6.0 * lat)
            )

        val easting = K0 * n * (
            a + (1.0 - t + c) * a.pow(3) / 6.0 +
                (5.0 - 18.0 * t + t * t + 72.0 * c - 58.0 * WGS84_EP2) * a.pow(5) / 120.0
            ) + 500000.0

        var northing = K0 * (
            m + n * tanLat * (
                a * a / 2.0 +
                    (5.0 - t + 9.0 * c + 4.0 * c * c) * a.pow(4) / 24.0 +
                    (61.0 - 58.0 * t + t * t + 600.0 * c - 330.0 * WGS84_EP2) * a.pow(6) / 720.0
                )
            )

        val isNorth = latDeg >= 0.0
        if (!isNorth) northing += 10_000_000.0

        return UtmCoord(easting = easting, northing = northing, zone = zone, isNorth = isNorth)
    }

    fun utmToLatLon(
        easting: Double,
        northing: Double,
        zone: Int,
        isNorth: Boolean = true
    ): LatLonPoint {
        val safeZone = zone.coerceIn(1, 60)
        val x = easting - 500000.0
        val y = if (isNorth) northing else northing - 10_000_000.0

        val e1 = (1.0 - sqrt(1.0 - WGS84_E2)) / (1.0 + sqrt(1.0 - WGS84_E2))
        val m = y / K0
        val mu = m / (WGS84_A * (1.0 - WGS84_E2 / 4.0 - 3.0 * WGS84_E2.pow(2) / 64.0 - 5.0 * WGS84_E2.pow(3) / 256.0))

        val phi1 = mu +
            (3.0 * e1 / 2.0 - 27.0 * e1.pow(3) / 32.0) * sin(2.0 * mu) +
            (21.0 * e1 * e1 / 16.0 - 55.0 * e1.pow(4) / 32.0) * sin(4.0 * mu) +
            (151.0 * e1.pow(3) / 96.0) * sin(6.0 * mu) +
            (1097.0 * e1.pow(4) / 512.0) * sin(8.0 * mu)

        val sinP = sin(phi1)
        val cosP = cos(phi1)
        val tanP = tan(phi1)

        val n1 = WGS84_A / sqrt(1.0 - WGS84_E2 * sinP * sinP)
        val t1 = tanP * tanP
        val c1 = WGS84_EP2 * cosP * cosP
        val r1 = WGS84_A * (1.0 - WGS84_E2) / (1.0 - WGS84_E2 * sinP * sinP).pow(1.5)
        val d = x / (n1 * K0)

        val latRad = phi1 - (n1 * tanP / r1) * (
            d * d / 2.0 -
                (5.0 + 3.0 * t1 + 10.0 * c1 - 4.0 * c1 * c1 - 9.0 * WGS84_EP2) * d.pow(4) / 24.0 +
                (61.0 + 90.0 * t1 + 298.0 * c1 + 45.0 * t1 * t1 - 252.0 * WGS84_EP2 - 3.0 * c1 * c1) * d.pow(6) / 720.0
            )

        val lonOriginRad = Math.toRadians((safeZone - 1) * 6.0 - 180.0 + 3.0)
        val lonRad = lonOriginRad + (
            d -
                (1.0 + 2.0 * t1 + c1) * d.pow(3) / 6.0 +
                (5.0 - 2.0 * c1 + 28.0 * t1 - 3.0 * c1 * c1 + 8.0 * WGS84_EP2 + 24.0 * t1 * t1) * d.pow(5) / 120.0
            ) / cosP

        return LatLonPoint(
            lat = Math.toDegrees(latRad).coerceIn(-89.9999, 89.9999),
            lon = Math.toDegrees(lonRad).coerceIn(-180.0, 180.0)
        )
    }
}
