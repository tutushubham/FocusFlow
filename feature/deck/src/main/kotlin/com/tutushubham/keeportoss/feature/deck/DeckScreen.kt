package com.tutushubham.keeportoss.feature.deck

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tutushubham.keeportoss.core.decisions.Decision
import com.tutushubham.keeportoss.core.ui.Loading
import io.github.tutushubham.designsystem.ConfirmSheet
import io.github.tutushubham.designsystem.EmptyState
import io.github.tutushubham.haptics.HapticEvent
import io.github.tutushubham.haptics.Haptics
import kotlinx.coroutines.delay
import com.tutushubham.keeportoss.core.ui.R as UiR

@Composable
fun DeckScreen(
    onBack: () -> Unit,
    onReview: () -> Unit,
    viewModel: DeckViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    val view = LocalView.current
    val haptics = remember(view) { Haptics(view) { viewModel.settings.value } }
    DeckContent(
        viewModel.title,
        state,
        onBack,
        onReview,
        onRetry = viewModel::load,
        onCommit = { haptics.perform(HapticEvent.Confirm) },
        onDecide = viewModel::decide,
        onUndo = viewModel::undo,
        onStartOver = viewModel::startOver,
    )
}

@Composable
internal fun DeckContent(
    title: String,
    state: DeckState,
    onBack: () -> Unit,
    onReview: () -> Unit,
    onRetry: () -> Unit,
    onCommit: () -> Unit,
    onDecide: (Long, Decision) -> Unit,
    onUndo: () -> Unit,
    onStartOver: () -> Unit,
) {
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().fillMaxSize()) {
            TopBar(title, state as? DeckState.Open, onBack)
            when (state) {
                DeckState.Loading -> {
                    Loading(stringResource(R.string.deck_loading))
                }

                DeckState.Failed -> {
                    EmptyState(
                        title = stringResource(R.string.deck_error_title),
                        reason = stringResource(R.string.deck_error_reason),
                        action = { Button(onClick = onRetry) { Text(stringResource(R.string.deck_retry)) } },
                    )
                }

                is DeckState.Open -> {
                    OpenDeck(state, onBack, onReview, onCommit, onDecide, onUndo, onStartOver)
                }
            }
        }
    }
}

@Composable
private fun TopBar(
    title: String,
    open: DeckState.Open?,
    onBack: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(painterResource(UiR.drawable.ic_back), contentDescription = stringResource(R.string.deck_back))
        }
        Text(
            title,
            Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val total = open?.deck?.items?.size ?: 0
        if (open != null && total > 0) {
            val position = (open.deck.reviewed + 1).coerceAtMost(total)
            Text(stringResource(R.string.deck_counter, position, total), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun OpenDeck(
    state: DeckState.Open,
    onBack: () -> Unit,
    onReview: () -> Unit,
    onCommit: () -> Unit,
    onDecide: (Long, Decision) -> Unit,
    onUndo: () -> Unit,
    onStartOver: () -> Unit,
) {
    val deck = state.deck
    var showResumed by rememberSaveable { mutableStateOf(state.resumed) }
    LaunchedEffect(showResumed) {
        if (showResumed) {
            delay(RESUMED_MILLIS)
            showResumed = false
        }
    }
    val current = deck.current?.let(state.items::get)
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (showResumed && current != null) Text(stringResource(R.string.deck_resumed))
        if (state.gone > 0) {
            Text(
                pluralStringResource(R.plurals.deck_gone, state.gone, state.gone),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Announcement(state)
        if (current == null) {
            Summary(state, onBack, onReview, onUndo, onStartOver)
        } else {
            SwipeDeck(
                current = current,
                next = deck.next?.let(state.items::get),
                canUndo = deck.canUndo,
                onCommit = onCommit,
                onDecide = { onDecide(current.id, it) },
                onUndo = onUndo,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onReview, enabled = deck.marked.isNotEmpty()) {
                Text(stringResource(R.string.deck_review, deck.marked.size))
            }
        }
    }
}

/** "Tossed. 41 left", read out after each decision. Always composed, so TalkBack sees it change. */
@Composable
private fun Announcement(state: DeckState.Open) {
    val left = state.deck.items.size - state.deck.reviewed
    val text =
        when (state.last) {
            Action.Kept -> stringResource(R.string.deck_said_kept, left)
            Action.Tossed -> stringResource(R.string.deck_said_tossed, left)
            Action.Undone -> stringResource(R.string.deck_said_undone, left)
            null -> " "
        }
    Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun Summary(
    state: DeckState.Open,
    onBack: () -> Unit,
    onReview: () -> Unit,
    onUndo: () -> Unit,
    onStartOver: () -> Unit,
) {
    val total = state.deck.items.size
    val marked = state.deck.marked.size
    var confirming by rememberSaveable { mutableStateOf(false) }
    if (confirming) {
        ConfirmSheet(
            verb = stringResource(R.string.deck_start_over),
            summary = listOf(stringResource(R.string.deck_start_over_summary)),
            onConfirm = {
                confirming = false
                onStartOver()
            },
            onDismiss = { confirming = false },
        )
    }
    EmptyState(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        title =
            if (total == 0) {
                stringResource(R.string.deck_empty)
            } else {
                pluralStringResource(R.plurals.deck_all_reviewed, total, total)
            },
        reason =
            if (marked == 0) {
                stringResource(R.string.deck_none_marked)
            } else {
                pluralStringResource(R.plurals.deck_marked, marked, marked)
            },
        action = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
                if (state.deck.canUndo) OutlinedButton(onClick = onUndo) { Text(stringResource(R.string.deck_undo)) }
                if (marked > 0) Button(onClick = onReview) { Text(stringResource(R.string.deck_review_short)) }
                FilledTonalButton(onClick = onBack) { Text(stringResource(R.string.deck_back_to_albums)) }
                if (total > 0) TextButton(onClick = { confirming = true }) { Text(stringResource(R.string.deck_start_over)) }
            }
        },
    )
}

private const val RESUMED_MILLIS = 3_000L
