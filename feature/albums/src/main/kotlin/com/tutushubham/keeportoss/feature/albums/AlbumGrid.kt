package com.tutushubham.keeportoss.feature.albums

import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tutushubham.keeportoss.core.ui.Thumbnail
import com.tutushubham.keeportoss.core.ui.rememberThumbnail
import io.github.tutushubham.media.Album

/** One column on a compact width, then two to four. [header], if any, spans the grid and scrolls with it. */
@Composable
internal fun AlbumGrid(
    albums: List<Album>,
    reviewed: Map<String, Int>,
    marked: Map<String, Marked>,
    sort: AlbumSort,
    onOpen: (id: String, title: String) -> Unit,
    header: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = if (maxWidth < 600.dp) 1 else (maxWidth / 260.dp).toInt().coerceIn(2, 4)
        // A new order is read from its top, not from wherever the first visible album moved to.
        val grid = rememberSaveable(sort, saver = LazyGridState.Saver) { LazyGridState() }
        LazyVerticalGrid(
            state = grid,
            columns = GridCells.Fixed(columns),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (header != null) item(span = { GridItemSpan(maxLineSpan) }) { header() }
            items(albums.sortedFor(sort), key = Album::id) {
                AlbumCard(it, reviewed[it.id] ?: 0, marked[it.id]?.count ?: 0, sort == AlbumSort.ItemSize, onOpen)
            }
        }
    }
}

/** TalkBack reads it as one item. [reviewed] can count items that have since gone, so it is capped. */
@Composable
private fun AlbumCard(
    album: Album,
    reviewed: Int,
    marked: Int,
    showAverage: Boolean,
    onOpen: (id: String, title: String) -> Unit,
) {
    val title = album.name ?: stringResource(R.string.album_unnamed)
    val done = reviewed.coerceAtMost(album.count)
    val size = Formatter.formatShortFileSize(LocalContext.current, album.bytes)
    Card(onClick = { onOpen(album.id, title) }, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(album.cover.uri)
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    pluralStringResource(R.plurals.album_summary, album.count, album.count, size),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (showAverage) {
                    val each = Formatter.formatShortFileSize(LocalContext.current, album.averageBytes)
                    Text(stringResource(R.string.album_each, each), style = MaterialTheme.typography.bodyMedium)
                }
                if (marked > 0) {
                    Text(
                        pluralStringResource(R.plurals.album_marked, marked, marked),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Text(
                    when (done) {
                        0 -> stringResource(R.string.album_not_started)
                        album.count -> stringResource(R.string.album_all_reviewed)
                        else -> stringResource(R.string.album_progress, done, album.count)
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                LinearProgressIndicator(
                    progress = { done.toFloat() / album.count },
                    modifier = Modifier.fillMaxWidth(),
                    // The default track is nearly the card's own colour.
                    trackColor = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        }
    }
}

@Composable
private fun Cover(uri: Uri) {
    val cover = (rememberThumbnail(uri, 256, 256) as? Thumbnail.Loaded)?.bitmap
    Box(Modifier.size(72.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceVariant)) {
        // A cover that cannot be decoded leaves the plain square.
        cover?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}
