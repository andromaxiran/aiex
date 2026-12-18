package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.ai.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OfflineRockVisionTest {

    @Test
    fun offlineVision_detectsDarkUniformRockAsBasalt() {
        val bmp = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(42, 46, 50))
        val metrics = OfflineRockVisionAnalyzer.extractMetrics(bmp)
        assertTrue(metrics.meanBrightness < 0.25f)
        assertTrue(metrics.grainCoarseness < 0.25f)

        val result = OfflineRockVisionAnalyzer.analyzeOffline(
            bitmap = bmp,
            fieldClues = RockFieldClues(
                hardness = FieldHardnessClue.HARD,
                acidReaction = FieldAcidClue.NO_REACTION
            ),
            fieldNotes = "",
            catalogItems = emptyList()
        )
        bmp.recycle()

        assertTrue(result.isOfflineResult)
        assertEquals("بازالت", result.rockNameFa)
        assertTrue(result.alternatives.isNotEmpty())
    }

    @Test
    fun offlineVision_detectsStrongAcidCarbonateAsLimestoneOrMarble() {
        val bmp = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(175, 178, 170))
        val result = OfflineRockVisionAnalyzer.analyzeOffline(
            bitmap = bmp,
            fieldClues = RockFieldClues(
                acidReaction = FieldAcidClue.STRONG_FIZZ,
                hardness = FieldHardnessClue.MEDIUM,
                texture = FieldTextureClue.FINE_UNIFORM
            ),
            fieldNotes = "فسیل",
            catalogItems = emptyList()
        )
        bmp.recycle()

        assertEquals("سنگ آهک", result.rockNameFa)
        assertTrue(result.confidencePercent >= 65)
    }

    @Test
    fun offlineVision_detectsGreenMalachiteByColorAndAcid() {
        val bmp = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(32, 165, 118))
        val result = OfflineRockVisionAnalyzer.analyzeOffline(
            bitmap = bmp,
            fieldClues = RockFieldClues(
                acidReaction = FieldAcidClue.STRONG_FIZZ,
                colorGroup = FieldColorGroup.METALLIC_VIVID
            ),
            fieldNotes = "رگه سبز مس",
            catalogItems = emptyList()
        )
        bmp.recycle()

        assertEquals("مالاکیت", result.rockNameFa)
    }

    @Test
    fun offlineGuide_filtersByAcidAndHardnessAccurately() {
        val strongAcidRocks = OfflineRockKnowledgeBase.filterGuideProfiles(
            catalogItems = emptyList(),
            colorFilter = null,
            textureFilter = null,
            hardnessFilter = null,
            acidFilter = FieldAcidClue.STRONG_FIZZ,
            query = ""
        ).map { it.nameFa }

        assertTrue("سنگ آهک" in strongAcidRocks)
        assertTrue("مرمر" in strongAcidRocks)
        assertFalse("گرانیت" in strongAcidRocks)
    }
}
