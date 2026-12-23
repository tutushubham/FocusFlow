package com.tutushubham.keeportoss.feature.review

import android.app.Activity
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tutushubham.designsystem.ConfirmSheet
import io.github.tutushubham.designsystem.EmptyState
import io.github.tutushubham.media.MAX_ITEMS_PER_REQUEST
import io.github.tutushubham.media.RemovalKind
import com.tutushubham.keeportoss.core.ui.R as UiR

@Composable
fun ReviewScreen(
    onBack: () -> Unit,
    viewModel: ReviewViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
            viewModel.answered(it.resultCode == Activity.RESULT_OK)
        }
    val request = (state as? ReviewState.Open)?.request
    LaunchedEffect(request) {
        if (request != null) {
            viewModel.launched()
            runCatching { launcher.launch(IntentSenderRequest.Builder(request.intentSender).build()) }
                .onFailure { viewModel.answered(false) }
        }
    }
    ReviewContent(state, onBack, viewModel::load, viewModel::toggle, viewModel::remove)
}

@Composable
internal fun ReviewContent(
    state: ReviewState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onToggle: (Long) -> Unit,
    onRemove: (RemovalKind) -> Unit,
) {
    val open = state as? ReviewState.Open
    val waiting = open?.waiting == true
    // Leaving now would lose the report of what the dialog did.
    BackHandler(enabled = waiting) {}
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().fillMaxSize()) {
            TopBar(open, onBack, onRemove)
            when (state) {
                ReviewState.Loading -> {
                    val loading = stringResource(R.string.review_loading)
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.semantics { contentDescription = loading })
                    }
                }

                ReviewState.Failed -> {
                    EmptyState(
                        title = stringResource(R.string.review_error_title),
                        reason = stringResource(R.string.review_error_reason),
                        action = { Button(onClick = onRetry) { Text(stringResource(R.string.review_retry)) } },
                    )
                }

                is ReviewState.Open -> {
                    OpenReview(state, onBack, onToggle, onRemove)
                }
            }
        }
    }
}

@Composable
private fun TopBar(
    open: ReviewState.Open?,
    onBack: () -> Unit,
    onRemove: (RemovalKind) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var confirming by rememberSaveable { mutableStateOf(false) }
    val ticked = open?.ticked.orEmpty()
    val size = Formatter.formatShortFileSize(LocalContext.current, ticked.sumOf { it.bytes })
    val enabled = open != null && !open.waiting
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, enabled = open?.waiting != true) {
            Icon(painterResource(UiR.drawable.ic_back), contentDescription = stringResource(R.string.review_back))
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.review_title), style = MaterialTheme.typography.titleLarge)
            if (open != null) {
                Text(
                    pluralStringResource(R.plurals.review_subtitle, ticked.size, ticked.size, size),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Box {
            IconButton(onClick = { menu = true }, enabled = enabled && ticked.isNotEmpty()) {
                Icon(painterResource(R.drawable.ic_more), contentDescription = stringResource(R.string.review_more))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.review_delete)) },
                    onClick = {
                        menu = false
                        confirming = true
                    },
                )
            }
        }
    }
    if (confirming && enabled && ticked.isNotEmpty()) {
        ConfirmSheet(
            verb = stringResource(R.string.review_delete),
            summary = listOf(pluralStringResource(R.plurals.review_delete_summary, ticked.size, ticked.size, size)),
            onConfirm = {
                confirming = false
                onRemove(RemovalKind.Delete)
            },
            onDismiss = { confirming = false },
        )
    }
}

@Composable
private fun OpenReview(
    state: ReviewState.Open,
    onBack: () -> Unit,
    onToggle: (Long) -> Unit,
    onRemove: (RemovalKind) -> Unit,
) {
    val count = state.ticked.size
    Column(Modifier.fillMaxSize()) {
        // Scrolls with the grid, so large text never squeezes the grid away.
        val header: @Composable () -> Unit = {
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                state.report?.let { Outcome(it) }
                if (state.gone > 0) Text(pluralStringResource(R.plurals.review_gone, state.gone, state.gone))
            }
        }
        // The result of a removal is in the header: bring it into view, wherever the grid was scrolled to.
        val grid = rememberLazyGridState()
        LaunchedEffect(state.report, state.gone) {
            if (state.report != null || state.gone > 0) grid.scrollToItem(0)
        }
        if (state.cells.isEmpty()) {
            Box(Modifier.padding(horizontal = 16.dp)) { header() }
            EmptyState(
                title = stringResource(R.string.review_empty_title),
                reason = stringResource(R.string.review_empty_reason),
                action = { Button(onClick = onBack) { Text(stringResource(R.string.review_back_to_deck)) } },
            )
            return@Column
        }
        ReviewGrid(
            state.cells,
            enabled = !state.waiting,
            onToggle = onToggle,
            modifier = Modifier.weight(1f),
            state = grid,
            header = {
                Column {
                    header()
                    Text(
                        stringResource(R.string.review_trash_note),
                        Modifier.padding(vertical = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
        )
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (state.waiting) {
                CircularProgressIndicator()
                Text(stringResource(R.string.review_waiting), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            } else {
                if (count > MAX_ITEMS_PER_REQUEST) {
                    val steps = (count + MAX_ITEMS_PER_REQUEST - 1) / MAX_ITEMS_PER_REQUEST
                    Text(stringResource(R.string.review_steps, steps))
                }
                Button(
                    onClick = { onRemove(RemovalKind.Trash) },
                    enabled = count > 0,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        if (count == 0) {
                            stringResource(R.string.review_nothing)
                        } else {
                            stringResource(R.string.review_trash, count)
                        },
                    )
                }
                if (count == 0) TextButton(onClick = onBack) { Text(stringResource(R.string.review_back_to_deck)) }
            }
        }
    }
}

/** Only what was checked: never "nothing was removed" when something may have been. */
@Composable
private fun Outcome(report: Report) {
    val size = Formatter.formatShortFileSize(LocalContext.current, report.bytes)
    val trash = report.kind == RemovalKind.Trash
    if (report.removed > 0) {
        val plural = if (trash) R.plurals.review_trashed else R.plurals.review_deleted
        Text(pluralStringResource(plural, report.removed, report.removed, size))
    }
    if (report.removed == 0 && report.unknown == 0 && report.alreadyGone == 0) {
        Text(stringResource(R.string.review_nothing_removed))
    } else if (report.notRemoved > 0) {
        Text(pluralStringResource(R.plurals.review_not_removed, report.notRemoved, report.notRemoved))
    }
    if (report.unknown > 0) Text(pluralStringResource(R.plurals.review_unknown, report.unknown, report.unknown))
    if (report.alreadyGone > 0) {
        Text(pluralStringResource(R.plurals.review_gone, report.alreadyGone, report.alreadyGone))
    }
}
