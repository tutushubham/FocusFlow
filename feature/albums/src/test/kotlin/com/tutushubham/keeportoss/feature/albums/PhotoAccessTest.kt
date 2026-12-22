package com.tutushubham.keeportoss.feature.albums

import android.Manifest.permission.READ_MEDIA_IMAGES
import android.Manifest.permission.READ_MEDIA_VIDEO
import android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoAccessTest {
    private fun access(vararg granted: String) = photoAccess { it in granted }

    @Test
    fun fullNeedsBothMediaPermissions() {
        assertEquals(PhotoAccess.Full, access(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO))
        assertEquals(PhotoAccess.Full, access(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO, READ_MEDIA_VISUAL_USER_SELECTED))
        assertEquals(PhotoAccess.None, access(READ_MEDIA_IMAGES))
        assertEquals(PhotoAccess.None, access(READ_MEDIA_VIDEO))
        assertEquals(PhotoAccess.None, access())
    }

    @Test
    fun selectedPhotosOnlyIsLimited() {
        assertEquals(PhotoAccess.Limited, access(READ_MEDIA_VISUAL_USER_SELECTED))
    }

    @Test
    fun selectedPhotosIsAskedOnlyFromAndroid14() {
        assertEquals(listOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO), photoPermissions(33))
        assertEquals(listOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO, READ_MEDIA_VISUAL_USER_SELECTED), photoPermissions(34))
    }
}
