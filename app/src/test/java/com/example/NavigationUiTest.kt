package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NavigationUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun navigateToAllMenuItems_doesNotCrashOrBlank() {
        val tags = listOf(
            "menu_projects",
            "menu_editor",
            "menu_layers",
            "menu_boreholes",
            "menu_clino",
            "menu_field_map",
            "menu_rock_id",
            "menu_3d",
            "menu_export",
            "menu_database",
            "menu_calculators",
            "menu_about"
        )
        for (tag in tags) {
            rule.onNodeWithTag(tag).performScrollTo().performClick()
            rule.waitForIdle()
            rule.onNodeWithTag("back_button").assertIsDisplayed().performClick()
            rule.waitForIdle()
        }
    }

    @Test
    fun boreholeLogging_autoIncrementsFromDepthByPointOne() {
        rule.onNodeWithTag("menu_boreholes").performScrollTo().performClick()
        rule.waitForIdle()

        rule.onNodeWithTag("add_interval_BH-01").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("interval_from_input").assertTextContains("180.1")
        rule.onNodeWithTag("interval_save_next_button").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("interval_from_input").assertTextContains("250.2")
        rule.onNodeWithTag("interval_save_button").performClick()
        rule.waitForIdle()

        rule.onNodeWithTag("add_sample_BH-01").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("sample_from_input").assertTextContains("180.1")
        rule.onNodeWithTag("sample_save_next_button").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("sample_from_input").assertTextContains("200.2")
        rule.onNodeWithTag("sample_save_button").performClick()
        rule.waitForIdle()
    }

    @Test
    fun offlineRockIdentifier_tabsAndOfflineClueAnalysis() {
        rule.onNodeWithTag("menu_rock_id").performScrollTo().performClick()
        rule.waitForIdle()

        rule.onNodeWithTag("rock_tab_guide").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("guide_search_input").assertIsDisplayed()
        rule.onNodeWithTag("guide_rock_card_limestone").performScrollTo().assertIsDisplayed()

        rule.onNodeWithTag("rock_tab_vision").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("rock_notes_input").performScrollTo().performTextInput("آهک")
        rule.onNodeWithTag("rock_analyze_offline_button").performScrollTo().performClick()
        rule.waitForIdle()

        rule.onNodeWithTag("rock_result_card").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("rock_save_to_map").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("rock_map_lat_input").performTextReplacement("29.9512")
        rule.onNodeWithTag("rock_map_lon_input").performTextReplacement("55.8691")
        rule.onNodeWithTag("rock_map_save_only_button").performClick()
        rule.waitForIdle()
    }

    @Test
    fun clinoScreen_recordsMeasurementWithManualGps() {
        rule.onNodeWithTag("menu_clino").performScrollTo().performClick()
        rule.waitForIdle()

        rule.onNodeWithTag("clino_lazy_list").performScrollToIndex(1)
        rule.waitForIdle()
        rule.onNodeWithTag("clino_fetch_gps_button").assertIsDisplayed()
        rule.onNodeWithTag("clino_lat_input").performScrollTo().performTextReplacement("29.9501")
        rule.onNodeWithTag("clino_lon_input").performScrollTo().performTextReplacement("55.8702")
        rule.onNodeWithTag("clino_record_button").performScrollTo().performClick()
        rule.waitForIdle()
    }
}
