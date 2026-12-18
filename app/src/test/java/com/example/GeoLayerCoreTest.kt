package com.example

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.GeoLayerDatabase
import com.example.data.repository.GeoRepository
import com.example.domain.calc.GeoCalculator
import com.example.domain.model.*
import com.example.export.GeoExporter
import com.example.export.KmlKmzImporter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GeoLayerCoreTest {

    private lateinit var context: Context
    private lateinit var db: GeoLayerDatabase
    private lateinit var repo: GeoRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, GeoLayerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = GeoRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `saving section does not cascade delete layers or boreholes`() = runTest {
        val pid = repo.ensureDefaultSampleProject()
        val initialLayers = repo.observeLayers(pid).first()
        val initialBoreholes = repo.observeBoreholes(pid).first()
        assertEquals(3, initialLayers.size)
        assertEquals(1, initialBoreholes.size)

        val addedLayer = GeoLayerItem(
            name = "لایه جدید تست",
            rockTypeName = "شیل",
            colorHex = 0xFFA1887FL,
            points = listOf(GeoPoint2D(10f, 10f), GeoPoint2D(100f, 10f), GeoPoint2D(100f, 60f))
        )
        repo.saveSection(pid, initialLayers + addedLayer, emptyList())

        val afterLayers = repo.observeLayers(pid).first()
        val afterBoreholes = repo.observeBoreholes(pid).first()
        assertEquals(4, afterLayers.size)
        assertEquals(1, afterBoreholes.size)
    }

    @Test
    fun `section and borehole exports are generated separately`() = runTest {
        val pid = repo.ensureDefaultSampleProject()
        val project = repo.getProject(pid)!!
        val layers = repo.observeLayers(pid).first()
        val structures = repo.observeStructures(pid).first()
        val boreholes = repo.observeBoreholes(pid).first()

        val secPng = GeoExporter.exportSectionPng(context, project, layers, structures)
        val bhPng = GeoExporter.exportBoreholeLogPng(context, project, boreholes.first())
        val secSvg = GeoExporter.exportSvg(context, project, layers, structures)
        val secDxf = GeoExporter.exportDxf(context, project, layers, structures)
        val layersCsv = GeoExporter.exportLayersCsv(context, project, layers, structures)
        val bhCsv = GeoExporter.exportBoreholesCsv(context, project, boreholes)

        assertTrue(secPng.exists() && secPng.length() > 0L)
        assertTrue(bhPng.exists() && bhPng.length() > 0L)
        assertTrue(secSvg.exists() && secSvg.readText().contains("<svg"))
        assertTrue(secDxf.exists() && secDxf.readText().contains("LWPOLYLINE"))
        assertTrue(layersCsv.readText().contains("لایه"))
        assertFalse(layersCsv.readText().contains("BH-01"))
        assertTrue(bhCsv.readText().contains("BH-01"))
        assertFalse(bhCsv.readText().contains("ساختار"))
    }

    @Test
    fun `clino strike calculation follows right hand rule`() {
        assertEquals(0.0, GeoCalculator.strikeFromDipDirection(90.0), 0.01)
        assertEquals(270.0, GeoCalculator.strikeFromDipDirection(0.0), 0.01)
        assertEquals(90.0, GeoCalculator.strikeFromDipDirection(180.0), 0.01)
    }

    @Test
    fun `field map features persist and export to geojson and kml`() = runTest {
        val pid = repo.ensureDefaultSampleProject()
        val project = repo.getProject(pid)!!
        val initial = repo.observeMapFeatures(pid).first()
        assertEquals(2, initial.size)

        val line = FieldMapFeature(
            projectId = pid,
            name = "مسیر پیمایش 1",
            type = MapFeatureType.POLYLINE,
            colorHex = 0xFFE53935,
            coordinates = listOf(LatLonPoint(29.9465, 55.8685), LatLonPoint(29.9555, 55.8685)),
            notes = "رگه کوارتز"
        )
        repo.upsertMapFeature(line)

        val track = FieldMapFeature(
            projectId = pid,
            name = "ترک پیمایش صحرایی",
            type = MapFeatureType.TRACK,
            colorHex = 0xFFFF5722,
            coordinates = listOf(
                LatLonPoint(29.9465, 55.8685),
                LatLonPoint(29.9475, 55.8695),
                LatLonPoint(29.9485, 55.8705)
            ),
            notes = "مدت پیمایش: 01:30"
        )
        repo.upsertMapFeature(track)

        val after = repo.observeMapFeatures(pid).first()
        assertEquals(4, after.size)

        val lengthM = GeoCalculator.polylineLengthMeters(line.coordinates)
        assertTrue(lengthM in 950.0..1050.0)

        val poly = after.first { it.type == MapFeatureType.POLYGON }
        assertTrue(GeoCalculator.geographicPolygonAreaSqMeters(poly.coordinates) > 10000.0)

        val tempPhoto = java.io.File(context.cacheDir, "test_outcrop.jpg").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()))
        }
        val editedLine = line.copy(
            name = "مسیر ویرایش‌شده",
            notes = "رگه کوارتز با پیوست عکس",
            photoPaths = listOf(tempPhoto.absolutePath)
        )
        repo.upsertMapFeature(editedLine)
        val reloadedLine = repo.observeMapFeatures(pid).first().first { it.id == line.id }
        assertEquals("مسیر ویرایش‌شده", reloadedLine.name)
        assertEquals(listOf(tempPhoto.absolutePath), reloadedLine.photoPaths)

        val afterEdited = repo.observeMapFeatures(pid).first()
        val geoJson = GeoExporter.exportFieldMapGeoJson(context, project, afterEdited)
        val kml = GeoExporter.exportFieldMapKml(context, project, afterEdited)
        val kmz = GeoExporter.exportFieldMapKmz(context, project, listOf(reloadedLine), fileTag = reloadedLine.name)
        assertTrue(geoJson.exists() && geoJson.readText().contains("FeatureCollection") && geoJson.readText().contains("TRACK"))
        assertTrue(kml.exists() && kml.readText().contains("<kml") && kml.readText().contains("ترک پیمایش صحرایی"))
        assertTrue(kmz.exists() && kmz.length() > 0L)

        java.util.zip.ZipFile(kmz).use { zip ->
            assertNotNull(zip.getEntry("doc.kml"))
            assertNotNull(zip.getEntry("files/${tempPhoto.name}"))
            val docText = zip.getInputStream(zip.getEntry("doc.kml")).bufferedReader().readText()
            assertTrue(docText.contains("files/${tempPhoto.name}"))
        }

        val allKmz = GeoExporter.exportFieldMapKmz(context, project, afterEdited)
        val importedFromKml = KmlKmzImporter.readFeaturesFromUri(context, Uri.fromFile(kml), pid)
        val importedFromKmz = KmlKmzImporter.readFeaturesFromUri(context, Uri.fromFile(allKmz), pid)
        assertEquals(4, importedFromKml.size)
        assertEquals(4, importedFromKmz.size)
        assertTrue(importedFromKmz.any { it.type == MapFeatureType.POINT && it.name == "رخنمون معدنی نمونه" })
        assertTrue(importedFromKmz.any { it.type == MapFeatureType.POLYGON && it.coordinates.size == 4 })
    }

    @Test
    fun `kml parser handles gxTrack cdata and kml colors`() {
        val sampleKml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <kml xmlns="http://www.opengis.net/kml/2.2" xmlns:gx="http://www.google.com/kml/ext/2.2">
              <Document>
                <Style id="zoneStyle">
                  <PolyStyle><color>8000ff00</color></PolyStyle>
                </Style>
                <Placemark>
                  <name>تراک صحرایی</name>
                  <description><![CDATA[<b>برداشت مسیر</b><br/>روز اول]]></description>
                  <gx:Track>
                    <gx:coord>55.8685 29.9465 2140</gx:coord>
                    <gx:coord>55.8695 29.9475 2145</gx:coord>
                  </gx:Track>
                </Placemark>
                <Placemark>
                  <name>زون سبز</name>
                  <styleUrl>#zoneStyle</styleUrl>
                  <Polygon>
                    <outerBoundaryIs><LinearRing><coordinates>
                      55.86,29.94,0 55.87,29.94,0 55.87,29.95,0 55.86,29.94,0
                    </coordinates></LinearRing></outerBoundaryIs>
                  </Polygon>
                </Placemark>
              </Document>
            </kml>
        """.trimIndent()

        val parsed = KmlKmzImporter.parseKmlString(sampleKml, 1L)
        assertEquals(2, parsed.size)
        assertEquals(MapFeatureType.TRACK, parsed[0].type)
        assertEquals(2, parsed[0].coordinates.size)
        assertTrue(parsed[0].notes.contains("برداشت مسیر"))
        assertEquals(MapFeatureType.POLYGON, parsed[1].type)
        assertEquals(3, parsed[1].coordinates.size)
        assertEquals(0xFF00FF00L, parsed[1].colorHex)
    }

    @Test
    fun `clino measurement persists GPS coordinates and altitude`() = runTest {
        val pid = repo.ensureDefaultSampleProject()
        val m = com.example.data.local.entity.ClinoMeasurementEntity(
            id = "clino-gps-1",
            projectId = pid,
            label = "لایه آهک شمالی",
            dipDeg = 32.5f,
            dipDirectionDeg = 120f,
            strikeDeg = 30f,
            latitude = 29.94812,
            longitude = 55.87123,
            altitudeM = 2150.0,
            gpsAccuracyM = 4.5f
        )
        repo.saveClinoMeasurement(m)
        val saved = repo.observeClinoMeasurements(pid).first().firstOrNull { it.id == "clino-gps-1" }
        assertNotNull(saved)
        assertEquals(29.94812, saved!!.latitude!!, 1e-5)
        assertEquals(55.87123, saved.longitude!!, 1e-5)
        assertEquals(2150.0, saved.altitudeM!!, 0.1)
        assertEquals(4.5f, saved.gpsAccuracyM!!, 0.1f)
    }

    @Test
    fun `multi borehole ore reserve estimator calculates tonnage grade and 3d blocks`() {
        val bh1 = BoreholeData(
            projectId = 1L,
            boreholeCode = "BH-01",
            eastingX = 412500.0,
            northingY = 3314200.0,
            elevationZ = 2140.0,
            totalDepthM = 120f,
            inclinationDeg = 90f,
            azimuthDeg = 0f,
            samples = listOf(
                AssaySample(sampleCode = "S1", fromDepthM = 40f, toDepthM = 70f, elementName = "Cu (%)", gradeValue = 1.2f),
                AssaySample(sampleCode = "S2", fromDepthM = 70f, toDepthM = 100f, elementName = "Cu (%)", gradeValue = 0.9f)
            )
        )
        val bh2 = BoreholeData(
            projectId = 1L,
            boreholeCode = "BH-02",
            eastingX = 412600.0,
            northingY = 3314200.0,
            elevationZ = 2145.0,
            totalDepthM = 120f,
            inclinationDeg = 90f,
            azimuthDeg = 0f,
            samples = listOf(
                AssaySample(sampleCode = "S3", fromDepthM = 45f, toDepthM = 85f, elementName = "Cu (%)", gradeValue = 1.5f)
            )
        )
        val bh3 = BoreholeData(
            projectId = 1L,
            boreholeCode = "BH-03",
            eastingX = 412550.0,
            northingY = 3314280.0,
            elevationZ = 2142.0,
            totalDepthM = 120f,
            inclinationDeg = 90f,
            azimuthDeg = 0f,
            samples = listOf(
                AssaySample(sampleCode = "S4", fromDepthM = 50f, toDepthM = 90f, elementName = "Cu (%)", gradeValue = 1.1f)
            )
        )

        val estIdw = com.example.domain.calc.OreReserveEstimator.estimate(
            boreholes = listOf(bh1, bh2, bh3),
            elementName = "Cu (%)",
            cutoffGrade = 0.3,
            specificGravity = 2.7,
            bufferMarginM = 25.0,
            method = com.example.domain.calc.ReserveEstimationMethod.BLOCK_MODEL_IDW
        )
        assertNotNull(estIdw)
        assertEquals(3, estIdw!!.boreholeCount)
        assertEquals(3, estIdw.mineralizedBoreholeCount)
        assertTrue(estIdw.oreTonnageTonnes > 100_000.0)
        assertTrue(estIdw.meanGrade in 0.8..1.6)
        assertTrue(estIdw.containedMetalAmount > 1_000.0)
        assertTrue(estIdw.oreBlocks3D.isNotEmpty())

        val estPoly = com.example.domain.calc.OreReserveEstimator.estimate(
            boreholes = listOf(bh1, bh2, bh3),
            elementName = "Cu (%)",
            cutoffGrade = 0.3,
            specificGravity = 2.7,
            bufferMarginM = 25.0,
            method = com.example.domain.calc.ReserveEstimationMethod.POLYGONAL_HULL
        )
        assertNotNull(estPoly)
        assertTrue(estPoly!!.influenceAreaSqM > 4000.0)
        assertEquals(estPoly.oreVolumeCubicM * 2.7, estPoly.oreTonnageTonnes, 1.0)
    }
}
