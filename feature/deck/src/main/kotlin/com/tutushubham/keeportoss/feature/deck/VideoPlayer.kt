package com.tutushubham.keeportoss.feature.deck

import android.graphics.SurfaceTexture
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay

/**
 * A reel inside the card: [uri] starts by itself (unless [autoplay] is off) and loops. A tap turns [sound] on or
 * off, a hold pauses, and both have a button. Muted, it leaves other apps' audio playing. A TextureView, not a
 * VideoView: the latter's surface did not appear inside the card. Transparent until the first frame, so whatever
 * is drawn underneath serves as the poster.
 */
@Composable
internal fun VideoPlayer(
    uri: Uri,
    autoplay: Boolean,
    sound: Boolean,
    onSoundChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val soundChange by rememberUpdatedState(onSoundChange)
    val soundOn by rememberUpdatedState(sound)
    val player = remember(uri) { MediaPlayer() }
    var paused by remember(uri) { mutableStateOf(!autoplay) }
    var held by remember(uri) { mutableStateOf(false) }
    var stopped by remember(uri) { mutableStateOf(false) }
    var prepared by remember(uri) { mutableStateOf(false) }
    var ratio by remember(uri) { mutableFloatStateOf(0f) }
    var progress by remember(uri) { mutableFloatStateOf(0f) }
    var surface by remember(uri) { mutableStateOf<Surface?>(null) }
    val playing = !paused && !held && !stopped

    DisposableEffect(player) {
        onDispose {
            player.release()
            surface?.release()
        }
    }
    // Other audio stops only while the video is heard, and comes back afterwards.
    val audio = remember(context) { context.getSystemService(AudioManager::class.java) }
    val heard = sound && playing
    DisposableEffect(heard) {
        val focus =
            AudioFocusRequest
                .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setOnAudioFocusChangeListener { if (it < 0) soundChange(false) }
                .build()
        if (heard) audio.requestAudioFocus(focus)
        onDispose { if (heard) audio.abandonAudioFocusRequest(focus) }
    }
    LaunchedEffect(prepared, sound) {
        val volume = if (sound) 1f else 0f
        if (prepared) runCatching { player.setVolume(volume, volume) }
    }
    LaunchedEffect(prepared, playing) {
        if (!prepared) return@LaunchedEffect
        runCatching { if (playing) player.start() else player.pause() }
        while (playing) {
            runCatching { progress = player.currentPosition.toFloat() / player.duration.coerceAtLeast(1) }
            delay(PROGRESS_STEP)
        }
    }
    // The surface outlives a stop, so without this the video plays on behind the home screen.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { stopped = true }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { stopped = false }

    Box(
        Modifier.fillMaxSize().pointerInput(uri) {
            detectTapGestures(
                onPress = {
                    tryAwaitRelease()
                    held = false
                },
                onLongPress = { held = true },
                onTap = { soundChange(!soundOn) },
            )
        },
        contentAlignment = Alignment.Center,
    ) {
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
                                // A file that is gone or cannot be played leaves the poster.
                                runCatching {
                                    surface = Surface(texture).also { player.setSurface(it) }
                                    player.setDataSource(context, uri)
                                    // Silent until the sound choice is applied.
                                    player.setVolume(0f, 0f)
                                    player.isLooping = true
                                    player.setOnPreparedListener {
                                        if (it.videoHeight > 0) ratio = it.videoWidth.toFloat() / it.videoHeight
                                        prepared = true
                                    }
                                    player.setOnErrorListener { _, _, _ ->
                                        prepared = false
                                        true
                                    }
                                    player.prepareAsync()
                                }
                            }

                            override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                                prepared = false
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
            update = { it.keepScreenOn = heard },
            modifier = if (ratio > 0f) Modifier.aspectRatio(ratio) else Modifier.fillMaxSize(),
        )
        ControlButton(
            icon = if (paused) R.drawable.ic_play else R.drawable.ic_pause,
            label = if (paused) R.string.deck_play else R.string.deck_pause,
            onClick = { paused = !paused },
            modifier = Modifier.align(Alignment.BottomStart),
        )
        ControlButton(
            icon = if (sound) R.drawable.ic_sound_on else R.drawable.ic_sound_off,
            label = if (sound) R.string.deck_sound_off else R.string.deck_sound_on,
            onClick = { soundChange(!sound) },
            modifier = Modifier.align(Alignment.BottomEnd),
        )
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
        )
    }
}

@Composable
private fun ControlButton(
    @DrawableRes icon: Int,
    @StringRes label: Int,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    IconButton(onClick = onClick, modifier = modifier.padding(8.dp)) {
        Icon(
            painterResource(icon),
            contentDescription = stringResource(label),
            modifier = Modifier.background(MaterialTheme.colorScheme.inverseSurface, MaterialTheme.shapes.extraLarge),
            tint = MaterialTheme.colorScheme.inverseOnSurface,
        )
    }
}

private const val PROGRESS_STEP = 100L
