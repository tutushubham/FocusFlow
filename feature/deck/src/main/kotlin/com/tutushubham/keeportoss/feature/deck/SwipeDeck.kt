package com.tutushubham.keeportoss.feature.deck

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tutushubham.keeportoss.core.decisions.Decision
import com.tutushubham.keeportoss.core.ui.Thumbnail
import com.tutushubham.keeportoss.core.ui.rememberThumbnail
import io.github.tutushubham.designsystem.DsTokens
import io.github.tutushubham.haptics.HapticEvent
import io.github.tutushubham.haptics.Haptics
import io.github.tutushubham.media.MediaItem
import io.github.tutushubham.media.MediaType
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import com.tutushubham.keeportoss.core.ui.R as UiR

/**
 * The card with the one underneath, and the three buttons. Swipe left is toss, right is keep, and every swipe
 * has a button that does the same. In a wide, short space the buttons sit at the sides. Laid out left to right in
 * every language, because the swipes do not mirror.
 */
@Composable
internal fun SwipeDeck(
    current: MediaItem,
    next: MediaItem?,
    canUndo: Boolean,
    haptics: Haptics,
    onDecide: (Decision) -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Written straight from the gesture, so the release always sees where the finger got to.
    var offset by remember(current.id) { mutableFloatStateOf(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    var leaving by remember(current.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val reducedMotion = DsTokens.reducedMotion
    val fade = remember(current.id) { Animatable(1f) }
    var settling by remember { mutableStateOf<Job?>(null) }
    // The two things the card shows of a drag, so it is not rebuilt for every pixel.
    val still by remember(current.id) { derivedStateOf { offset == 0f } }
    val leaning by remember(current.id) {
        derivedStateOf {
            when {
                abs(offset) <= width * HINT -> null
                offset > 0 -> Decision.Keep
                else -> Decision.Toss
            }
        }
    }

    fun commit(decision: Decision) {
        if (leaving) return
        leaving = true
        settling?.cancel()
        haptics.perform(HapticEvent.Confirm)
        // This card's own callback, taken now: after the animation another card may be on top.
        val decide = onDecide
        // Started at once, so closing the screen in the same instant still reaches the finally.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                // Reduced motion: the card fades instead of flying off.
                if (reducedMotion) {
                    fade.animateTo(0f)
                } else {
                    val target = if (decision == Decision.Keep) width * 1.2f else -width * 1.2f
                    animate(offset, target) { value, _ -> offset = value }
                }
            } finally {
                // Also when the screen closes or rotates before the card is away.
                decide(decision)
            }
        }
    }

    fun settle() {
        // A button pressed mid-drag already owns the card.
        if (leaving) return
        settling = scope.launch { animate(offset, 0f) { value, _ -> offset = value } }
    }

    val toss: @Composable (Modifier) -> Unit = {
        OutlinedButton(onClick = { commit(Decision.Toss) }, modifier = it, contentPadding = ButtonPadding) {
            ButtonBody(R.drawable.ic_bin, R.string.deck_toss)
        }
    }
    val undo: @Composable (Modifier) -> Unit = {
        FilledTonalButton(onClick = onUndo, modifier = it, enabled = canUndo && !leaving, contentPadding = ButtonPadding) {
            ButtonBody(R.drawable.ic_undo, R.string.deck_undo)
        }
    }
    val keep: @Composable (Modifier) -> Unit = {
        Button(onClick = { commit(Decision.Keep) }, modifier = it, contentPadding = ButtonPadding) {
            ButtonBody(UiR.drawable.ic_check, R.string.deck_keep)
        }
    }
    val card: @Composable (Modifier) -> Unit = { cardModifier ->
        val tossAction = stringResource(R.string.deck_toss)
        val keepAction = stringResource(R.string.deck_keep)
        Box(cardModifier.onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }) {
            // One keyed list, so the card underneath keeps its loaded picture when it comes to the top.
            listOfNotNull(next, current).forEach { item ->
                key(item.id) {
                    val top = item.id == current.id
                    val hint = leaning.takeIf { top }
                    val keeping = hint == Decision.Keep
                    val edge = if (keeping) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    Card(
                        border = if (hint != null) BorderStroke(6.dp, edge) else null,
                        modifier =
                            if (!top) {
                                // Out of TalkBack's way until it is the card being decided.
                                Modifier
                                    .fillMaxSize()
                                    .padding(bottom = PEEK)
                                    .graphicsLayer {
                                        scaleX = NEXT_SCALE
                                        translationY = PEEK.toPx()
                                    }.clearAndSetSemantics {}
                            } else {
                                Modifier
                                    .fillMaxSize()
                                    .padding(bottom = PEEK)
                                    .testTag(CARD_TAG)
                                    .graphicsLayer {
                                        translationX = offset
                                        rotationZ = offset / width * TILT
                                        alpha = fade.value
                                    }.pointerInput(item.id) {
                                        detectHorizontalDragGestures(
                                            onDragStart = { settling?.cancel() },
                                            onDragEnd = {
                                                when {
                                                    offset > size.width * COMMIT -> commit(Decision.Keep)
                                                    offset < -size.width * COMMIT -> commit(Decision.Toss)
                                                    else -> settle()
                                                }
                                            },
                                            onDragCancel = ::settle,
                                        ) { change, amount ->
                                            change.consume()
                                            if (!leaving) offset += amount
                                        }
                                    }.semantics {
                                        customActions =
                                            listOf(
                                                CustomAccessibilityAction(tossAction) {
                                                    commit(Decision.Toss)
                                                    true
                                                },
                                                CustomAccessibilityAction(keepAction) {
                                                    commit(Decision.Keep)
                                                    true
                                                },
                                            )
                                    }
                            },
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            Picture(item, playable = top && !leaving && still)
                            if (hint != null) {
                                Tag(
                                    if (keeping) keepAction else tossAction,
                                    Modifier.align(if (keeping) Alignment.CenterStart else Alignment.CenterEnd),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(modifier.fillMaxWidth()) {
            if (maxWidth > maxHeight) {
                Row(
                    Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    toss(Modifier)
                    card(Modifier.weight(1f))
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        undo(Modifier)
                        keep(Modifier)
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    card(Modifier.fillMaxWidth().weight(1f))
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        toss(Modifier.weight(1f))
                        undo(Modifier.weight(1f))
                        keep(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ButtonBody(
    @DrawableRes icon: Int,
    @StringRes label: Int,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(painterResource(icon), contentDescription = null)
        Text(stringResource(label), maxLines = 1)
    }
}

/** A word on an opaque ground, so it reads over any photo. */
@Composable
private fun Tag(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        modifier
            .padding(16.dp)
            .background(MaterialTheme.colorScheme.inverseSurface, MaterialTheme.shapes.small)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        color = MaterialTheme.colorScheme.inverseOnSurface,
        style = MaterialTheme.typography.titleLarge,
    )
}

@Composable
private fun Picture(
    item: MediaItem,
    playable: Boolean,
) {
    var playing by remember(item.id) { mutableStateOf(false) }
    // A swipe or leaving the top ends playback for good: nothing restarts on its own.
    LaunchedEffect(playable) { if (!playable) playing = false }
    val video = item.type == MediaType.Video
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // Swiping stops the video: the player leaves and the poster comes back.
        if (video && playing && playable) {
            VideoPlayer(item.uri, onEnd = { playing = false })
            return@BoxWithConstraints
        }
        val description = stringResource(if (video) R.string.deck_video else R.string.deck_photo)
        when (val thumbnail = rememberThumbnail(item.uri, constraints.maxWidth, constraints.maxHeight)) {
            Thumbnail.Loading -> {
                CircularProgressIndicator()
            }

            Thumbnail.Unreadable -> {
                Text(stringResource(R.string.deck_unreadable), Modifier.padding(16.dp))
            }

            is Thumbnail.Loaded -> {
                Image(
                    thumbnail.bitmap.asImageBitmap(),
                    contentDescription = description,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
            }
        }
        if (video && playable) {
            IconButton(onClick = { playing = true }, modifier = Modifier.size(72.dp)) {
                Icon(
                    painterResource(R.drawable.ic_play),
                    contentDescription = stringResource(R.string.deck_play),
                    modifier =
                        Modifier
                            .size(64.dp)
                            .background(MaterialTheme.colorScheme.inverseSurface, MaterialTheme.shapes.extraLarge),
                    tint = MaterialTheme.colorScheme.inverseOnSurface,
                )
            }
        }
    }
}

internal const val CARD_TAG = "deck_card"
private val ButtonPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
private val PEEK = 12.dp
private const val NEXT_SCALE = 0.94f
private const val COMMIT = 0.4f
private const val HINT = 0.05f
private const val TILT = 8f
