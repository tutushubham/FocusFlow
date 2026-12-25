package com.tutushubham.keeportoss.feature.deck

import android.Manifest.permission.READ_MEDIA_IMAGES
import android.Manifest.permission.READ_MEDIA_VIDEO
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.SavedStateHandle
import com.tutushubham.keeportoss.core.decisions.Decision
import com.tutushubham.keeportoss.core.decisions.ProgressStore
import io.github.tutushubham.testing.FakeMediaSource
import io.github.tutushubham.testing.InMemorySettingsRepository
import io.github.tutushubham.testing.testMediaItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DeckScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val folder = TemporaryFolder()

    private val media = FakeMediaSource(mapOf("Camera" to listOf(testMediaItem(1), testMediaItem(2), testMediaItem(3))))
    private val settings = InMemorySettingsRepository()
    private lateinit var view: View
    private var failWrites = false
    private val progress by lazy {
        val disk = PreferenceDataStoreFactory.create { File(folder.root, "deck.preferences_pb") }
        ProgressStore(
            object : DataStore<Preferences> by disk {
                override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                    if (failWrites) throw IOException("disk full")
                    return disk.updateData(transform)
                }
            },
        )
    }

    private fun stored() = runBlocking { progress.load("Camera", runBlocking { media.version() }) }

    private fun show(firstText: String = "Review (0 to toss)") {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO)
        rule.setContent {
            view = LocalView.current
            DeckScreen(
                onBack = {},
                onReview = {},
                viewModel =
                    remember {
                        DeckViewModel(SavedStateHandle(mapOf("albumId" to "Camera", "title" to "Camera")), media, progress, settings)
                    },
            )
        }
        waitFor(firstText)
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
    fun aDecisionIsFeltOnlyWhileTheSettingIsOn() {
        show()
        runBlocking { settings.setHaptics(false) }
        tap("Keep this photo")
        waitFor("2 of 3")
        assertEquals(-1, shadowOf(view).lastHapticFeedbackPerformed())

        runBlocking { settings.setHaptics(true) }
        tap("Keep this photo")
        waitFor("3 of 3")
        assertEquals(HapticFeedbackConstants.CONFIRM, shadowOf(view).lastHapticFeedbackPerformed())
    }

    @Test
    fun startingOverForgetsTheChoicesAfterAConfirmationAndRemovesNothing() {
        runBlocking { progress.save("Camera", media.version(), mapOf(1L to Decision.Toss, 2L to Decision.Keep, 3L to Decision.Keep)) }
        show("All 3 reviewed")
        rule.onNodeWithText("Continuing where you left off").assertDoesNotExist()

        rule.onNodeWithText("Start over").performClick()
        rule.waitForIdle()
        assertEquals(3, stored().size)
        rule.onAllNodesWithText("Start over").onLast().performClick()

        waitFor("1 of 3")
        rule.onNodeWithText("Review (0 to toss)").assertIsDisplayed()
        assertEquals(emptyMap<Long, Decision>(), stored())
        assertEquals(
            3,
            media.library.value
                .getValue("Camera")
                .size,
        )
    }

    @Test
    fun undoTakesTheLastDecisionBack() {
        show()
        tap("Toss this photo")
        waitFor("2 of 3")

        tap("Undo last decision")

        waitFor("1 of 3")
        rule.onNodeWithText("Review (0 to toss)").assertIsDisplayed()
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
        rule.onNodeWithText("Continuing where you left off").assertIsDisplayed()
    }

    @Test
    fun finishingStraightAfterResumingDropsTheResumeLabel() {
        runBlocking { progress.save("Camera", media.version(), mapOf(1L to Decision.Keep, 2L to Decision.Keep)) }
        show()
        rule.mainClock.autoAdvance = false

        tap("Keep this photo")
        // Well inside the three seconds the label stays.
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitUntil(5_000) {
            rule.mainClock.advanceTimeByFrame()
            rule.onAllNodesWithText("All 3 reviewed").fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithText("Continuing where you left off").assertDoesNotExist()
    }

    @Test
    fun anItemRemovedElsewhereIsSkippedWithANotice() {
        show()

        media.library.value = mapOf("Camera" to listOf(testMediaItem(1), testMediaItem(2)))

        waitFor("1 photo is gone and was skipped")
    }

    @Test
    fun aCardThatIsLeavingCannotBeUndoneOrSwappedForAnother() {
        show()
        rule.mainClock.autoAdvance = false

        tap("Toss this photo")
        rule.mainClock.advanceTimeByFrame()
        rule.onNodeWithContentDescription("Undo last decision").assertIsNotEnabled()
        // Another app removes the leaving photo: the toss must not move on to the next one.
        media.library.value = mapOf("Camera" to listOf(testMediaItem(1), testMediaItem(2)))
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()

        waitFor("1 photo is gone and was skipped")
        assertEquals(emptyMap<Long, Decision>(), stored())
    }

    @Test
    fun aFailedSaveStopsTheDeckAndKeepsWhatWasSaved() {
        show()
        tap("Keep this photo")
        waitFor("2 of 3")
        failWrites = true

        tap("Toss this photo")
        waitFor("Something went wrong")
        media.library.value = mapOf("Camera" to listOf(testMediaItem(1), testMediaItem(2)))
        rule.waitForIdle()

        rule.onNodeWithText("Something went wrong").assertIsDisplayed()
        assertEquals(listOf(Decision.Keep), stored().values.toList())
    }

    @Test
    fun aFailedTidyingOfOldMarksStillOpensTheDeck() {
        runBlocking { progress.save("Camera", media.version(), mapOf(99L to Decision.Toss)) }
        failWrites = true

        show()

        rule.onNodeWithText("Something went wrong").assertDoesNotExist()
    }
}
