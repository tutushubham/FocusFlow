package com.tutushubham.keeportoss.feature.deck

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.systemGestureExclusion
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import com.tutushubham.keeportoss.core.ui.ActionHeight
import com.tutushubham.keeportoss.core.ui.MediaViewer
import com.tutushubham.keeportoss.core.ui.Thumbnail
import com.tutushubham.keeportoss.core.ui.rememberThumbnail
import io.github.tutushubham.designsystem.DsTokens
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
    onCommit: () -> Unit,
    onDecide: (Decision) -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Written straight from the gesture, so the release always sees where the finger got to.
    var offset by remember(current.id) { mutableFloatStateOf(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    // Muted until asked, then kept for the videos that follow.
    var sound by rememberSaveable { mutableStateOf(false) }
    var leaving by remember(current.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val reducedMotion = DsTokens.reducedMotion
    val fade = remember(current.id) { Animatable(1f) }
    var settling by remember { mutableStateOf<Job?>(null) }
    var released by remember { mutableLongStateOf(0L) }
    // Read through derivedStateOf, so the card is not rebuilt for every pixel of a drag.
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
        onCommit()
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
                    animate(offset, target, animationSpec = tween(FLY_MILLIS, easing = FastOutLinearInEasing)) { value, _ ->
                        offset = value
                    }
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
        // Ignored while a card leaves rather than disabled, so it does not flash on every swipe.
        val press = { if (!leaving) onUndo() }
        FilledTonalButton(onClick = press, modifier = it, enabled = canUndo, contentPadding = ButtonPadding) {
            ButtonBody(R.drawable.ic_undo, R.string.deck_undo)
        }
    }
    val keep: @Composable (Modifier) -> Unit = {
        Button(onClick = { commit(Decision.Keep) }, modifier = it, contentPadding = ButtonPadding) {
            ButtonBody(UiR.drawable.ic_check, R.string.deck_keep)
        }
    }
    val density = LocalDensity.current.density
    var zoomed by remember(current.id) { mutableStateOf<MediaItem?>(null) }
    zoomed?.let { MediaViewer(it.uri, onClose = { zoomed = null }) }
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
                                        // Grows into place as the top card is dragged away, so nothing jumps.
                                        val away = (abs(offset) / (width * COMMIT)).coerceIn(0f, 1f)
                                        scaleX = NEXT_SCALE + (1f - NEXT_SCALE) * away
                                        translationY = PEEK.toPx() * (1f - away)
                                    }.clearAndSetSemantics {}
                            } else {
                                Modifier
                                    .fillMaxSize()
                                    .padding(bottom = PEEK)
                                    .testTag(CARD_TAG)
                                    // A swipe that starts near an edge decides the card; it is not Back.
                                    .systemGestureExclusion { edgeBand(it.size.width, it.size.height, density) }
                                    .graphicsLayer {
                                        translationX = offset
                                        rotationZ = offset / width * TILT
                                        alpha = fade.value
                                    }.pointerInput(item.id) {
                                        // Seen before the drag detector below handles the release.
                                        awaitPointerEventScope {
                                            while (true) {
                                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                                event.changes
                                                    .firstOrNull { it.changedToUpIgnoreConsumed() }
                                                    ?.let { released = it.uptimeMillis }
                                            }
                                        }
                                    }.pointerInput(item.id) {
                                        val velocity = VelocityTracker()
                                        var moved = 0L
                                        detectHorizontalDragGestures(
                                            onDragStart = {
                                                velocity.resetTracking()
                                                settling?.cancel()
                                            },
                                            onDragEnd = {
                                                // Held still before letting go: no flick, however fast it got there.
                                                val held = released - moved > HELD_MILLIS
                                                val flick = if (held) 0f else velocity.calculateVelocity().x
                                                val decision =
                                                    swipeDecision(offset, flick, size.width.toFloat(), FLICK.toPx())
                                                if (decision != null) commit(decision) else settle()
                                            },
                                            onDragCancel = ::settle,
                                        ) { change, amount ->
                                            velocity.addPointerInputChange(change)
                                            moved = change.uptimeMillis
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
                            Picture(item, top, sound, onZoom = { zoomed = item }) { sound = it }
                            if (top) Details(item, Modifier.align(Alignment.TopCenter))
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
                    toss(Modifier.width(SIDE_WIDTH).heightIn(min = ActionHeight))
                    card(Modifier.weight(1f))
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        undo(Modifier.width(SIDE_WIDTH).heightIn(min = ActionHeight))
                        keep(Modifier.width(SIDE_WIDTH).heightIn(min = ActionHeight))
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    card(Modifier.fillMaxWidth().weight(1f))
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        toss(Modifier.weight(1f).heightIn(min = ActionHeight))
                        undo(Modifier.weight(1f).heightIn(min = ActionHeight))
                        keep(Modifier.weight(1f).heightIn(min = ActionHeight))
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

/**
 * The part of the screen's edges beside the card where a swipe is the deck's, not Back. Android honours at most
 * 200dp of height per edge, so it sits where a thumb swipes; it reaches past the card over the screen's margin.
 */
private fun edgeBand(
    width: Int,
    height: Int,
    density: Float,
): Rect {
    val half = EDGE_BAND.value * density / 2
    val margin = EDGE_REACH.value * density
    val middle = height * EDGE_MIDDLE
    return Rect(-margin, middle - half, width + margin, middle + half)
}

/** When it was taken or saved, how big it is and, for a video, how long: what the choice often turns on. */
@Composable
private fun Details(
    item: MediaItem,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val text =
        listOfNotNull(
            DateUtils.formatDateTime(context, item.date.toEpochMilli(), DATE_FORMAT),
            Formatter.formatShortFileSize(context, item.bytes),
            item.duration?.let { DateUtils.formatElapsedTime(it.seconds) },
        ).joinToString(" · ")
    Text(
        text,
        modifier
            .padding(8.dp)
            .background(MaterialTheme.colorScheme.inverseSurface.copy(alpha = DETAILS_ALPHA), MaterialTheme.shapes.small)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.inverseOnSurface,
        style = MaterialTheme.typography.labelMedium,
    )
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
    top: Boolean,
    sound: Boolean,
    onZoom: () -> Unit,
    onSoundChange: (Boolean) -> Unit,
) {
    val video = item.type == MediaType.Video
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val description = stringResource(if (video) R.string.deck_video else R.string.deck_photo)
        val picture = rememberThumbnail(item.uri, constraints.maxWidth, constraints.maxHeight, original = !video)
        when (val thumbnail = picture) {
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
                    // A video takes taps for its sound.
                    modifier =
                        Modifier.fillMaxSize().then(
                            if (video || !top) {
                                Modifier
                            } else {
                                Modifier.clickable(
                                    interactionSource = null,
                                    indication = null,
                                    onClickLabel = stringResource(R.string.deck_zoom),
                                    onClick = onZoom,
                                )
                            },
                        ),
                    contentScale = ContentScale.Fit,
                )
            }
        }
        // Over the poster; only the card being decided plays, also while it is dragged or flying off.
        if (video && top) VideoPlayer(item.uri, autoplay = !DsTokens.reducedMotion, sound, onSoundChange)
    }
}

