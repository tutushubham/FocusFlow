package com.tutushubham.keeportoss.feature.deck

import android.Manifest.permission.READ_MEDIA_IMAGES
import android.Manifest.permission.READ_MEDIA_VIDEO
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.LayoutDirection
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.SavedStateHandle
import com.tutushubham.keeportoss.core.decisions.Decision
import com.tutushubham.keeportoss.core.decisions.ProgressStore
import io.github.tutushubham.media.MediaType
import io.github.tutushubham.testing.FakeMediaSource
import io.github.tutushubham.testing.InMemorySettingsRepository
import io.github.tutushubham.testing.testMediaItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    private val settings = InMemorySettingsRepository()
    private val model by lazy {
        DeckViewModel(SavedStateHandle(mapOf("albumId" to "Camera", "title" to "Camera")), media, progress, settings)
    }
    private lateinit var view: View
    private var shown by mutableStateOf(true)

    private fun show(direction: LayoutDirection = LayoutDirection.Ltr) {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO)
        rule.setContent {
            view = LocalView.current
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                if (shown) DeckScreen(onBack = {}, onReview = {}, viewModel = model)
            }
        }
        waitFor("Review (0 to toss)")
    }

    private fun waitFor(text: String) {
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun tap(label: String) = rule.onNodeWithText(label).performClick()

    @Test
    fun buttonsDecideTheWholeAlbumAndEveryDecisionIsSaved() {
        show()
        rule.onNodeWithText("Undo").assertIsNotEnabled()

        tap("Toss")
        waitFor("2 of 3")
        tap("Keep")
        waitFor("3 of 3")
        tap("Toss")
        waitFor("All 3 reviewed")

        rule.onNodeWithText("2 marked to toss").assertIsDisplayed()
        assertEquals(2, stored().values.count { it == Decision.Toss })
        assertEquals(3, stored().size)
    }

    @Test
    fun undoTakesTheLastDecisionBack() {
        show()
        tap("Toss")
        waitFor("2 of 3")

        tap("Undo")

        waitFor("1 of 3")
        rule.onNodeWithText("Review (0 to toss)").assertIsDisplayed()
        assertEquals(emptyMap<Long, Decision>(), stored())
    }

    /** A quick move to a quarter of the width, short of the commit distance, then [pause] before letting go. */
    private fun quickDragLeft(pause: Long) {
        rule.onNodeWithTag(CARD_TAG).performTouchInput {
            down(center)
            repeat(5) { moveBy(Offset(-width * 0.05f, 0f), delayMillis = 8) }
            advanceEventTime(pause)
            up()
        }
        rule.waitForIdle()
    }

    @Test
    fun aFlickTossesButADragHeldStillDoesNot() {
        show()

        quickDragLeft(pause = 300)
        // Had the card left, it would be tossed and this tap ignored.
        tap("Keep")
        waitFor("2 of 3")
        assertEquals(listOf(Decision.Keep), stored().values.toList())

        quickDragLeft(pause = 0)
        waitFor("Review (1 to toss)")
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

        tap("Keep")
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

        waitFor("1 item is gone and was skipped")
    }

    @Test
    fun aCardThatIsLeavingCannotBeUndoneOrSwappedForAnother() {
        show()
        rule.mainClock.autoAdvance = false

        tap("Toss")
        rule.mainClock.advanceTimeByFrame()
        rule.onNodeWithText("Undo").assertIsNotEnabled()
        // Another app removes the leaving photo: the toss must not move on to the next one.
        media.library.value = mapOf("Camera" to listOf(testMediaItem(1), testMediaItem(2)))
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()

        waitFor("1 item is gone and was skipped")
        assertEquals(emptyMap<Long, Decision>(), stored())
    }

    @Test
    fun aFailedSaveStopsTheDeckAndKeepsWhatWasSaved() {
        show()
        tap("Keep")
        waitFor("2 of 3")
        failWrites = true

        tap("Toss")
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

    private fun feltOnKeep(): Int {
        show()
        tap("Keep")
        waitFor("2 of 3")
        return shadowOf(view).lastHapticFeedbackPerformed()
    }

    @Test
    fun aDecisionIsFelt() = assertEquals(HapticFeedbackConstants.CONFIRM, feltOnKeep())

    @Test
    fun nothingIsFeltWhenTurnedOffInSettings() {
        runBlocking { settings.setHaptics(false) }

        assertEquals(-1, feltOnKeep())
    }

    @Test
    fun aFinishedAlbumCanBeStartedOverAfterAConfirm() {
        show()
        listOf("2 of 3", "3 of 3", "All 3 reviewed").forEach {
            tap("Toss")
            waitFor(it)
        }

        tap("Start over")
        assertEquals(3, stored().size)
        rule.onAllNodesWithText("Start over").onLast().performClick()

        waitFor("1 of 3")
        assertEquals(emptyMap<Long, Decision>(), stored())
    }

    @Test
    fun theNoticeOfAGoneItemOutlivesTheNextGalleryChange() {
        show()
        media.library.value = mapOf("Camera" to listOf(testMediaItem(1), testMediaItem(2)))
        waitFor("1 item is gone and was skipped")

        media.library.value = mapOf("Camera" to listOf(testMediaItem(1)))

        waitFor("2 items are gone and were skipped")
        media.library.value = mapOf("Camera" to listOf(testMediaItem(4), testMediaItem(1)))
        waitFor("1 of 2")
        rule.onNodeWithText("2 items are gone and were skipped").assertIsDisplayed()
    }

    @Test
    fun aPhotoTrashedInTheReviewIsNeitherOfferedAgainNorCalledGone() {
        show()
        val first = (model.state.value as DeckState.Open).deck.current!!
        tap("Toss")
        waitFor("2 of 3")
        shown = false
        rule.waitForIdle()
        // What the review does: the item leaves the gallery and its mark is forgotten.
        media.library.value = mapOf("Camera" to (1L..3L).filter { it != first }.map { testMediaItem(it) })
        runBlocking { progress.save("Camera", media.version(), emptyMap()) }

        shown = true
        model.refresh()
        waitFor("1 of 2")

        rule.onNodeWithText("1 item is gone and was skipped").assertDoesNotExist()
    }

    @Test
    fun aDecisionIsKeptWhenTheScreenClosesBeforeTheCardIsAway() {
        show()
        rule.mainClock.autoAdvance = false
        tap("Toss")
        rule.mainClock.advanceTimeByFrame()

        shown = false
        rule.mainClock.autoAdvance = true

        rule.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            stored().size == 1
        }
        assertEquals(listOf(Decision.Toss), stored().values.toList())
    }

    @Test
    fun reviewCannotBeOpenedWhileACardIsStillLeaving() {
        show()
        tap("Toss")
        waitFor("2 of 3")
        rule.mainClock.autoAdvance = false

        tap("Toss")
        rule.mainClock.advanceTimeByFrame()

        rule.onNodeWithText("Review (1 to toss)").assertIsNotEnabled()
    }

    @Test
    fun aVideoStartsByItselfMutedAndTheSoundChoiceCarriesToTheNextOne() {
        media.library.value =
            mapOf("Camera" to listOf(testMediaItem(1), testMediaItem(2, MediaType.Video), testMediaItem(3, MediaType.Video)))
        show()
        rule.onNodeWithContentDescription("Pause video").assertIsDisplayed()

        rule.onNodeWithContentDescription("Turn sound on").performClick()
        rule.onNodeWithContentDescription("Pause video").performClick()
        rule.onNodeWithContentDescription("Play video").assertIsDisplayed()
        tap("Keep")
        waitFor("2 of 3")

        rule.onNodeWithContentDescription("Turn sound off").assertIsDisplayed()
        rule.onNodeWithContentDescription("Pause video").assertIsDisplayed()
        tap("Keep")
        waitFor("3 of 3")
        rule.onNodeWithContentDescription("Turn sound off").assertDoesNotExist()
    }

    @Test
    fun aTapOnTheVideoTurnsSoundOnAndAShortDragDoesNot() {
        media.library.value = mapOf("Camera" to listOf(testMediaItem(1, MediaType.Video)))
        show()

        rule.onNodeWithTag(CARD_TAG).performTouchInput { swipe(center, center + Offset(width * 0.2f, 0f)) }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Turn sound on").assertIsDisplayed()

        rule.onNodeWithTag(CARD_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Turn sound off").assertIsDisplayed()
    }

    @Test
    fun aHeldVideoCardCanStillBeSwiped() {
        media.library.value = mapOf("Camera" to listOf(testMediaItem(1), testMediaItem(2, MediaType.Video)))
        show()

        rule.onNodeWithTag(CARD_TAG).performTouchInput {
            down(center)
            advanceEventTime(1_000)
            moveBy(Offset(-width * 0.3f, 0f))
            moveBy(Offset(-width * 0.4f, 0f))
            up()
        }

        waitFor("2 of 2")
    }

    @Test
    fun theButtonsStayOnTheirSwipeSideInARightToLeftLanguage() {
        show(LayoutDirection.Rtl)

        fun left(label: String) = rule.onNodeWithText(label).getUnclippedBoundsInRoot().left

        assertTrue(left("Toss") < left("Keep"))
    }

    @Test
    fun startedOverElsewhereEveryItemIsOfferedAgain() {
        show()
        tap("Toss")
        waitFor("2 of 3")
        tap("Keep")
        waitFor("3 of 3")

        runBlocking { progress.forget("Camera") }
        model.refresh()

        waitFor("1 of 3")
        rule.onNodeWithText("Review (0 to toss)").assertIsDisplayed()
    }

    @Test
    fun aPhotoRestoredAfterTheReviewIsOfferedAgain() {
        show()
        tap("Toss")
        waitFor("2 of 3")

        // Trashed and restored from the review: the mark is gone and the item is still there.
        runBlocking { progress.save("Camera", media.version(), emptyMap()) }
        model.refresh()

        waitFor("1 of 3")
    }
}
