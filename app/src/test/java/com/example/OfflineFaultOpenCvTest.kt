package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.example.ai.*
import com.example.domain.model.StructureKind
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OfflineFaultOpenCvTest {

    @Test
    fun offlineFaultAnalyzer_detectsNormalFaultWithHangingWallDownAndOverlayBitmap() {
        val w = 160
        val h = 160
        val pixels = IntArray(w * h) { Color.rgb(210, 200, 185) }
        val faultPlaneX = { y: Int -> (35f + (y - 10f) * (90f / 140f)).toInt() }

        for (y in 0 until h) {
            val fx = faultPlaneX(y)
            for (x in 0 until w) {
                val isFaultTrace = kotlin.math.abs(x - fx) <= 2 && y in 8..152
                val isLeftMarkerBed = x < fx - 3 && y in 48..62
                val isRightMarkerBed = x > fx + 3 && y in 88..102 // Hanging wall shifted DOWN by 40px
                if (isFaultTrace) {
                    pixels[y * w + x] = Color.rgb(20, 20, 20)
                } else if (isLeftMarkerBed || isRightMarkerBed) {
                    pixels[y * w + x] = Color.rgb(50, 50, 50)
                }
            }
        }

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)

        val result = OfflineFaultOpenCvAnalyzer.analyzeOffline(
            bitmap = bmp,
            fieldClues = FaultFieldClues(
                wallMotion = FaultWallMotionClue.HANGING_DOWN,
                dipAngle = FaultDipClue.MODERATE_STEEP
            ),
            fieldNotes = ""
        )
        bmp.recycle()

        assertTrue(result.isOfflineResult)
        assertEquals(FaultClassificationType.NORMAL, result.faultType)
        assertEquals(StructureKind.NORMAL_FAULT, result.structureKind)
        assertNotNull(result.overlayBitmap)
        assertTrue(
            "Expected confidence >= 65 but was ${result.confidencePercent}, dip=${result.measuredDipDeg}, summary=${result.visualEvidenceSummary}",
            result.confidencePercent >= 65
        )
        assertTrue(result.alternatives.isNotEmpty())
        result.overlayBitmap?.recycle()
    }

    @Test
    fun offlineFaultAnalyzer_detectsThrustFaultOnLowAngleCompressionalClues() {
        val result = OfflineFaultOpenCvAnalyzer.analyzeOffline(
            bitmap = null,
            fieldClues = FaultFieldClues(
                wallMotion = FaultWallMotionClue.HANGING_UP,
                dipAngle = FaultDipClue.LOW_ANGLE
            ),
            fieldNotes = "راندگی کم‌شیب"
        )

        assertTrue(result.isOfflineResult)
        assertEquals(FaultClassificationType.THRUST, result.faultType)
        assertEquals(StructureKind.REVERSE_FAULT, result.structureKind)
        assertTrue(result.measuredDipDeg < 45f)
    }

    @Test
    fun offlineFaultAnalyzer_detectsStrikeSlipFaultFromHorizontalSlickensides() {
        val result = OfflineFaultOpenCvAnalyzer.analyzeOffline(
            bitmap = null,
            fieldClues = FaultFieldClues(
                wallMotion = FaultWallMotionClue.HORIZONTAL_SLIP,
                dipAngle = FaultDipClue.NEAR_VERTICAL,
                surfaceFeature = FaultSurfaceClue.HORIZONTAL_SLICKENSIDE
            ),
            fieldNotes = "امتدادلغز راست‌گرد"
        )

        assertEquals(FaultClassificationType.STRIKE_SLIP, result.faultType)
        assertEquals(StructureKind.STRIKE_SLIP_FAULT, result.structureKind)
        assertTrue(result.measuredDipDeg >= 75f)
    }
}
