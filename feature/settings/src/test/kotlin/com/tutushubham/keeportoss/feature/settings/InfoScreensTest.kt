package com.tutushubham.keeportoss.feature.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class InfoScreensTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun aHelpTopicOpensFromTheList() {
        rule.setContent {
            var topic by remember { mutableStateOf<String?>(null) }
            HelpRoute(topicId = topic, onOpen = { topic = it }, onBack = {})
        }

        rule.onNodeWithText("Removing and restoring").performClick()

        rule.onNodeWithText("When is something removed?").assertIsDisplayed()
    }

    @Test
    fun aboutOpensThePrivacyPolicyInTheBrowser() {
        rule.setContent { AboutRoute(onBack = {}) }

        rule.onNodeWithText("Privacy policy").performScrollTo().performClick()

        val opened = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertEquals(PRIVACY_POLICY_URL, opened.dataString)
    }
}
