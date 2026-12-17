package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
}