internal const val CARD_TAG = "deck_card"
private val ButtonPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
private val PEEK = 12.dp
private const val NEXT_SCALE = 0.94f
private val SIDE_WIDTH = 112.dp

/** Per second: faster than this is a flick, which decides by its direction. */
private val FLICK = 600.dp
private const val FLY_MILLIS = 180
private const val HELD_MILLIS = 40
private const val COMMIT = 0.3f
private const val HINT = 0.05f
private const val TILT = 8f
private val EDGE_BAND = 200.dp
private val EDGE_REACH = 32.dp
private const val EDGE_MIDDLE = 0.6f
private const val DETAILS_ALPHA = 0.85f
private const val DATE_FORMAT =
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH

/**
 * What letting go does: a flick decides the way it goes, unless it goes back against the drag, which returns the
 * card, as does a slow release short of [COMMIT] of the width. Pixels, and pixels per second.
 */
internal fun swipeDecision(
    offset: Float,
    velocity: Float,
    width: Float,
    flick: Float,
): Decision? {
    val flicked = abs(velocity) >= flick && abs(offset) > width * HINT
    val commits =
        if (flicked) velocity > 0 == offset > 0 else abs(offset) > width * COMMIT && abs(velocity) < flick
    return when {
        !commits -> null
        offset > 0 -> Decision.Keep
        else -> Decision.Toss
    }
}
