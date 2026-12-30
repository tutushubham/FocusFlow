package com.tutushubham.keeportoss.core.ui

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.CancellationSignal
import android.util.Size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.min
import kotlin.math.roundToInt

sealed interface Thumbnail {
    data object Loading : Thumbnail

    /** Gone, corrupt or no access. */
    data object Unreadable : Thumbnail

    data class Loaded(
        val bitmap: Bitmap,
    ) : Thumbnail
}

/**
 * A picture of a MediaStore photo or video, at most about [width] by [height] pixels. The system thumbnail is made
 * at about half the screen's width whatever is asked, so a photo shown large passes [original]: it is decoded from
 * the file. A video, and a photo that cannot be decoded, still gets the thumbnail.
 */
@Composable
fun rememberThumbnail(
    uri: Uri,
    width: Int,
    height: Int,
    original: Boolean = false,
): Thumbnail {
    val resolver = LocalContext.current.contentResolver
    // The same picture at a new size stays on screen while it is read again, rather than blinking to a spinner.
    var shown by remember { mutableStateOf<Uri?>(null) }
    val thumbnail by produceState<Thumbnail>(Thumbnail.Loading, uri, width, height, original) {
        if (shown != uri) value = Thumbnail.Loading
        shown = uri
        value =
            withContext(Dispatchers.IO) {
                val full = if (original) runCatching { resolver.decode(uri, width, height) }.getOrNull() else null
                full?.let { Thumbnail.Loaded(it) } ?: suspendCancellableCoroutine<Thumbnail> { waiting ->
                    // A picture scrolled off screen stops decoding, so the ones on screen are not queued behind it.
                    val signal = CancellationSignal()
                    waiting.invokeOnCancellation { signal.cancel() }
                    waiting.resume(
                        runCatching { Thumbnail.Loaded(resolver.loadThumbnail(uri, Size(width, height), signal)) }
                            .getOrDefault(Thumbnail.Unreadable),
                    )
                }
            }
    }
    return thumbnail
}

/** The photo itself, turned the way it was taken and no larger than the space it fills. */
private fun ContentResolver.decode(
    uri: Uri,
    width: Int,
    height: Int,
): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(this, uri)) { decoder, info, _ ->
        val size = fitted(info.size.width, info.size.height, width, height)
        decoder.setTargetSize(size.width, size.height)
    }

/** [sourceWidth] by [sourceHeight] scaled down to fit inside the bounds, same shape, never scaled up. */
fun fitted(
    sourceWidth: Int,
    sourceHeight: Int,
    maxWidth: Int,
    maxHeight: Int,
): Size {
    val scale = min(1f, min(maxWidth.toFloat() / sourceWidth, maxHeight.toFloat() / sourceHeight))
    return Size((sourceWidth * scale).roundToInt().coerceAtLeast(1), (sourceHeight * scale).roundToInt().coerceAtLeast(1))
}
