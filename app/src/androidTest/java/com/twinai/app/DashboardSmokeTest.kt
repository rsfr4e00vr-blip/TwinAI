package com.twinai.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DashboardSmokeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun dashboardLaunchesAndEveryMainTabCanBeOpened() {
        composeRule.onNodeWithText("TwinAI").assertIsDisplayed()
        composeRule.onNodeWithText("Overview").assertIsDisplayed()

        listOf("Hub", "Battery", "Chat", "Memory", "Projects", "Devices", "Overview").forEach { tab ->
            composeRule.onNodeWithText(tab).performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText(tab).assertIsSelected()
        }
    }
}
