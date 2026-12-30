package com.tutushubham.keeportoss.feature.albums

import android.Manifest.permission.READ_MEDIA_IMAGES
import android.Manifest.permission.READ_MEDIA_VIDEO
import android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.tutushubham.keeportoss.core.decisions.Decision
import com.tutushubham.keeportoss.core.decisions.ProgressStore
import com.tutushubham.keeportoss.core.ui.AppTheme
import io.github.tutushubham.media.MediaAccess
import io.github.tutushubham.media.MediaSource
import io.github.tutushubham.testing.FakeMediaSource
import io.github.tutushubham.testing.testMediaItem
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import com.tutushubham.keeportoss.core.ui.R as UiR

/** Records system requests and answers them when the test says so. */
private class FakeRegistry : ActivityResultRegistry() {
    val inputs = mutableListOf<Any?>()
    private var lastCode = 0

    override fun <I, O> onLaunch(
        requestCode: Int,
        contract: ActivityResultContract<I, O>,
        input: I,
        options: ActivityOptionsCompat?,
    ) {
        inputs += input
        lastCode = requestCode
    }

    fun <O> answer(result: O) {
        dispatchResult(lastCode, result)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AlbumsScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val registry = FakeRegistry()
    private val media = FakeMediaSource()
    private val opened = mutableListOf<String>()

    @get:Rule
    val folder = TemporaryFolder()

    private val progress by lazy {
        ProgressStore(PreferenceDataStoreFactory.create { File(folder.root, "deck.preferences_pb") })
    }
    private var failures = 0
    private var reviews = 0

    /** The fake gallery, failing its first [failures] reads. */
    private val source =
        object : MediaSource by media {
            override fun albums() =
                flow {
                    if (failures > 0) {
                        failures--
                        throw IOException("MediaStore did not answer")
                    }
                    emitAll(media.albums())
                }
        }

    private fun show() {
        val owner =
            object : ActivityResultRegistryOwner {
                override val activityResultRegistry: ActivityResultRegistry = registry
            }
        rule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                AppTheme {
                    AlbumsScreen(
                        onOpenSettings = {},
                        onOpenAlbum = { id, _ -> opened += id },
                        onReviewAll = { reviews++ },
                        viewModel = remember { AlbumsViewModel(source, progress) },
                    )
                }
            }
        }
    }

    private fun text(id: Int) = app.getString(id)

    private fun click(id: Int) {
        // The sheet's button comes after the screen's, which stays behind it with the same words.
        rule.onAllNodesWithText(text(id)).onLast().performClick()
        rule.waitForIdle()
    }

    @Test
    fun nothingIsRequestedBeforeAllowAccessIsTapped() {
        show()
        rule.onNodeWithText(text(R.string.access_title)).assertIsDisplayed()
        assertEquals(0, registry.inputs.size)

        click(R.string.access_allow)

        @Suppress("UNCHECKED_CAST")
        assertArrayEquals(photoPermissions(35).toTypedArray(), registry.inputs.single() as Array<String>)
    }

    @Test
    fun declineShowsTheDeniedStateAndRequestsNothing() {
        show()

        click(R.string.access_decline)

        rule.onNodeWithText(text(R.string.access_denied_reason)).assertIsDisplayed()
        assertEquals(0, registry.inputs.size)
    }

    @Test
    fun selectedPhotosShowsTheBannerAndChangeAsksAgain() {
        show()
        click(R.string.access_allow)
        shadowOf(app).grantPermissions(READ_MEDIA_VISUAL_USER_SELECTED)

        rule.runOnUiThread {
            registry.answer(
                mapOf(READ_MEDIA_IMAGES to false, READ_MEDIA_VIDEO to false, READ_MEDIA_VISUAL_USER_SELECTED to true),
            )
        }

        rule.onNodeWithText(text(R.string.access_limited)).assertIsDisplayed()
        click(R.string.access_change)
        assertEquals(2, registry.inputs.size)
        @Suppress("UNCHECKED_CAST")
        assertArrayEquals(photoPermissions(35).toTypedArray(), registry.inputs.last() as Array<String>)
    }

    @Test
    fun fullAccessAsksNothing() {
        showWithAccess()

        rule.onNodeWithText(text(R.string.albums_empty_title)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.access_title)).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.access_limited)).assertDoesNotExist()
    }

    @Test
    fun aPermanentRefusalOffersAppInfo() {
        var opened = 0
        var allowed = 0
        rule.setContent {
            AppTheme {
                AlbumsContent(PhotoAccess.None, true, AlbumsState.Loading, {}, { _, _ -> }, { allowed++ }, { opened++ }, {}, {})
            }
        }

        click(R.string.access_open_settings)

        assertEquals(1, opened)
        assertEquals(0, allowed)
    }

    private val refused get() = photoPermissions(35).associateWith { false }

    private fun setRationale(value: Boolean) =
        photoPermissions(35).forEach { shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(it, value) }

    private fun answerRefused() {
        rule.runOnUiThread { registry.answer(refused) }
        rule.waitForIdle()
    }

    @Test
    fun twoRefusalsOfferAppInfoAndAccessIsReadOnReturn() {
        show()
        click(R.string.access_allow)
        setRationale(true)
        answerRefused()
        click(R.string.access_allow)
        click(R.string.access_allow)
        setRationale(false)
        answerRefused()

        rule.onNodeWithText(text(R.string.access_off)).assertIsDisplayed()
        assertTrue(AccessHistory(app).permanentlyDenied)
        click(R.string.access_open_settings)
        assertEquals("android.settings.APPLICATION_DETAILS_SETTINGS", shadowOf(app).nextStartedActivity.action)

        rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        shadowOf(app).grantPermissions(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        awaitLoaded()

        rule.onNodeWithText(text(R.string.albums_empty_title)).assertIsDisplayed()
        assertFalse(AccessHistory(app).permanentlyDenied)
    }

    @Test
    fun aNewLaunchAfterAPermanentRefusalOffersAppInfoAtOnce() {
        AccessHistory(app).apply {
            explained = true
            permanentlyDenied = true
        }

        show()

        rule.onNodeWithText(text(R.string.access_open_settings)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.access_title)).assertDoesNotExist()
    }

    private fun showWithAccess() {
        shadowOf(app).grantPermissions(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO)
        show()
        awaitLoaded()
    }

    /** Progress is read from disk off the main thread, which idling does not wait for. */
    private fun awaitLoaded() {
        rule.waitForIdle()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithContentDescription(text(R.string.albums_loading)).fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun anAlbumShowsItsNameCountAndSize() {
        media.library.value = mapOf("Camera" to (1L..1_204L).map { testMediaItem(it, bytes = 1_000_000) })

        showWithAccess()

        rule.onNodeWithText("Camera").assertIsDisplayed()
        rule.onNodeWithText("1,204 items · 1.2 GB").assertIsDisplayed()
    }

    @Test
    fun theListFollowsTheGallery() {
        showWithAccess()
        rule.onNodeWithText(text(R.string.albums_empty_title)).assertIsDisplayed()

        media.library.value = mapOf("Screenshots" to listOf(testMediaItem(1)))
        rule.waitForIdle()

        rule.onNodeWithText("Screenshots").assertIsDisplayed()
    }

    @Test
    fun aFailedReadOffersRetryAndRecovers() {
        media.library.value = mapOf("Camera" to listOf(testMediaItem(1)))
        failures = 1
        showWithAccess()
        rule.onNodeWithText(text(R.string.albums_error_title)).assertIsDisplayed()

        click(UiR.string.ui_retry)

        awaitLoaded()
        rule.onNodeWithText("Camera").assertIsDisplayed()
    }

    @Test
    fun aRefusalIsForgottenWhenTheSystemWillPromptAgain() {
        AccessHistory(app).apply {
            explained = true
            permanentlyDenied = true
        }
        setRationale(true)

        show()

        rule.onNodeWithText(text(R.string.access_allow)).assertIsDisplayed()
        assertFalse(AccessHistory(app).permanentlyDenied)
    }

    @Test
    fun selectedPhotosKeepsTheBannerAboveTheAlbums() {
        media.library.value = mapOf("Camera" to listOf(testMediaItem(1)))
        shadowOf(app).grantPermissions(READ_MEDIA_VISUAL_USER_SELECTED)

        show()
        rule.waitForIdle()

        rule.onNodeWithText(text(R.string.access_limited)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.access_change)).assertIsDisplayed()
        rule.onNodeWithText("Camera").assertIsDisplayed()
    }

    @Test
    fun anAlbumShowsItsProgressAndOpens() {
        media.library.value = mapOf("Camera" to listOf(testMediaItem(1), testMediaItem(2)))
        runBlocking { progress.save("Camera", "1", mapOf(1L to Decision.Keep)) }

        showWithAccess()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("1 of 2 reviewed").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Camera").performClick()

        assertEquals(listOf("Camera"), opened)
    }

    @Test
    fun progressIsVoidOnceMediaStoreIsRebuiltWhileTheListIsOpen() {
        media.library.value = mapOf("Camera" to listOf(testMediaItem(1), testMediaItem(2)))
        runBlocking { progress.save("Camera", "1", mapOf(1L to Decision.Keep)) }
        showWithAccess()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("1 of 2 reviewed").fetchSemanticsNodes().isNotEmpty() }

        media.currentVersion = "2"
        media.library.value = mapOf("Camera" to listOf(testMediaItem(1), testMediaItem(2), testMediaItem(3)))

        rule.waitUntil(5_000) { rule.onAllNodesWithText("Not started").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun decisionsOnDeletedItemsDoNotCountAsProgress() {
        media.library.value = mapOf("Camera" to listOf(testMediaItem(3), testMediaItem(4)))
        runBlocking { progress.save("Camera", "1", mapOf(1L to Decision.Keep, 2L to Decision.Toss)) }

        showWithAccess()

        rule.onNodeWithText("Not started").assertIsDisplayed()
    }

    @Test
    fun marksOnAnAlbumThatWasTrashedWholeAreForgotten() {
        media.library.value = mapOf("Camera" to listOf(testMediaItem(3)))
        runBlocking { progress.save("Gone", "1", mapOf(1L to Decision.Toss, 2L to Decision.Keep)) }

        showWithAccess()
        rule.waitUntil(5_000) { runBlocking { progress.load("Gone", "1") }.size == 1 }

        assertEquals(mapOf(2L to Decision.Keep), runBlocking { progress.load("Gone", "1") })
    }

    @Test
    fun marksSurviveWhenOnlySelectedPhotosAreVisible() {
        media.library.value = mapOf("Camera" to listOf(testMediaItem(3)))
        val marked = mapOf(1L to Decision.Toss, 3L to Decision.Keep)
        runBlocking { progress.save("Camera", "1", marked) }

        // Item 1 may only be outside the selection, so it must not be taken for gone.
        media.currentAccess = MediaAccess.Selected
        shadowOf(app).grantPermissions(READ_MEDIA_VISUAL_USER_SELECTED)
        show()
        awaitLoaded()

        assertEquals(marked, runBlocking { progress.load("Camera", "1") })
    }

    /** Newest first: Few (one large item), Many (three small), Big (two, the most bytes). */
    private fun threeAlbums() {
        media.library.value =
            mapOf(
                "Few" to listOf(testMediaItem(1, bytes = 5_000_000)),
                "Many" to (2L..4L).map { testMediaItem(it, bytes = 1_000) },
                "Big" to (5L..6L).map { testMediaItem(it, bytes = 4_000_000) },
            )
    }

    /** Album names from the top of the screen down. */
    private fun order() =
        listOf("Few", "Many", "Big").sortedBy {
            rule
                .onNodeWithText(it)
                .getUnclippedBoundsInRoot()
                .top.value
        }

    private fun sortBy(label: Int) {
        rule.onNodeWithText("Sort: ", substring = true).performClick()
        rule.onAllNodesWithText(text(label)).onLast().performClick()
        rule.waitForIdle()
    }

    // Tall enough for the lazy list to hold all three cards.
    @Config(qualifiers = "h1000dp")
    @Test
    fun albumsSortBySizeCountAndItemSizeAndTheChoiceIsKept() {
        threeAlbums()
        showWithAccess()
        val newest = order()

        sortBy(R.string.sort_total_size)
        assertEquals(listOf("Big", "Few", "Many"), order())
        sortBy(R.string.sort_item_count)
        assertEquals(listOf("Many", "Big", "Few"), order())
        sortBy(R.string.sort_item_size)
        assertEquals(listOf("Few", "Big", "Many"), order())
        rule.onNodeWithText("5.0 MB each on average").assertIsDisplayed()
        assertEquals(AlbumSort.ItemSize, SortChoice(app).sort)
        sortBy(R.string.sort_newest)
        assertEquals(newest, order())
    }

    @Test
    fun marksFromSeveralAlbumsAreTotalledAndOpenOneReview() {
        threeAlbums()
        runBlocking {
            progress.save("Few", "1", mapOf(1L to Decision.Toss))
            progress.save("Many", "1", mapOf(2L to Decision.Toss, 3L to Decision.Toss, 4L to Decision.Keep))
        }

        showWithAccess()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Review 3 marked", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("2 marked to toss").assertIsDisplayed()
        rule.onNodeWithText("Review 3 marked", substring = true).performClick()

        assertEquals(1, reviews)
    }

    @Test
    fun withNothingMarkedThereIsNoReviewButton() {
        threeAlbums()

        showWithAccess()

        rule.onNodeWithText("Review ", substring = true).assertDoesNotExist()
    }
}
