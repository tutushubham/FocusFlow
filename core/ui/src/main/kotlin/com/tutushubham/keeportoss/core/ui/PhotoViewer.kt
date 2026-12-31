package com.tutushubham.keeportoss.core.ui

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Large enough to judge sharpness, small enough not to run out of memory. */
private const val PIXELS = 3200
private const val MAX_ZOOM = 6f
private const val TAP_ZOOM = 3f

/**
 * A photo or video over the whole screen. A photo can be pinched or double-tapped to look closer. For a video, [video]
 * plays it over the still, and there is no zoom.
 */
@Composable
fun MediaViewer(
    uri: Uri,
    onClose: () -> Unit,
    video: (@Composable () -> Unit)? = null,
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var zoom by remember { mutableFloatStateOf(1f) }
        var pan by remember { mutableStateOf(Offset.Zero) }
        var size by remember { mutableStateOf(IntSize.Zero) }

        fun change(
            newZoom: Float,
            move: Offset,
        ) {
            zoom = newZoom.coerceIn(1f, MAX_ZOOM)
            // Never dragged further than the picture reaches past the screen.
            val x = size.width * (zoom - 1f) / 2
            val y = size.height * (zoom - 1f) / 2
            pan = Offset((pan.x + move.x).coerceIn(-x, x), (pan.y + move.y).coerceIn(-y, y))
        }
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            val still = rememberThumbnail(uri, PIXELS, PIXELS, original = video == null)
            val gestures =
                if (video != null) {
                    Modifier
                } else {
                    Modifier
                        .pointerInput(uri) {
                            size = this.size
                            detectTransformGestures { _, move, factor, _ -> change(zoom * factor, move) }
                        }.pointerInput(uri) {
                            detectTapGestures(onDoubleTap = { change(if (zoom > 1f) 1f else TAP_ZOOM, Offset.Zero) })
                        }
                }
            Box(Modifier.fillMaxSize().clipToBounds().then(gestures), contentAlignment = Alignment.Center) {
                when (still) {
                    Thumbnail.Loading -> {
                        CircularProgressIndicator()
                    }

                    Thumbnail.Unreadable -> {
                        Text(stringResource(R.string.viewer_unreadable), color = Color.White)
                    }

                    is Thumbnail.Loaded -> {
                        Image(
                            still.bitmap.asImageBitmap(),
                            contentDescription = null,
                            modifier =
                                Modifier.fillMaxSize().graphicsLayer {
                                    scaleX = zoom
                                    scaleY = zoom
                                    translationX = pan.x
                                    translationY = pan.y
                                },
                            contentScale = ContentScale.Fit,
                        )
                    }
                }
                video?.invoke()
            }
            IconButton(onClick = onClose, Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(4.dp)) {
                Icon(
                    painterResource(R.drawable.ic_back),
                    contentDescription = stringResource(R.string.viewer_close),
                    tint = Color.White,
                )
            }
        }
    }
}
