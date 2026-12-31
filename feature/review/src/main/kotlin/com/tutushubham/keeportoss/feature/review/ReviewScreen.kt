package com.tutushubham.keeportoss.feature.review

import android.app.Activity
import android.net.Uri
import android.provider.MediaStore
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import com.tutushubham.keeportoss.core.ui.BackBar
import com.tutushubham.keeportoss.core.ui.Failed
import com.tutushubham.keeportoss.core.ui.Loading
import com.tutushubham.keeportoss.core.ui.wideAction
import io.github.tutushubham.designsystem.ConfirmSheet
import io.github.tutushubham.designsystem.EmptyState
import io.github.tutushubham.media.MAX_ITEMS_PER_REQUEST
import io.github.tutushubham.media.RemovalKind
import com.tutushubham.keeportoss.core.ui.R as UiR

@Composable
fun ReviewScreen(
    onBack: () -> Unit,
    video: @Composable (Uri) -> Unit = {},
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
    val resolver = LocalContext.current.contentResolver
    var asked by rememberSaveable { mutableStateOf(0) }
    val restorer =
        rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
            if (it.resultCode == Activity.RESULT_OK) viewModel.restored(asked)
            asked = 0
        }
    val restore: (List<Uri>) -> Unit = { uris ->
        // One dialog at a time: a second tap must not count the same items twice.
        if (asked == 0) {
            val batch = uris.take(MAX_ITEMS_PER_REQUEST)
            asked = batch.size
            // Fails if an item has since left the trash: nothing changes.
            runCatching {
                val intent = MediaStore.createTrashRequest(resolver, batch, false)
                restorer.launch(IntentSenderRequest.Builder(intent.intentSender).build())
            }.onFailure { asked = 0 }
        }
    }
    ReviewContent(
        state,
        onBack,
        viewModel::load,
        viewModel::toggle,
        viewModel::remove,
        restore,
        video,
        onStartOver = { viewModel.startOver(onBack) },
    )
}

