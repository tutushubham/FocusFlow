package com.tutushubham.keeportoss.feature.deck

import android.graphics.SurfaceTexture
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/**
 * Plays [uri] in place, with pause and resume. A TextureView, not a VideoView: the latter's surface did not
 * appear inside the card until the app was left and reopened. [onEnd] brings the poster back.
 */
@Composable
internal fun VideoPlayer(
    uri: Uri,
    onEnd: () -> Unit,
) {
    val context = LocalContext.current
    val end by rememberUpdatedState(onEnd)
    val player = remember(uri) { MediaPlayer() }
    var paused by remember(uri) { mutableStateOf(false) }
    var prepared by remember(uri) { mutableStateOf(false) }
    var ratio by remember(uri) { mutableFloatStateOf(0f) }
    var surface by remember(uri) { mutableStateOf<Surface?>(null) }

    fun pause() {
        paused = true
        if (prepared) runCatching { player.pause() }
    }
    val audio = remember(context) { context.getSystemService(AudioManager::class.java) }
    val focus =
        remember(uri) {
            AudioFocusRequest
                .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setOnAudioFocusChangeListener { if (it < 0) pause() }
                .build()
        }
    DisposableEffect(player) {
        // Other audio stops while the video plays, and comes back afterwards.
        audio.requestAudioFocus(focus)
        onDispose {
            audio.abandonAudioFocusRequest(focus)
            player.release()
            surface?.release()
        }
    }
    // The surface outlives a stop, so without this the video plays on behind the home screen.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { end() }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { viewContext ->
                TextureView(viewContext).apply {
                    surfaceTextureListener =
                        object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(
                                texture: SurfaceTexture,
                                width: Int,
                                height: Int,
                            ) {
                                // A file that is gone or cannot be played falls back to the poster.
                                runCatching {
                                    surface = Surface(texture).also { player.setSurface(it) }
                                    player.setDataSource(context, uri)
                                    player.setOnPreparedListener {
                                        if (it.videoHeight > 0) ratio = it.videoWidth.toFloat() / it.videoHeight
                                        prepared = true
                                        // Pause may have been pressed while it was still loading.
                                        if (!paused) it.start()
                                    }
                                    player.setOnCompletionListener { end() }
                                    player.setOnErrorListener { _, _, _ ->
                                        end()
                                        true
                                    }
                                    player.prepareAsync()
                                }.onFailure { end() }
                            }

                            override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                                end()
                                return true
                            }

                            override fun onSurfaceTextureSizeChanged(
                                texture: SurfaceTexture,
                                width: Int,
                                height: Int,
                            ) = Unit

                            override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                        }
                }
            },
            update = { it.keepScreenOn = !paused },
            modifier = if (ratio > 0f) Modifier.aspectRatio(ratio) else Modifier.fillMaxSize(),
        )
        IconButton(
            onClick = {
                if (paused) {
                    audio.requestAudioFocus(focus)
                    paused = false
                    if (prepared) runCatching { player.start() }
                } else {
                    pause()
                }
            },
            modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp),
        ) {
            Icon(
                painterResource(if (paused) R.drawable.ic_play else R.drawable.ic_pause),
                contentDescription = stringResource(if (paused) R.string.deck_play else R.string.deck_pause),
                modifier = Modifier.background(MaterialTheme.colorScheme.inverseSurface, MaterialTheme.shapes.extraLarge),
                tint = MaterialTheme.colorScheme.inverseOnSurface,
            )
        }
    }
}
