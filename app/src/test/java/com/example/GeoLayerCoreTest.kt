package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.GeoLayerDatabase
import com.example.data.repository.GeoRepository
import com.example.domain.calc.GeoCalculator
import com.example.domain.model.*
import com.example.export.GeoExporter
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
}
