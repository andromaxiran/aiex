package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.data.local.entity.ProjectEntity
import com.example.domain.calc.DemTerrainParser
import com.example.domain.calc.OfflineRoadAlignmentEngine
import com.example.domain.calc.RoadDesignConfig
import com.example.domain.calc.RoadOptimizationMode
import com.example.domain.model.FieldMapFeature
import com.example.domain.model.LatLonPoint
import com.example.domain.model.MapFeatureType
import com.example.export.GeoExporter
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OfflineRoadAlignmentTest {

    @Test
    fun parseEsriAsciiAndOptimizeAlignment_avoidsSteepPeakAndExportsValidKml() {
        // 15x15 ASCII DEM with a 900m steep spire in the center blocking the direct path,
        // while northern corridor stays flat at ~1000m..1040m.
        val rows = 15
        val cols = 15
        val sb = StringBuilder()
        sb.append("ncols $cols\n")
        sb.append("nrows $rows\n")
        sb.append("xllcorner 55.850\n")
        sb.append("yllcorner 29.940\n")
        sb.append("cellsize 0.002\n")
        sb.append("NODATA_value -9999\n")
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val baseZ = 1000.0 + c * 3.0
                val peak = if (r in 5..9 && c in 5..9) 850.0 else 0.0
                sb.append((baseZ + peak).toInt()).append(' ')
            }
            sb.append('\n')
        }

        val dem = DemTerrainParser.parseEsriAsciiGrid(sb.toString(), "test_mountain.asc")
        assertEquals(15, dem.cols)
        assertEquals(15, dem.rows)
        assertTrue(dem.maxElevM > 1800f)

        val start = LatLonPoint(29.954, 55.854)
        val end = LatLonPoint(29.954, 55.876)
        val result = OfflineRoadAlignmentEngine.optimizeAlignment(
            dem = dem,
            start = start,
            end = end,
            config = RoadDesignConfig(
                mode = RoadOptimizationMode.MIN_GRADE,
                maxGradePercent = 8f,
                roadWidthM = 8f
            )
        )

        assertTrue(result.pathPoints.size >= 4)
        // Verify route steered clear of the 1850m spire peak
        val maxRouteElev = result.pathPoints.maxOf { it.elevationM }
        assertTrue("Expected route to bypass 1850m peak, got $maxRouteElev", maxRouteElev < 1250f)
        assertTrue(result.totalLength3DM > result.straightDistanceM)
        assertTrue(result.aiRecommendationsFa.isNotEmpty())

        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val kmlFile = GeoExporter.exportRoadAlignmentKml(
            context = ctx,
            project = ProjectEntity(name = "پروژه جاده", regionName = "سیرجان", description = ""),
            result = result,
            routeName = "مسیر تست معدن"
        )
        assertTrue(kmlFile.exists())
        val kmlText = kmlFile.readText(Charsets.UTF_8)
        assertTrue("<LineString>" in kmlText)
        assertTrue("<coordinates>" in kmlText)
        assertTrue("مسیر تست معدن" in kmlText)
        kmlFile.delete()
    }

    @Test
    fun parseXyzCsv_interpolatesElevationsAndRespectsFaultAvoidance() {
        val csv = """
            lat,lon,elev
            29.940,55.850,1500
            29.940,55.880,1520
            29.960,55.850,1530
            29.960,55.880,1600
            29.950,55.865,1550
        """.trimIndent()
        val dem = DemTerrainParser.parseXyzCsv(csv, "points.csv")
        assertTrue(dem.isRealImportedDem)
        assertEquals(64, dem.cols)

        val faultFeature = FieldMapFeature(
            projectId = 1L,
            name = "گسل اصلی کریدور",
            type = MapFeatureType.POINT,
            colorHex = 0xFFD32F2F,
            coordinates = listOf(LatLonPoint(29.950, 55.865)),
            notes = "گسل فعال"
        )
        val res = OfflineRoadAlignmentEngine.optimizeAlignment(
            dem = dem,
            start = LatLonPoint(29.942, 55.852),
            end = LatLonPoint(29.958, 55.878),
            config = RoadDesignConfig(avoidFaultZones = true),
            mapFeatures = listOf(faultFeature)
        )
        assertEquals(1, res.faultCrossingsAvoided)
        assertTrue(res.pathPoints.size >= 3)
    }
}
