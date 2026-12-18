package com.example

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.GeoLayerDatabase
import com.example.domain.calc.BlockGridResolution
import com.example.domain.calc.GeoCalculator
import com.example.domain.calc.GeoCoordinateConverter
import com.example.domain.calc.OreReserveEstimator
import com.example.domain.calc.ReserveEstimationMethod
import com.example.domain.model.AssaySample
import com.example.domain.model.BoreholeData
import com.example.domain.model.MiningLawCategory
import com.example.domain.model.MiningLawsRepository
import com.example.export.KmlKmzImporter
import com.example.location.GpsFix
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AuditAndLawsTest {

    @Test
    fun miningLawsRepository_searchesByCategoryAndNormalizedArabicChars() {
        val all = MiningLawsRepository.searchArticles(MiningLawCategory.ALL, "")
        assertTrue(all.size >= 15)

        val processing = MiningLawsRepository.searchArticles(MiningLawCategory.PROCESSING, "")
        assertTrue(processing.isNotEmpty())
        assertTrue(processing.all { it.category == MiningLawCategory.PROCESSING })

        // Test Arabic 'ك' / 'ي' normalization
        val searchDiscovery = MiningLawsRepository.searchArticles(MiningLawCategory.ALL, "گواهينامه كشف")
        assertTrue(searchDiscovery.any { it.id == "discovery_certificate" })

        val noMatch = MiningLawsRepository.searchArticles(MiningLawCategory.ROYALTIES, "عنوان نامرتبط وجود ندارد")
        assertTrue(noMatch.isEmpty())
    }

    @Test
    fun geoCalculator_trueThickness3D_matchesAnalyticalGeometry() {
        // 1. Vertical hole intersecting horizontal bedding -> T = L
        assertEquals(
            25.0,
            GeoCalculator.trueThickness3D(
                apparentLength = 25.0,
                layerDipDeg = 0.0,
                layerDipDirectionDeg = 90.0,
                holePlungeDeg = 90.0,
                holeAzimuthDeg = 0.0
            ),
            1e-6
        )

        // 2. Vertical hole intersecting 30-deg dipping layer -> T = L * cos(30)
        assertEquals(
            40.0 * cos(Math.toRadians(30.0)),
            GeoCalculator.trueThickness3D(
                apparentLength = 40.0,
                layerDipDeg = 30.0,
                layerDipDirectionDeg = 120.0,
                holePlungeDeg = 90.0,
                holeAzimuthDeg = 0.0
            ),
            1e-6
        )

        // 3. Borehole orthogonal to 60-deg bedding (plunge 30 deg opposite to dipDir) -> T = L
        assertEquals(
            50.0,
            GeoCalculator.trueThickness3D(
                apparentLength = 50.0,
                layerDipDeg = 60.0,
                layerDipDirectionDeg = 90.0,
                holePlungeDeg = 30.0,
                holeAzimuthDeg = 270.0
            ),
            1e-6
        )

        // 4. Borehole parallel to bedding plane (plunge = dip, same azimuth) -> T = 0
        assertEquals(
            0.0,
            GeoCalculator.trueThickness3D(
                apparentLength = 35.0,
                layerDipDeg = 45.0,
                layerDipDirectionDeg = 90.0,
                holePlungeDeg = 45.0,
                holeAzimuthDeg = 90.0
            ),
            1e-6
        )

        // 5. Oblique azimuth check
        val dAz = Math.toRadians(145.0 - 90.0)
        val expected = 30.0 * abs(
            cos(Math.toRadians(55.0)) * sin(Math.toRadians(40.0)) * cos(dAz) -
                sin(Math.toRadians(55.0)) * cos(Math.toRadians(40.0))
        )
        assertEquals(
            expected,
            GeoCalculator.trueThickness3D(30.0, 40.0, 90.0, 55.0, 145.0),
            1e-6
        )
    }

    @Test
    fun oreReserveEstimator_providesUncertaintyBoundsSpacingAndQaWarnings() {
        // Borehole with overlapping intervals & out-of-depth anomaly
        val bh1 = BoreholeData(
            projectId = 1L,
            boreholeCode = "BH-01",
            eastingX = 412500.0,
            northingY = 3314200.0,
            elevationZ = 2140.0,
            totalDepthM = 80f,
            inclinationDeg = 90f,
            azimuthDeg = 0f,
            samples = listOf(
                AssaySample(sampleCode = "S1", fromDepthM = 30f, toDepthM = 55f, elementName = "Cu (%)", gradeValue = 1.4f),
                AssaySample(sampleCode = "S2", fromDepthM = 50f, toDepthM = 90f, elementName = "Cu (%)", gradeValue = 0.8f)
            )
        )
        val bh2 = BoreholeData(
            projectId = 1L,
            boreholeCode = "BH-02",
            eastingX = 412620.0,
            northingY = 3314200.0,
            elevationZ = 2145.0,
            totalDepthM = 100f,
            inclinationDeg = 90f,
            azimuthDeg = 0f,
            samples = listOf(
                AssaySample(sampleCode = "S3", fromDepthM = 35f, toDepthM = 75f, elementName = "Cu (%)", gradeValue = 1.1f)
            )
        )

        val estFine = OreReserveEstimator.estimate(
            boreholes = listOf(bh1, bh2),
            elementName = "Cu (%)",
            cutoffGrade = 0.3,
            specificGravity = 2.7,
            bufferMarginM = 25.0,
            method = ReserveEstimationMethod.BLOCK_MODEL_IDW,
            gridResolution = BlockGridResolution.FINE
        )
        assertNotNull(estFine)
        val est = estFine!!
        assertEquals(BlockGridResolution.FINE, est.gridResolution)
        assertEquals(16 * 16 * 10, est.totalGridBlocks)
        assertTrue(est.tonnageLowerBound < est.oreTonnageTonnes)
        assertTrue(est.tonnageUpperBound > est.oreTonnageTonnes)
        assertTrue(est.gradeLowerBound <= est.meanGrade)
        assertTrue(est.gradeUpperBound >= est.meanGrade)
        assertTrue(est.uncertaintyPercent >= 25.0)
        assertEquals(120.0, est.minBoreholeSpacingM, 1.0)
        assertTrue(est.qaWarnings.isNotEmpty())
        assertTrue(est.qaWarnings.any { it.contains("هم‌پوشانی") || it.contains("عمق") })
        assertTrue(est.qaWarnings.any { it.contains("گمانه") })
        assertFalse(est.screeningStatusLabel.contains("ذخیره قطعی"))
        assertTrue(est.engineeringDisclaimer.isNotBlank())
    }

    @Test
    fun geoCoordinateConverter_roundTripsIranZonesAndSouthernHemisphere() {
        val points = listOf(
            29.9465 to 55.8685, // Sarcheshmeh (Zone 40N)
            35.6892 to 51.3890, // Tehran (Zone 39N)
            38.0792 to 46.2887, // Tabriz (Zone 38N)
            36.2605 to 59.6168, // Mashhad (Zone 40N)
            -23.5505 to -46.6333 // Sao Paulo (Zone 23S)
        )
        for ((lat, lon) in points) {
            val utm = GeoCoordinateConverter.latLonToUtm(lat, lon)
            val back = GeoCoordinateConverter.utmToLatLon(utm.easting, utm.northing, utm.zone, utm.isNorth)
            val errorMeters = GeoCalculator.haversineMeters(lat, lon, back.lat, back.lon)
            assertTrue("UTM round-trip error too large ($errorMeters m) for ($lat, $lon)", errorMeters < 1.0)
        }
    }

    @Test
    fun gpsFix_distinguishesLiveAndCachedFixesWithAgeAndAccuracy() {
        val now = 1_750_000_000_000L
        val cachedStale = GpsFix(
            lat = 29.9465,
            lon = 55.8685,
            accuracyM = 28f,
            timestampMillis = now - 300_000L, // 5 minutes old
            isCached = true
        )
        val cachedSummary = cachedStale.formatStatusSummaryFa(now)
        assertTrue(cachedSummary.contains("کش‌شده"))
        assertTrue(cachedSummary.contains("5 دقیقه پیش"))
        assertTrue(cachedSummary.contains("±28m"))
        assertTrue(cachedSummary.contains("قدیمی"))

        val liveFix = GpsFix(
            lat = 29.9465,
            lon = 55.8685,
            accuracyM = 4f,
            timestampMillis = now - 2_000L,
            isCached = false
        )
        val liveSummary = liveFix.formatStatusSummaryFa(now)
        assertTrue(liveSummary.contains("GPS زنده"))
        assertTrue(liveSummary.contains("هم‌اکنون"))
        assertTrue(liveSummary.contains("±4m"))
        assertFalse(liveSummary.contains("قدیمی"))
    }

    @Test
    fun kmlKmzImporter_blocksXxeAndZipSlipPayloads() {
        val xxeKml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE foo [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
            <kml><Document><Placemark><name>&xxe;</name><Point><coordinates>55.8,29.9,0</coordinates></Point></Placemark></Document></kml>
        """.trimIndent()
        try {
            KmlKmzImporter.parseKmlString(xxeKml, 1L)
            fail("Expected IllegalStateException for DOCTYPE/ENTITY XML")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message!!.contains("DOCTYPE") || expected.message!!.contains("ENTITY"))
        }

        val context: Context = ApplicationProvider.getApplicationContext()
        val maliciousKmz = File(context.cacheDir, "zip_slip_test.kmz")
        ZipOutputStream(FileOutputStream(maliciousKmz)).use { zos ->
            zos.putNextEntry(ZipEntry("../../evil.txt"))
            zos.write("bad".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("doc.kml"))
            zos.write("<kml><Document/></kml>".toByteArray())
            zos.closeEntry()
        }
        try {
            KmlKmzImporter.readFeaturesFromUri(context, Uri.fromFile(maliciousKmz), 1L)
            fail("Expected IllegalStateException for zip-slip entry")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message!!.contains("نامعتبر"))
        } finally {
            maliciousKmz.delete()
        }
    }

    @Test
    fun roomDatabase_migrations1To5UpgradeCleanlyAndOpenRoom() = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        val dbName = "migration_test_${System.currentTimeMillis()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        // Create version 1 schema matching Entities.kt and insert a project
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `projects` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `regionName` TEXT NOT NULL, `description` TEXT NOT NULL, `scaleDenominator` INTEGER NOT NULL, `sectionAzimuthDeg` REAL NOT NULL, `gridSpacingMeters` REAL NOT NULL, `updatedAtMillis` INTEGER NOT NULL)"
                        )
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `layers` (`id` TEXT NOT NULL PRIMARY KEY, `projectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `rockTypeName` TEXT NOT NULL, `colorHex` INTEGER NOT NULL, `hatchPattern` TEXT NOT NULL, `thicknessMeters` REAL NOT NULL, `topDepthMeters` REAL NOT NULL, `dipAngleDeg` REAL NOT NULL, `strikeAzimuthDeg` REAL NOT NULL, `isVisible` INTEGER NOT NULL, `orderIndex` INTEGER NOT NULL, `pointsJson` TEXT NOT NULL, `notes` TEXT NOT NULL, FOREIGN KEY(`projectId`) REFERENCES `projects`(`id`) ON DELETE CASCADE)"
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_layers_projectId` ON `layers` (`projectId`)")
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `structures` (`id` TEXT NOT NULL PRIMARY KEY, `projectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `kind` TEXT NOT NULL, `colorHex` INTEGER NOT NULL, `dipAngleDeg` REAL NOT NULL, `pointsJson` TEXT NOT NULL, `isVisible` INTEGER NOT NULL, FOREIGN KEY(`projectId`) REFERENCES `projects`(`id`) ON DELETE CASCADE)"
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_structures_projectId` ON `structures` (`projectId`)")
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `boreholes` (`id` TEXT NOT NULL PRIMARY KEY, `projectId` INTEGER NOT NULL, `boreholeCode` TEXT NOT NULL, `eastingX` REAL NOT NULL, `northingY` REAL NOT NULL, `elevationZ` REAL NOT NULL, `totalDepthM` REAL NOT NULL, `inclinationDeg` REAL NOT NULL, `azimuthDeg` REAL NOT NULL, `intervalsJson` TEXT NOT NULL, `samplesJson` TEXT NOT NULL, FOREIGN KEY(`projectId`) REFERENCES `projects`(`id`) ON DELETE CASCADE)"
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_boreholes_projectId` ON `boreholes` (`projectId`)")
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `geo_catalog` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `category` TEXT NOT NULL, `nameFa` TEXT NOT NULL, `nameEn` TEXT NOT NULL, `colorHex` INTEGER NOT NULL, `hatchPattern` TEXT NOT NULL, `symbolCode` TEXT NOT NULL, `description` TEXT NOT NULL, `isCustom` INTEGER NOT NULL)"
                        )
                        db.execSQL(
                            "INSERT INTO `projects` (`id`, `name`, `regionName`, `description`, `scaleDenominator`, `sectionAzimuthDeg`, `gridSpacingMeters`, `updatedAtMillis`) VALUES (1, 'پروژه تست', 'کرمان', 'توصیف', 5000, 90.0, 20.0, 1000)"
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        helper.writableDatabase.close()

        // Now open with Room running MIGRATION_1_2 -> MIGRATION_2_3 -> MIGRATION_3_4 -> MIGRATION_4_5
        val roomDb = Room.databaseBuilder(context, GeoLayerDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .addMigrations(
                GeoLayerDatabase.MIGRATION_1_2,
                GeoLayerDatabase.MIGRATION_2_3,
                GeoLayerDatabase.MIGRATION_3_4,
                GeoLayerDatabase.MIGRATION_4_5
            )
            .build()
        try {
            val projects = roomDb.projectDao().observeAllProjects().first()
            assertEquals(1, projects.size)
            assertEquals("پروژه تست", projects.first().name)
            roomDb.clinoDao().insert(
                com.example.data.local.entity.ClinoMeasurementEntity(
                    id = "c1",
                    projectId = 1L,
                    label = "شیب تست",
                    dipDeg = 42f,
                    dipDirectionDeg = 135f,
                    strikeDeg = 45f,
                    latitude = 29.95,
                    longitude = 55.87,
                    altitudeM = 2100.0,
                    gpsAccuracyM = 5f
                )
            )
            assertEquals(5, roomDb.openHelper.readableDatabase.version)
            assertTrue(roomDb.openHelper.readableDatabase.query("SELECT * FROM clino_measurements").use { it.count == 1 })
            assertTrue(roomDb.openHelper.readableDatabase.query("SELECT photosJson FROM map_features").use { it.columnCount == 1 })
        } finally {
            roomDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun cameraPhotoUri_decodesAndRunsOfflineRockAndFaultAnalysis() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val cacheDir = context.cacheDir.apply { if (!exists()) mkdirs() }
        val photoFile = File(cacheDir, "rock_scan_regression.jpg")

        // Write a real JPEG with contrasting diagonal band & layered background
        val srcBmp = android.graphics.Bitmap.createBitmap(320, 240, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(srcBmp)
        canvas.drawColor(android.graphics.Color.rgb(165, 160, 148))
        val linePaint = android.graphics.Paint().apply {
            color = android.graphics.Color.rgb(45, 40, 38)
            strokeWidth = 6f
        }
        canvas.drawLine(40f, 220f, 260f, 20f, linePaint)
        FileOutputStream(photoFile).use { out ->
            srcBmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, out)
        }
        srcBmp.recycle()

        try {
            val fileProviderUri = androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                photoFile
            )
            val decoded = com.example.util.UriBitmapDecoder.decodeScaledBitmap(
                context = context,
                uri = fileProviderUri,
                maxDim = 1280
            )
            assertEquals(android.graphics.Bitmap.Config.ARGB_8888, decoded.config)
            assertTrue(decoded.width > 0 && decoded.height > 0)

            val rockResult = com.example.ai.OfflineRockVisionAnalyzer.analyzeOffline(
                bitmap = decoded,
                fieldClues = com.example.ai.RockFieldClues(),
                fieldNotes = "",
                catalogItems = emptyList()
            )
            assertTrue(rockResult.rockNameFa.isNotBlank())
            assertTrue(rockResult.isOfflineResult)

            val faultResult = com.example.ai.OfflineFaultOpenCvAnalyzer.analyzeOffline(
                bitmap = decoded,
                fieldClues = com.example.ai.FaultFieldClues(),
                fieldNotes = ""
            )
            assertTrue(faultResult.faultNameFa.isNotBlank())
            assertNotNull(faultResult.overlayBitmap)
            assertTrue(faultResult.measuredDipDeg in 5f..90f)
            decoded.recycle()
        } finally {
            photoFile.delete()
        }
    }
}
