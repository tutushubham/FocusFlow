package com.tutushubham.keeportoss.feature.albums

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tutushubham.keeportoss.core.ui.Failed
import com.tutushubham.keeportoss.core.ui.Loading
import com.tutushubham.keeportoss.core.ui.wideAction
import io.github.tutushubham.designsystem.EmptyState
import io.github.tutushubham.disclosure.DisclosureResult
import io.github.tutushubham.disclosure.DisclosureTarget
import io.github.tutushubham.disclosure.DisclosureText
import io.github.tutushubham.disclosure.rememberDisclosureRequester
import com.tutushubham.keeportoss.core.ui.R as UiR

/**
 * Albums behind photo access (G1): the explanation is shown on first entry and the system is asked only after
 * "Allow access". The access is read again on every resume, because it can change in system settings.
 */
@Composable
fun AlbumsScreen(
    onOpenSettings: () -> Unit,
    onOpenAlbum: (id: String, title: String) -> Unit,
    onReviewAll: () -> Unit,
    viewModel: AlbumsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val albums by viewModel.state.collectAsStateWithLifecycle()
    var access by remember { mutableStateOf(context.photoAccess()) }
    val reset by viewModel.reset.collectAsStateWithLifecycle()
    val history = remember { AccessHistory(context) }
    val sortChoice = remember { SortChoice(context) }
    var sort by remember { mutableStateOf(sortChoice.sort) }
    var permanentlyDenied by remember { mutableStateOf(history.permanentlyDenied) }
    val permissions = remember { photoPermissions(Build.VERSION.SDK_INT) }

    val requester =
        rememberDisclosureRequester(
            target = DisclosureTarget.Runtime(permissions),
            text =
                DisclosureText(
                    title = stringResource(R.string.access_title),
                    body = stringResource(R.string.access_body),
                    acceptLabel = stringResource(R.string.access_allow),
                    declineLabel = stringResource(R.string.access_decline),
                    settingsNote = stringResource(R.string.access_off),
                    settingsLabel = stringResource(R.string.access_open_settings),
                ),
        ) { result ->
            // "Selected photos" leaves two permissions refused, so what was granted decides, not the result.
            access = context.photoAccess()
            permanentlyDenied = access == PhotoAccess.None && result == DisclosureResult.PermanentlyDenied
            history.permanentlyDenied = permanentlyDenied
        }
    // The user already accepted the explanation when access is limited: this reopens the system picker.
    val changeSelection =
        rememberLauncherForActivityResult(RequestMultiplePermissions()) {
            access = context.photoAccess()
            viewModel.reload()
        }

    LifecycleResumeEffect(Unit) {
        access = context.photoAccess()
        // Granted, or the system will prompt again (the user reset it in settings): forget the permanent refusal.
        if (access != PhotoAccess.None || context.canPrompt(permissions)) {
            permanentlyDenied = false
            history.permanentlyDenied = false
        }
        onPauseOrDispose { }
    }
    LaunchedEffect(Unit) {
        if (!history.explained && access == PhotoAccess.None) {
            history.explained = true
            requester.launch()
        }
    }

    LaunchedEffect(access) { viewModel.show(access) }

    AlbumsContent(
        access = access,
        albums = albums,
        onRetry = viewModel::reload,
        onOpenAlbum = onOpenAlbum,
        permanentlyDenied = permanentlyDenied,
        onAllow = requester::launch,
        onOpenAppInfo = { context.openAppInfo() },
        onChangeSelection = { changeSelection.launch(permissions.toTypedArray()) },
        onOpenSettings = onOpenSettings,
        sort = sort,
        onSort = {
            sort = it
            sortChoice.sort = it
        },
        onReviewAll = onReviewAll,
        reset = reset,
        onDismissReset = viewModel::dismissReset,
    )
}

