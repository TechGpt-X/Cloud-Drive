package com.cloudgallery.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CloudGalleryInstrumentedTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun appLaunchesOnPhotosAndNavigatesAcrossAllFiveTabs() {
        composeTestRule.onNodeWithText("Photos").assertIsDisplayed()
        composeTestRule.onNodeWithText("Albums").performClick()
        composeTestRule.onNodeWithText("Smart Collections").assertIsDisplayed()
        composeTestRule.onNodeWithText("Files").performClick()
        composeTestRule.onNodeWithText("Accounts").performClick()
        composeTestRule.onNodeWithText("Settings").performClick()
        composeTestRule.onNodeWithText("Show all accounts together").assertIsDisplayed()
    }
}
