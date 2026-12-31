package com.tutushubham.keeportoss.feature.deck

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tutushubham.keeportoss.core.decisions.Decision
import com.tutushubham.keeportoss.core.ui.BackBar
import com.tutushubham.keeportoss.core.ui.Failed
import com.tutushubham.keeportoss.core.ui.Loading
import com.tutushubham.keeportoss.core.ui.wideAction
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
    val view = LocalView.current
    val haptics = remember(view) { Haptics(view) { viewModel.settings.value } }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    var startingOver by rememberSaveable { mutableStateOf(false) }
    if (startingOver) {
        StartOverSheet(
            onConfirm = {
                startingOver = false
                viewModel.startOver()
            },
            onDismiss = { startingOver = false },
        )
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().fillMaxSize()) {
            BackBar(viewModel.title, onBack, Modifier.padding(end = 16.dp)) {
                Counter(state)
                // At the end of an album the summary has its own button.
                val deck = (state as? DeckState.Open)?.deck
                if (deck != null && deck.reviewed > 0 && deck.current != null) More { startingOver = true }
            }
            when (val shown = state) {
                DeckState.Loading -> {
                    Loading(stringResource(R.string.deck_loading))
                }

                DeckState.Failed -> {
                    Failed(onRetry = viewModel::load)
                }

                is DeckState.Open -> {
                    OpenDeck(shown, haptics, onBack, onReview, viewModel::decide, viewModel::undo, viewModel::startOver)
                }
            }
        }
    }
}

@Composable
private fun More(onStartOver: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(UiR.drawable.ic_more), contentDescription = stringResource(R.string.deck_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.deck_start_over)) },
                onClick = {
                    open = false
                    onStartOver()
                },
            )
        }
    }
}

@Composable
private fun StartOverSheet(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    ConfirmSheet(
        verb = stringResource(R.string.deck_start_over),
        summary = listOf(stringResource(R.string.deck_start_over_summary)),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

/** "42 of 1,204" */
@Composable
private fun Counter(state: DeckState) {
    val deck = (state as? DeckState.Open)?.deck ?: return
    if (deck.items.isEmpty()) return
    val total = deck.items.size
    val position = (deck.reviewed + 1).coerceAtMost(total)
    Text(stringResource(R.string.deck_counter, position, total), style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun OpenDeck(
    state: DeckState.Open,
    haptics: Haptics,
    onBack: () -> Unit,
    onReview: () -> Unit,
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
    // Review would read the decisions without the one still on its way.
    var leaving by remember(current?.id) { mutableStateOf(false) }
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
                onCommit = {
                    leaving = true
                    haptics.perform(HapticEvent.Confirm)
                },
                onDecide = { onDecide(current.id, it) },
                onUndo = onUndo,
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(
                onClick = onReview,
                enabled = deck.marked.isNotEmpty() && !leaving,
                modifier = Modifier.padding(vertical = 8.dp).wideAction(),
            ) {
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
    EmptyState(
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
            Column(Modifier.widthIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (marked > 0) {
                    Button(onClick = onReview, modifier = Modifier.wideAction()) {
                        Text(stringResource(R.string.deck_review_short))
                    }
                }
                FilledTonalButton(onClick = onBack, modifier = Modifier.wideAction()) {
                    Text(stringResource(R.string.deck_back_to_albums))
                }
                if (state.deck.canUndo) {
                    OutlinedButton(onClick = onUndo, modifier = Modifier.wideAction()) {
                        Text(stringResource(R.string.deck_undo))
                    }
                }
                if (total > 0) {
                    OutlinedButton(onClick = { confirming = true }, modifier = Modifier.wideAction()) {
                        Text(stringResource(R.string.deck_start_over))
                    }
                }
            }
        },
        // Scrolls, so large text on a short screen keeps every button in reach.
        modifier = Modifier.verticalScroll(rememberScrollState()),
    )
    if (confirming) {
        StartOverSheet(
            onConfirm = {
                confirming = false
                onStartOver()
            },
            onDismiss = { confirming = false },
        )
    }
}

private const val RESUMED_MILLIS = 3_000L