@Composable
internal fun AlbumsContent(
    access: PhotoAccess,
    permanentlyDenied: Boolean,
    albums: AlbumsState,
    onRetry: () -> Unit,
    onOpenAlbum: (id: String, title: String) -> Unit,
    onAllow: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onChangeSelection: () -> Unit,
    onOpenSettings: () -> Unit,
    sort: AlbumSort = AlbumSort.Newest,
    onSort: (AlbumSort) -> Unit = {},
    onReviewAll: () -> Unit = {},
    reset: Boolean = false,
    onDismissReset: () -> Unit = {},
) {
    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 1040.dp).fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.albums_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                TextButton(onClick = onOpenSettings) {
                    Text(stringResource(R.string.albums_settings))
                }
            }
            if (reset) ResetNotice(onDismissReset)
            val banner: (@Composable () -> Unit)? =
                if (access == PhotoAccess.Limited) ({ LimitedBanner(onChangeSelection) }) else null
            when {
                access == PhotoAccess.None -> {
                    Scrolling { Denied(permanentlyDenied, onAllow, onOpenAppInfo) }
                }

                albums is AlbumsState.Loaded && albums.albums.isNotEmpty() -> {
                    SortMenu(sort, onSort)
                    AlbumGrid(
                        albums.albums,
                        albums.reviewed,
                        albums.marked,
                        sort,
                        onOpenAlbum,
                        header = banner,
                        modifier = Modifier.weight(1f),
                    )
                    ReviewAll(albums.marked, onReviewAll)
                }

                else -> {
                    Scrolling {
                        Column(Modifier.padding(horizontal = 16.dp)) { banner?.invoke() }
                        AlbumsMessage(albums, onRetry)
                    }
                }
            }
        }
    }
}

@Composable
private fun SortMenu(
    sort: AlbumSort,
    onSort: (AlbumSort) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.padding(horizontal = 16.dp)) {
        OutlinedButton(onClick = { open = true }) {
            Text(stringResource(R.string.albums_sort, stringResource(sort.label)))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            AlbumSort.entries.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(stringResource(choice.label)) },
                    onClick = {
                        open = false
                        onSort(choice)
                    },
                    modifier = Modifier.semantics { selected = choice == sort },
                    trailingIcon =
                        if (choice == sort) ({ Icon(painterResource(UiR.drawable.ic_check), null) }) else null,
                )
            }
        }
    }
}

/** The way into one review of every album's marks. Nothing marked, nothing shown. */
@Composable
private fun ReviewAll(
    marked: Map<String, Marked>,
    onReviewAll: () -> Unit,
) {
    val count = marked.values.sumOf { it.count }
    if (count == 0) return
    val size = Formatter.formatShortFileSize(LocalContext.current, marked.values.sumOf { it.bytes })
    Button(onClick = onReviewAll, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).wideAction()) {
        Text(pluralStringResource(R.plurals.albums_review_all, count, count, size))
    }
}

@Composable
private fun Scrolling(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), content = content)
}

@Composable
private fun ResetNotice(onDismiss: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Text(
            stringResource(R.string.albums_reset),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(onClick = onDismiss) { Text(stringResource(R.string.albums_reset_ok)) }
    }
}

@Composable
private fun LimitedBanner(onChangeSelection: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.access_limited), style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onChangeSelection) { Text(stringResource(R.string.access_change)) }
    }
}

@Composable
private fun Denied(
    permanentlyDenied: Boolean,
    onAllow: () -> Unit,
    onOpenAppInfo: () -> Unit,
) {
    EmptyState(
        title = stringResource(R.string.access_denied_title),
        reason = stringResource(if (permanentlyDenied) R.string.access_off else R.string.access_denied_reason),
    ) {
        Button(onClick = if (permanentlyDenied) onOpenAppInfo else onAllow) {
            Text(stringResource(if (permanentlyDenied) R.string.access_open_settings else R.string.access_allow))
        }
    }
}

/** Everything but a list of albums: still reading, a failed read, or a gallery with nothing in it. */
@Composable
private fun AlbumsMessage(
    albums: AlbumsState,
    onRetry: () -> Unit,
) {
    when (albums) {
        AlbumsState.Loading -> {
            Loading(stringResource(R.string.albums_loading), Modifier.fillMaxWidth().padding(32.dp))
        }

        AlbumsState.Failed -> {
            Failed(onRetry, stringResource(R.string.albums_error_title), stringResource(R.string.albums_error_reason))
        }

        is AlbumsState.Loaded -> {
            EmptyState(title = stringResource(R.string.albums_empty_title), reason = stringResource(R.string.albums_empty_reason))
        }
    }
}

private fun Context.canPrompt(permissions: List<String>): Boolean {
    val activity = generateSequence(this) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()
    return activity != null && permissions.any(activity::shouldShowRequestPermissionRationale)
}

private fun Context.openAppInfo() {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // No App Info screen on this device: the message on screen still says where access is turned on.
    }
}
