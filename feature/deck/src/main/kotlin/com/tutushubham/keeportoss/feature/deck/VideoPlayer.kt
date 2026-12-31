package com.tutushubham.keeportoss.feature.deck

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.tutushubham.designsystem.DsTokens
import kotlinx.coroutines.delay

/** A video on its own, outside the deck: muted until asked, like a card. */
@Composable
fun VideoPreview(uri: Uri) {
    var sound by remember { mutableStateOf(false) }
    VideoPlayer(uri, autoplay = !DsTokens.reducedMotion, sound) { sound = it }
}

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
    var failed by remember(uri) { mutableStateOf(false) }

    DisposableEffect(player) {
        onDispose {
            player.release()
            surface?.release()
        }
    }
    // Other audio stops only while the video is heard, and comes back afterwards.
    val audio = remember(context) { context.getSystemService(AudioManager::class.java) }
    val focus =
        remember(uri) {
            AudioFocusRequest
                .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setOnAudioFocusChangeListener { if (it < 0) soundChange(false) }
                .build()
        }
    val heard = sound && playing && prepared
    DisposableEffect(heard) {
        // Headphones pulled out: silent, rather than out of the speaker.
        val unplugged =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context,
                    intent: Intent,
                ) = soundChange(false)
            }
        if (heard) {
            audio.requestAudioFocus(focus)
            context.registerReceiver(unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        }
        onDispose {
            if (heard) {
                audio.abandonAudioFocusRequest(focus)
                context.unregisterReceiver(unplugged)
            }
        }
    }
    LaunchedEffect(prepared, sound) {
        val volume = if (sound) 1f else 0f
        if (prepared) runCatching { player.setVolume(volume, volume) }
    }

    /** Only from a state MediaPlayer allows: pausing one that never started breaks it for good. */
    fun run(play: Boolean) {
        if (!prepared) return
        runCatching {
            if (play) {
                player.start()
            } else if (player.isPlaying) {
                player.pause()
            }
        }
    }
    LaunchedEffect(prepared, playing) {
        run(playing)
        while (prepared && playing) {
            runCatching { progress = player.currentPosition.toFloat() / player.duration.coerceAtLeast(1) }
            delay(PROGRESS_STEP)
        }
    }
    // Acted on here, not through state: nothing recomposes while the app is stopped, and the surface outlives it.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        stopped = true
        run(false)
        audio.abandonAudioFocusRequest(focus)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        stopped = false
        run(!paused)
        if (sound && !paused && prepared) audio.requestAudioFocus(focus)
    }

    Box(
        Modifier.fillMaxSize().pointerInput(uri) {
            // Not detectTapGestures: after a long press it swallows the drag, and the card could not be swiped.
            awaitEachGesture {
                awaitFirstDown()
                var ended = false
                var tapped = false
                withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    tapped = waitForUpOrCancellation() != null
                    ended = true
                }
                if (ended) {
                    if (tapped) soundChange(!soundOn)
                } else {
                    held = true
                    try {
                        waitForUpOrCancellation()
                    } finally {
                        held = false
                    }
                }
            }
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
                                    failed = false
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
                                        failed = true
                                        true
                                    }
                                    player.prepareAsync()
                                }.onFailure { failed = true }
                            }

                            override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                                // Ready for a new surface.
                                prepared = false
                                runCatching { player.reset() }
                                surface?.release()
                                surface = null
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
        if (failed) {
            Text(
                stringResource(R.string.deck_unplayable),
                Modifier
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .background(MaterialTheme.colorScheme.inverseSurface, MaterialTheme.shapes.small)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                color = MaterialTheme.colorScheme.inverseOnSurface,
            )
        }
        // Nothing to control when it cannot play.
        if (failed) return@Box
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
