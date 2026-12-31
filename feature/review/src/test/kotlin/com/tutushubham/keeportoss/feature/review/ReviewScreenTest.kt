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
import io.github.tutushubham.media.MAX_ITEMS_PER_REQUEST
import io.github.tutushubham.media.MediaAccess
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

    /** Trashes through the screen's own launcher, which answers [resultCode]. Returns how often it was launched. */
    private fun trashThroughTheLauncher(resultCode: Int): Int {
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
                    dispatchResult(requestCode, resultCode, Intent())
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
        return launches
    }

    @Test
    fun theScreenLaunchesTheSystemDialogOnceAndUsesItsAnswer() {
        assertEquals(1, trashThroughTheLauncher(Activity.RESULT_OK))
        assertEquals(setOf(3L), ids())
    }

    @Test
    fun cancellingThroughTheRealLauncherRemovesNothing() {
        assertEquals(1, trashThroughTheLauncher(Activity.RESULT_CANCELED))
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

    /** Camera (1 and 2 marked), items in no folder (10 marked), and an album with nothing marked. */
    private fun everyAlbum(): ReviewViewModel {
        media.library.value =
            mapOf("Camera" to items, "" to listOf(testMediaItem(10)), "Kept" to listOf(testMediaItem(20)))
        runBlocking {
            progress.save("", media.version(), mapOf(10L to Decision.Toss))
            progress.save("Kept", media.version(), mapOf(20L to Decision.Keep))
        }
        val model = ReviewViewModel(SavedStateHandle(), media, progress, safety, remover)
        rule.setContent {
            val state by model.state.collectAsState()
            ReviewContent(state, {}, model::load, model::toggle, model::remove)
        }
        await { model.state.value is ReviewState.Open }
        return model
    }

    private fun stored(albumId: String) = runBlocking { progress.load(albumId, media.version()) }

    @Test
    fun everyAlbumsMarksAreReviewedTogetherUnderTheirNames() {
        val model = everyAlbum()
        val open = model.state.value as ReviewState.Open

        assertEquals(setOf(1L, 2L, 10L), open.ticked.map { it.id }.toSet())
        assertEquals(setOf("Camera", ""), open.cells.map { it.albumId }.toSet())
        rule.onNodeWithText("Camera · 2 to toss").assertIsDisplayed()
        rule.onNodeWithText("Move 3 to trash").assertIsDisplayed()
    }

    @Test
    fun aPutBackItemIsSavedUnderItsOwnAlbumAndTheRestAreRemovedFromBoth() {
        val model = everyAlbum()
        val open = { model.state.value as ReviewState.Open }

        model.toggle(1)
        await { stored("Camera")[1L] == Decision.Keep }
        assertEquals(mapOf(10L to Decision.Toss), stored(""))
        model.remove(RemovalKind.Trash)
        await { open().request != null }
        model.answered(true)
        await { open().report != null }

        assertEquals(2, open().report!!.removed)
        assertEquals(setOf(1L, 3L), ids())
        assertEquals(
            emptyList<Long>(),
            media.library.value
                .getValue("")
                .map { it.id },
        )
        assertEquals(mapOf(1L to Decision.Keep, 3L to Decision.Keep), stored("Camera"))
        assertEquals(emptyMap<Long, Decision>(), stored(""))
        assertEquals(mapOf(20L to Decision.Keep), stored("Kept"))
    }

    @Test
    fun cancellingKeepsEveryAlbumsMarks() {
        val model = everyAlbum()
        val open = { model.state.value as ReviewState.Open }

        model.remove(RemovalKind.Trash)
        await { open().request != null }
        model.answered(false)
        await { open().report != null }

        assertEquals(3, open().ticked.size)
        assertEquals(2, stored("Camera").values.count { it == Decision.Toss })
        assertEquals(mapOf(10L to Decision.Toss), stored(""))
    }

    @Test
    fun aMarkedItemRemovedElsewhereFromOneOfSeveralAlbumsIsDroppedAndForgotten() {
        val model = everyAlbum()
        val open = { model.state.value as ReviewState.Open }

        media.library.value = media.library.value + ("" to emptyList())
        await { open().gone == 1 }

        assertEquals(setOf(1L, 2L), open().ticked.map { it.id }.toSet())
        assertEquals(emptyMap<Long, Decision>(), stored(""))
    }

    @Test
    fun withOnlySomePhotosVisibleEveryAlbumKeepsItsMarks() {
        media.currentAccess = MediaAccess.Selected
        runBlocking { progress.save("Elsewhere", media.version(), mapOf(99L to Decision.Toss)) }

        everyAlbum()

        assertEquals(mapOf(99L to Decision.Toss), stored("Elsewhere"))
    }

    @Test
    fun deletingAcrossAlbumsSaysHowManyAndNeedsItsOwnConfirmation() {
        val model = everyAlbum()
        val open = { model.state.value as ReviewState.Open }

        rule.onNodeWithContentDescription("More options").performClick()
        rule.onNodeWithText("Delete permanently").performClick()
        rule.onNodeWithText("They are in 2 albums.").assertIsDisplayed()
        assertNull(open().request)
        rule.onAllNodesWithText("Delete permanently").onLast().performClick()
        await { open().request != null }
        model.answered(true)
        await { open().report != null }

        assertEquals(RemovalKind.Delete, open().report!!.kind)
        assertEquals(3, open().report!!.removed)
    }

    @Test
    fun aRemovalAnsweredAfterTheAppWasClosedIsStillReported() {
        val saved = SavedStateHandle(mapOf("albumId" to "Camera"))
        val first = ReviewViewModel(saved, media, progress, safety, remover)
        await { first.state.value is ReviewState.Open }
        first.remove(RemovalKind.Trash)
        await { (first.state.value as ReviewState.Open).request != null }
        // The dialog removed item 1 but not item 2, and no process was left to hear the answer. A copy of what
        // was saved, so the first model cannot clear it.
        val copy = SavedStateHandle(saved.keys().associateWith { saved.get<Any>(it) })
        val restarted = ReviewViewModel(copy, media, progress, safety, remover)
        // The dialog is still up over the new process: nothing is known yet.
        await { restarted.state.value is ReviewState.Open }
        assertEquals(null, (restarted.state.value as ReviewState.Open).report)

        media.library.value = mapOf("Camera" to items.drop(1))
        restarted.answered(true)

        await { (restarted.state.value as? ReviewState.Open)?.report != null }

        val report = (restarted.state.value as ReviewState.Open).report!!
        assertEquals(1 to 1, report.removed to report.notRemoved)
        assertEquals(items[0].bytes, report.bytes)
        assertEquals(listOf(items[0].uri), report.restorable)
        restarted.restored(1)
        val after = (restarted.state.value as ReviewState.Open).report!!
        assertEquals(1 to emptyList<Any>(), after.restored to after.restorable)
    }

    @Test
    fun startingOverForgetsEveryChoiceAndRemovesNothing() {
        await { model.state.value is ReviewState.Open }
        var done = false

        model.startOver { done = true }
        await { done }

        assertEquals(emptyMap<Long, Decision>(), stored())
        assertEquals(setOf(1L, 2L, 3L), ids())
    }

    /** A view model in a new process, which finds what an earlier one asked to move to the trash. */
    private fun restartedAsking(ids: LongArray): ReviewViewModel {
        val folder = items[0].uri.toString().substringBeforeLast('/')
        val saved =
            SavedStateHandle(
                mapOf(
                    "albumId" to "Camera",
                    "pendingIds" to ids,
                    "pendingBytes" to LongArray(ids.size) { 1L },
                    "pendingFolders" to arrayOf(folder),
                    "pendingFolderOf" to IntArray(ids.size),
                    "pendingKind" to RemovalKind.Trash.name,
                ),
            )
        val restarted = ReviewViewModel(saved, media, progress, safety, remover)
        await { restarted.state.value is ReviewState.Open }
        return restarted
    }

    private fun ReviewViewModel.report() = (state.value as? ReviewState.Open)?.report

    @Test
    fun aRemovalDeniedAfterARestartKeepsTheMarks() {
        val restarted = restartedAsking(longArrayOf(1L, 2L))
        val marks = stored()

        restarted.answered(false)
        await { restarted.report() != null }

        assertEquals(0 to 2, restarted.report()!!.removed to restarted.report()!!.notRemoved)
        assertEquals(marks, stored())
    }

    @Test
    fun aDenialAfterEarlierDialogsWereAllowedStillReportsWhatTheyRemoved() {
        // Ids the gallery does not hold stand for the items the earlier dialogs removed.
        val restarted = restartedAsking(longArrayOf(1L) + LongArray(MAX_ITEMS_PER_REQUEST) { 100L + it })

        restarted.answered(false)
        await { restarted.report() != null }

        assertEquals(MAX_ITEMS_PER_REQUEST to 1, restarted.report()!!.removed to restarted.report()!!.notRemoved)
    }
}
