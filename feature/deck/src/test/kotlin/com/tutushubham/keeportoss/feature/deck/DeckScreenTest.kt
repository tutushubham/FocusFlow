package com.tutushubham.keeportoss.feature.deck

import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.SavedStateHandle
import com.tutushubham.keeportoss.core.decisions.Decision
import com.tutushubham.keeportoss.core.decisions.ProgressStore
import io.github.tutushubham.testing.FakeMediaSource
import io.github.tutushubham.testing.testMediaItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DeckScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val folder = TemporaryFolder()

    private val media = FakeMediaSource(mapOf("Camera" to listOf(testMediaItem(1), testMediaItem(2), testMediaItem(3))))
    private val progress by lazy {
        ProgressStore(PreferenceDataStoreFactory.create { File(folder.root, "deck.preferences_pb") })
    }

    private fun stored() = runBlocking { progress.load("Camera", runBlocking { media.version() }) }

    private fun show() {
        rule.setContent {
            DeckScreen(
                onBack = {},
                viewModel =
                    remember {
                        DeckViewModel(SavedStateHandle(mapOf("albumId" to "Camera", "title" to "Camera")), media, progress)
                    },
            )
        }
        waitFor("0 marked to toss")
    }

    private fun waitFor(text: String) {
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun tap(label: String) = rule.onNodeWithContentDescription(label).performClick()

    @Test
    fun buttonsDecideTheWholeAlbumAndEveryDecisionIsSaved() {
        show()
        rule.onNodeWithContentDescription("Undo last decision").assertIsNotEnabled()

        tap("Toss this photo")
        waitFor("2 of 3")
        tap("Keep this photo")
        waitFor("3 of 3")
        tap("Toss this photo")
        waitFor("All 3 reviewed")

        rule.onNodeWithText("2 marked to toss").assertIsDisplayed()
        assertEquals(2, stored().values.count { it == Decision.Toss })
        assertEquals(3, stored().size)
    }

    @Test
    fun undoTakesTheLastDecisionBack() {
        show()
        tap("Toss this photo")
        waitFor("2 of 3")

        tap("Undo last decision")

        waitFor("1 of 3")
        rule.onNodeWithText("0 marked to toss").assertIsDisplayed()
        assertEquals(emptyMap<Long, Decision>(), stored())
    }

    @Test
    fun swipeLeftTosses() {
        show()

        rule.onNodeWithTag(CARD_TAG).performTouchInput { swipeLeft() }

        waitFor("2 of 3")
        assertEquals(listOf(Decision.Toss), stored().values.toList())
    }

    @Test
    fun reopeningContinuesAtTheFirstUndecided() {
        runBlocking { progress.save("Camera", media.version(), mapOf(1L to Decision.Keep)) }

        show()

        waitFor("2 of 3")
    }

    @Test
    fun anItemRemovedElsewhereIsSkippedWithANotice() {
        show()

        media.library.value = mapOf("Camera" to listOf(testMediaItem(1), testMediaItem(2)))

        waitFor("1 photo is gone and was skipped")
    }
}
