package com.tutushubham.keeportoss.core.ui

import android.graphics.Bitmap
import android.net.Uri
import android.util.Size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface Thumbnail {
    data object Loading : Thumbnail

    /** Gone, corrupt or no access. */
    data object Unreadable : Thumbnail

    data class Loaded(
        val bitmap: Bitmap,
    ) : Thumbnail
}

/** A picture of a MediaStore photo or video, at most about [width] by [height] pixels. */
@Composable
fun rememberThumbnail(
    uri: Uri,
    width: Int,
    height: Int,
): Thumbnail {
    val resolver = LocalContext.current.contentResolver
    val thumbnail by produceState<Thumbnail>(Thumbnail.Loading, uri, width, height) {
        value = Thumbnail.Loading
        value =
            withContext(Dispatchers.IO) {
                runCatching { Thumbnail.Loaded(resolver.loadThumbnail(uri, Size(width, height), null)) }
                    .getOrDefault(Thumbnail.Unreadable)
            }
    }
    return thumbnail
}
