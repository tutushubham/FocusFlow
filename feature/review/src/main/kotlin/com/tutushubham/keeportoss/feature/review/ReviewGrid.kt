package com.tutushubham.keeportoss.feature.review

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.tutushubham.keeportoss.core.ui.Thumbnail
import com.tutushubham.keeportoss.core.ui.rememberThumbnail
import io.github.tutushubham.media.MediaItem
import io.github.tutushubham.media.MediaType
import com.tutushubham.keeportoss.core.ui.R as UiR

/** Three columns on a compact width, up to six. A tap ticks or unticks, a long press shows the item large. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ReviewGrid(
    cells: List<Cell>,
    enabled: Boolean,
    grouped: Boolean,
    onToggle: (Long) -> Unit,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = {},
    state: LazyGridState = rememberLazyGridState(),
) {
    var previewing by rememberSaveable { mutableStateOf<Long?>(null) }
    BoxWithConstraints(modifier) {
        val columns = (maxWidth / 120.dp).toInt().coerceIn(3, 6)
        LazyVerticalGrid(
            state = state,
            columns = GridCells.Fixed(columns),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { header() }
            cells.groupBy { it.albumId }.forEach { (albumId, inAlbum) ->
                if (grouped) {
                    item(key = "album:$albumId", span = { GridItemSpan(maxLineSpan) }) { AlbumHeader(inAlbum) }
                }
                items(inAlbum, key = { it.item.id }) { cell ->
                    val video = cell.item.type == MediaType.Video
                    val label =
                        stringResource(
                            when {
                                video && cell.ticked -> R.string.review_video_toss
                                video -> R.string.review_video_keep
                                cell.ticked -> R.string.review_photo_toss
                                else -> R.string.review_photo_keep
                            },
                        )
                    Box(
                        Modifier
                            .aspectRatio(1f)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .combinedClickable(
                                enabled = enabled,
                                onClickLabel =
                                    stringResource(if (cell.ticked) R.string.review_keep_it else R.string.review_toss_it),
                                onLongClickLabel = stringResource(R.string.review_preview),
                                onLongClick = { previewing = cell.item.id },
                                onClick = { onToggle(cell.item.id) },
                            ).semantics { contentDescription = label },
                    ) {
                        Picture(
                            cell.item,
                            CELL_PIXELS,
                            ContentScale.Crop,
                            Modifier.fillMaxSize().alpha(if (cell.ticked) 1f else KEPT_ALPHA),
                        )
                        if (cell.ticked) {
                            Icon(
                                painterResource(UiR.drawable.ic_check),
                                contentDescription = null,
                                modifier =
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .size(24.dp)
                                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                                        .padding(2.dp),
                                tint = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }
            }
        }
    }
    cells.firstOrNull { it.item.id == previewing }?.let { cell ->
        val close = stringResource(R.string.review_close_preview)
        Dialog(onDismissRequest = { previewing = null }) {
            Picture(
                cell.item,
                PREVIEW_PIXELS,
                ContentScale.Fit,
                Modifier
                    .fillMaxSize()
                    .clickable(onClickLabel = close) { previewing = null }
                    .semantics { contentDescription = close },
                original = cell.item.type == MediaType.Image,
            )
        }
    }
}

/** The album a run of cells came from, and how many of them are still ticked. */
@Composable
private fun AlbumHeader(cells: List<Cell>) {
    val name = cells.first().albumName ?: stringResource(R.string.review_unnamed_album)
    Text(
        stringResource(R.string.review_album_header, name, cells.count { it.ticked }),
        Modifier.padding(top = 12.dp, bottom = 4.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
    )
}

@Composable
private fun Picture(
    item: MediaItem,
    pixels: Int,
    scale: ContentScale,
    modifier: Modifier,
    original: Boolean = false,
) {
    (rememberThumbnail(item.uri, pixels, pixels, original) as? Thumbnail.Loaded)?.let {
        Image(it.bitmap.asImageBitmap(), contentDescription = null, modifier = modifier, contentScale = scale)
    }
}

private const val KEPT_ALPHA = 0.4f
private const val CELL_PIXELS = 384
private const val PREVIEW_PIXELS = 2400
