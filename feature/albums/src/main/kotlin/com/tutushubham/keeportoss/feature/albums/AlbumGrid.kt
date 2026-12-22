package com.tutushubham.keeportoss.feature.albums

import android.graphics.Bitmap
import android.net.Uri
import android.text.format.Formatter
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tutushubham.media.Album
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One column on a compact width, then two to four. [header], if any, spans the grid and scrolls with it. */
@Composable
internal fun AlbumGrid(
    albums: List<Album>,
    header: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = if (maxWidth < 600.dp) 1 else (maxWidth / 260.dp).toInt().coerceIn(2, 4)
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (header != null) item(span = { GridItemSpan(maxLineSpan) }) { header() }
            items(albums, key = Album::id) { AlbumCard(it) }
        }
    }
}

/** Not tappable yet: the deck it opens is a later card. TalkBack reads it as one item. */
@Composable
private fun AlbumCard(album: Album) {
    val size = Formatter.formatShortFileSize(LocalContext.current, album.bytes)
    Card(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(album.cover.uri)
            Column {
                Text(album.name ?: stringResource(R.string.album_unnamed), style = MaterialTheme.typography.titleMedium)
                Text(
                    pluralStringResource(R.plurals.album_summary, album.count, album.count, size),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun Cover(uri: Uri) {
    val resolver = LocalContext.current.contentResolver
    val cover by produceState<Bitmap?>(null, uri) {
        value =
            withContext(Dispatchers.IO) {
                // A cover that cannot be decoded (gone, corrupt, no access) leaves the plain square.
                runCatching { resolver.loadThumbnail(uri, Size(256, 256), null) }.getOrNull()
            }
    }
    val shape =
        Modifier
            .size(72.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceVariant)
    cover?.let { Image(it.asImageBitmap(), contentDescription = null, modifier = shape, contentScale = ContentScale.Crop) }
        ?: Column(shape) {}
}
