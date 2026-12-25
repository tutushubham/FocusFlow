package com.tutushubham.keeportoss.feature.review

import android.Manifest.permission.READ_MEDIA_IMAGES
import android.Manifest.permission.READ_MEDIA_VIDEO
import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.core.app.ActivityOptionsCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.SavedStateHandle
import com.tutushubham.keeportoss.core.decisions.Decision
import com.tutushubham.keeportoss.core.decisions.ProgressStore
import io.github.tutushubham.media.MediaRemover
import io.github.tutushubham.media.RemovalKind
import io.github.tutushubham.media.RemovalOutcome
import io.github.tutushubham.safety.Confirmation
import io.github.tutushubham.safety.HistoryStore
import io.github.tutushubham.safety.ProtectedList
import io.github.tutushubham.safety.Safety
import io.github.tutushubham.testing.FakeMediaRemover
import io.github.tutushubham.testing.FakeMediaSource
import io.github.tutushubham.testing.testMediaItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReviewScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val folder = TemporaryFolder()

    private val app = RuntimeEnvironment.getApplication()
    private val items = (1L..3L).map { testMediaItem(it) }
    private val media = FakeMediaSource(mapOf("Camera" to items))
    private val remover = FakeMediaRemover(app, media)

    /** Set to hold the next write until it completes. */
    private var hold: CompletableDeferred<Unit>? = null
    private val progress by lazy {
        val disk = PreferenceDataStoreFactory.create { File(folder.root, "deck.preferences_pb") }
        ProgressStore(
            object : DataStore<Preferences> by disk {
                override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                    hold?.await()
                    return disk.updateData(transform)
                }
            },
        )
    }
    private val safety by lazy { Safety(ProtectedList { false }, HistoryStore(app)) }
    private val model by lazy {
        ReviewViewModel(SavedStateHandle(mapOf("albumId" to "Camera")), media, progress, safety, remover)
    }

    /** Items 1 and 2 are marked, 3 is kept. */
    @Before
    fun mark() {
        shadowOf(app).grantPermissions(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO)
        runBlocking {
            progress.save(
                "Camera",
                media.version(),
                mapOf(1L to Decision.Toss, 2L to Decision.Toss, 3L to Decision.Keep),
            )
        }
    }

    private val open get() = model.state.value as ReviewState.Open

    private fun ids() =
        media.library.value
            .getValue("Camera")
            .map { it.id }
            .toSet()

    private fun stored() = runBlocking { progress.load("Camera", media.version()) }

    private fun show() {
        rule.setContent {
            val state by model.state.collectAsState()
            ReviewContent(state, {}, model::load, model::toggle, model::remove)
        }
        await { model.state.value is ReviewState.Open }
    }

    /** The model resumes on the main looper, which reading its state does not run. */
    private fun await(condition: () -> Boolean) =
        rule.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }

    /** Taps the primary button and waits for the system dialog to be asked for. */
    private fun askToTrash(count: Int) {
        rule.onNodeWithText("Move $count to trash").performClick()
        await { open.request != null }
    }

    @Test
    fun exactlyTheTickedItemsAreRemoved() {
        show()
        assertEquals(2, rule.onAllNodesWithContentDescription("Photo, marked to toss").fetchSemanticsNodes().size)
        rule.onAllNodesWithContentDescription("Photo, marked to toss")[0].performClick()
        await { open.ticked.size == 1 }
        val chosen = open.ticked.single().id

        askToTrash(1)
        model.answered(true)
        await { open.report != null }

        assertEquals(setOf(1L, 2L, 3L) - chosen, ids())
        assertEquals(1, open.report!!.removed)
        assertEquals(mapOf(Decision.Keep to 2), stored().values.groupingBy { it }.eachCount())
    }

    @Test
    fun cancellingTheDialogLeavesEverythingAndTheMarks() {
        show()

        askToTrash(2)
        model.answered(false)
        await { open.report != null }

        rule.onNodeWithText("Nothing was removed.").assertIsDisplayed()
        assertEquals(setOf(1L, 2L, 3L), ids())
        assertEquals(2, open.ticked.size)
        assertEquals(2, stored().values.count { it == Decision.Toss })
    }

    @Test
    fun aSecondTapWhileTheDialogIsUpDoesNothing() {
        show()
        askToTrash(2)
        model.launched()

        model.remove(RemovalKind.Delete)
        model.toggle(1)
        rule.waitForIdle()

        assertNull(open.request)
        assertEquals(2, open.ticked.size)
        rule.onNodeWithText("Waiting for confirmation").assertIsDisplayed()
        model.answered(true)
        await { open.report != null }
        assertEquals(RemovalKind.Trash, open.report!!.kind)
    }

    @Test
    fun aRemovalThatNeverRanUnlocksTheScreen() {
        val idle =
            object : MediaRemover {
                override suspend fun remove(
                    safety: Safety,
                    confirmation: Confirmation,
                    kind: RemovalKind,
                    confirm: suspend (PendingIntent) -> Boolean,
                ): RemovalOutcome? = null
            }
        val model = ReviewViewModel(SavedStateHandle(mapOf("albumId" to "Camera")), media, progress, safety, idle)
        await { model.state.value is ReviewState.Open }

        model.remove(RemovalKind.Trash)

        await { (model.state.value as? ReviewState.Open)?.waiting == false }
        assertEquals(2, (model.state.value as ReviewState.Open).ticked.size)
    }

    @Test
    fun aPartialFailureIsReportedAsOne() {
        remover.failing = setOf(items[1].uri)
        show()

        askToTrash(2)
        model.answered(true)
        await { open.report != null }

        rule.onNodeWithText("1 item moved to trash.", substring = true).assertIsDisplayed()
        rule.onNodeWithText("1 was not removed.").assertIsDisplayed()
        assertEquals(listOf(2L), open.ticked.map { it.id })
    }

    @Test
    fun whatCannotBeCheckedIsNotCalledRemovedOrKept() {
        remover.unverified = items.map { it.uri }.toSet()
        show()

        askToTrash(2)
        model.answered(true)
        await { open.report != null }

        assertEquals(2, open.report!!.unknown)
        assertEquals(0, rule.onAllNodesWithText("Nothing was removed.").fetchSemanticsNodes().size)
    }

    @Test
    fun permanentDeleteNeedsItsOwnConfirmationFirst() {
        show()

        rule.onNodeWithContentDescription("More options").performClick()
        rule.onNodeWithText("Delete permanently").performClick()
        rule.waitForIdle()
        assertNull(open.request)
        rule.onAllNodesWithText("Delete permanently").onLast().performClick()

        await { open.request != null }
        model.answered(true)
        await { open.report != null }
        assertEquals(RemovalKind.Delete, open.report!!.kind)
        assertEquals(setOf(3L), ids())
    }

    @Test
    fun aMarkedItemRemovedElsewhereIsDroppedWithANotice() {
        show()

        media.library.value = mapOf("Camera" to listOf(items[1], items[2]))
        await { open.gone == 1 }

        rule.onNodeWithText("1 item was already gone.").assertIsDisplayed()
        assertEquals(listOf(2L), open.ticked.map { it.id })
    }

    @Test
    fun puttingEverythingBackDisablesTheButton() {
        show()

        model.toggle(1)
        model.toggle(2)
        await { open.ticked.isEmpty() }

        rule.onNodeWithText("Nothing selected").assertIsNotEnabled()
    }

    @Test
    fun anUntickIsHonouredByATrashTappedStraightAfterIt() {
        show()
        rule.mainClock.autoAdvance = false

        // Nothing is allowed to run between the two: the save of the untick is still waiting.
        rule.runOnUiThread {
            model.toggle(1)
            model.remove(RemovalKind.Trash)
        }
        rule.mainClock.autoAdvance = true
        await { open.request != null }
        model.answered(true)
        await { open.report != null }

        assertEquals(setOf(1L, 3L), ids())
    }

    @Test
    fun aMarkOnAnItemGoneBeforeTheScreenOpenedIsForgotten() {
        // The process died with the dialog up, the items were trashed, and nothing recorded it.
        media.library.value = mapOf("Camera" to listOf(items[2]))

        show()
        await { stored().size == 1 }

        assertEquals(mapOf(3L to Decision.Keep), stored())
    }

    @Test
    fun theScreenLaunchesTheSystemDialogOnceAndUsesItsAnswer() {
        var launches = 0
        val registry =
            object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?,
                ) {
                    launches++
                    dispatchResult(requestCode, Activity.RESULT_OK, Intent())
                }
            }
        val owner =
            object : ActivityResultRegistryOwner {
                override val activityResultRegistry = registry
            }
        rule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                ReviewScreen(onBack = {}, viewModel = model)
            }
        }
        await { model.state.value is ReviewState.Open }

        rule.onNodeWithText("Move 2 to trash").performClick()
        await { open.report != null }

        assertEquals(1, launches)
        assertEquals(setOf(3L), ids())
    }

    @Test
    fun cancellingThroughTheRealLauncherRemovesNothing() {
        var launches = 0
        val registry =
            object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?,
                ) {
                    launches++
                    dispatchResult(requestCode, Activity.RESULT_CANCELED, Intent())
                }
            }
        val owner =
            object : ActivityResultRegistryOwner {
                override val activityResultRegistry = registry
            }
        rule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                ReviewScreen(onBack = {}, viewModel = model)
            }
        }
        await { model.state.value is ReviewState.Open }

        rule.onNodeWithText("Move 2 to trash").performClick()
        await { open.report != null }

        assertEquals(1, launches)
        assertEquals(setOf(1L, 2L, 3L), ids())
    }

    @Test
    fun aSaveStillRunningForAGoneItemDoesNotUndoTheWaiting() {
        show()
        hold = CompletableDeferred()
        media.library.value = mapOf("Camera" to listOf(items[1], items[2]))
        rule.waitForIdle()

        askToTrash(2)
        // The vanished item is still listed: the save is what is holding the update back.
        assertEquals(2, open.cells.size)
        hold!!.complete(Unit)
        await { open.gone == 0 && open.cells.size == 1 }

        assertEquals(true, open.waiting)
        assertNotNull(open.request)
    }

    @Test
    fun theOutcomeIsBroughtIntoViewAfterScrollingDown() {
        val many = (1L..60L).map { testMediaItem(it) }
        media.library.value = mapOf("Camera" to many)
        runBlocking { progress.save("Camera", media.version(), many.associate { it.id to Decision.Toss }) }
        show()
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(60)

        askToTrash(60)
        model.answered(false)
        await { open.report != null }

        rule.onNodeWithText("Nothing was removed.").assertIsDisplayed()
    }
}
