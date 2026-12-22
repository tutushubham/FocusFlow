package com.tutushubham.keeportoss.feature.albums

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/** How much of the gallery the app may read. */
enum class PhotoAccess { Full, Limited, None }

/** What to ask for. "Selected photos" exists from Android 14; asking for it on 13 would read as a refusal. */
internal fun photoPermissions(sdk: Int): List<String> =
    buildList {
        add(Manifest.permission.READ_MEDIA_IMAGES)
        add(Manifest.permission.READ_MEDIA_VIDEO)
        if (sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    }

internal fun photoAccess(granted: (String) -> Boolean): PhotoAccess =
    when {
        granted(Manifest.permission.READ_MEDIA_IMAGES) && granted(Manifest.permission.READ_MEDIA_VIDEO) -> PhotoAccess.Full
        granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> PhotoAccess.Limited
        else -> PhotoAccess.None
    }

internal fun Context.photoAccess(): PhotoAccess = photoAccess { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
