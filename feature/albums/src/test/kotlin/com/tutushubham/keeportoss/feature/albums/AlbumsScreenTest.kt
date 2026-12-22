package com.tutushubham.keeportoss.feature.albums

import android.Manifest.permission.READ_MEDIA_IMAGES
import android.Manifest.permission.READ_MEDIA_VIDEO
import android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
import android.app.Application
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import com.tutushubham.keeportoss.core.ui.AppTheme
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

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
    val rule = createComposeRule()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val registry = FakeRegistry()

    private fun show() {
        val owner =
            object : ActivityResultRegistryOwner {
                override val activityResultRegistry: ActivityResultRegistry = registry
            }
        rule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                AppTheme { AlbumsScreen(onOpenSettings = {}) }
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
    }

    @Test
    fun fullAccessAsksNothing() {
        shadowOf(app).grantPermissions(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO)

        show()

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
                AlbumsContent(PhotoAccess.None, true, { allowed++ }, { opened++ }, {}, {})
            }
        }

        click(R.string.access_open_settings)

        assertEquals(1, opened)
        assertEquals(0, allowed)
    }
}
