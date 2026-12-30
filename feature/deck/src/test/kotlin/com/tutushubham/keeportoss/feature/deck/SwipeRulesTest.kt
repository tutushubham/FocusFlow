package com.tutushubham.keeportoss.feature.deck

import com.tutushubham.keeportoss.core.decisions.Decision
import com.tutushubham.keeportoss.core.ui.fitted
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SwipeRulesTest {
    private fun release(
        offset: Float,
        velocity: Float = 0f,
    ) = swipeDecision(offset, velocity, width = 1000f, flick = 600f)

    @Test
    fun aSlowReleaseCommitsPastThirtyPercent() {
        assertNull(release(299f))
        assertEquals(Decision.Keep, release(301f))
        assertEquals(Decision.Toss, release(-301f))
    }

    @Test
    fun aFlickCommitsAShortDrag() {
        assertEquals(Decision.Keep, release(100f, 900f))
        assertEquals(Decision.Toss, release(-100f, -900f))
    }

    @Test
    fun aFlickBackOrATouchThatBarelyMovedDecidesNothing() {
        assertNull(release(500f, -900f))
        assertNull(release(-500f, 900f))
        assertNull(release(20f, 900f))
    }

    @Test
    fun aPhotoIsDecodedToFitItsSpaceAndNeverScaledUp() {
        assertEquals("1080x810", fitted(4000, 3000, 1080, 1900).toString())
        assertEquals("1080x1440", fitted(3000, 4000, 1080, 1900).toString())
        assertEquals("640x480", fitted(640, 480, 1080, 1900).toString())
    }
}