@Composable
internal fun ReviewContent(
    state: ReviewState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onToggle: (Long) -> Unit,
    onRemove: (RemovalKind) -> Unit,
    onRestore: (List<Uri>) -> Unit = {},
    video: @Composable (Uri) -> Unit = {},
    onStartOver: () -> Unit = {},
) {
    val open = state as? ReviewState.Open
    val waiting = open?.waiting == true
    // Leaving now would lose the report of what the dialog did.
    BackHandler(enabled = waiting) {}
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().fillMaxSize()) {
            TopBar(open, onBack, onRemove, onStartOver)
            when (state) {
                ReviewState.Loading -> {
                    Loading(stringResource(R.string.review_loading))
                }

                ReviewState.Failed -> {
                    Failed(onRetry)
                }

                is ReviewState.Open -> {
                    OpenReview(state, onBack, onToggle, onRemove, onRestore, video)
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
    onStartOver: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var confirming by rememberSaveable { mutableStateOf(false) }
    var startingOver by rememberSaveable { mutableStateOf(false) }
    val ticked = open?.ticked.orEmpty()
    val albums =
        open
            ?.cells
            .orEmpty()
            .filter { it.ticked }
            .distinctBy { it.albumId }
            .size
    val size = Formatter.formatShortFileSize(LocalContext.current, ticked.sumOf { it.bytes })
    val enabled = open != null && !open.waiting
    BackBar(
        title = stringResource(R.string.review_title),
        onBack = onBack,
        backEnabled = open?.waiting != true,
        subtitle = open?.let { pluralStringResource(R.plurals.review_subtitle, ticked.size, ticked.size, size) },
    ) {
        Box {
            IconButton(onClick = { menu = true }, enabled = enabled && !open?.cells.isNullOrEmpty()) {
                Icon(painterResource(UiR.drawable.ic_more), contentDescription = stringResource(R.string.review_more))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.review_delete)) },
                    enabled = ticked.isNotEmpty(),
                    onClick = {
                        menu = false
                        confirming = true
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.review_start_over)) },
                    onClick = {
                        menu = false
                        startingOver = true
                    },
                )
            }
        }
    }
    if (startingOver && enabled) {
        val summary = if (open?.allAlbums == true) R.string.review_start_over_all else R.string.review_start_over_album
        ConfirmSheet(
            verb = stringResource(R.string.review_start_over),
            summary = listOf(stringResource(summary)),
            onConfirm = {
                startingOver = false
                onStartOver()
            },
            onDismiss = { startingOver = false },
        )
    }
    if (confirming && enabled && ticked.isNotEmpty()) {
        ConfirmSheet(
            verb = stringResource(R.string.review_delete),
            summary =
                listOfNotNull(
                    pluralStringResource(R.plurals.review_delete_summary, ticked.size, ticked.size, size),
                    albums.takeIf { it > 1 }?.let { stringResource(R.string.review_delete_albums, it) },
                ),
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
    onRestore: (List<Uri>) -> Unit,
    video: @Composable (Uri) -> Unit = {},
) {
    val count = state.ticked.size
    val back = if (state.allAlbums) R.string.review_back_to_albums else R.string.review_back_to_deck
    Column(Modifier.fillMaxSize()) {
        // Scrolls with the grid, so large text never squeezes the grid away.
        val header: @Composable () -> Unit = {
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                state.report?.let { Outcome(it, onRestore) }
                if (state.gone > 0) Text(pluralStringResource(R.plurals.review_gone, state.gone, state.gone))
            }
        }
        // The result of a removal is in the header: bring it into view, wherever the grid was scrolled to.
        val grid = rememberLazyGridState()
        LaunchedEffect(state.report, state.gone) {
            if (state.report != null || state.gone > 0) grid.scrollToItem(0)
        }
        if (state.cells.isEmpty()) {
            // Scrolls, so the way back stays in reach with large text or in landscape.
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Box(Modifier.padding(horizontal = 16.dp)) { header() }
                EmptyState(
                    title = stringResource(R.string.review_empty_title),
                    reason = stringResource(R.string.review_empty_reason),
                    action = { Button(onClick = onBack) { Text(stringResource(back)) } },
                )
            }
            return@Column
        }
        ReviewGrid(
            state.cells,
            enabled = !state.waiting,
            grouped = state.allAlbums,
            onToggle = onToggle,
            modifier = Modifier.weight(1f),
            state = grid,
            video = video,
            header = {
                Column {
                    header()
                    // The report of a move to the trash says it too.
                    val told = state.report?.let { it.kind == RemovalKind.Trash && it.removed > 0 } == true
                    if (!told) {
                        Text(
                            stringResource(R.string.review_trash_note),
                            Modifier.padding(vertical = 4.dp),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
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
                    modifier = Modifier.wideAction(),
                ) {
                    Text(
                        if (count == 0) {
                            stringResource(R.string.review_nothing)
                        } else {
                            stringResource(R.string.review_trash, count)
                        },
                    )
                }
                if (count == 0) {
                    OutlinedButton(onClick = onBack, modifier = Modifier.padding(top = 8.dp).wideAction()) {
                        Text(stringResource(back))
                    }
                }
            }
        }
    }
}

/** Only what was checked: never "nothing was removed" when something may have been. */
@Composable
private fun Outcome(
    report: Report,
    onRestore: (List<Uri>) -> Unit,
) {
    val size = Formatter.formatShortFileSize(LocalContext.current, report.bytes)
    val trash = report.kind == RemovalKind.Trash
    if (report.removed > 0) {
        val plural = if (trash) R.plurals.review_trashed else R.plurals.review_deleted
        Text(pluralStringResource(plural, report.removed, report.removed, size))
    }
    if (report.restored > 0) {
        Text(pluralStringResource(R.plurals.review_restored, report.restored, report.restored))
    }
    if (report.restorable.isNotEmpty()) {
        TextButton(onClick = { onRestore(report.restorable) }) { Text(stringResource(R.string.review_restore)) }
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
