package com.tutushubham.keeportoss.feature.albums

import android.content.Context
import androidx.annotation.StringRes
import io.github.tutushubham.media.Album

/** The order of the albums list. Every order but [Newest] puts the largest first. */
internal enum class AlbumSort(
    @StringRes val label: Int,
) {
    Newest(R.string.sort_newest),
    TotalSize(R.string.sort_total_size),
    ItemCount(R.string.sort_item_count),
    ItemSize(R.string.sort_item_size),
}

internal val Album.averageBytes: Long get() = if (count > 0) bytes / count else 0

/** Albums arrive newest first; equals keep that order. */
internal fun List<Album>.sortedFor(sort: AlbumSort): List<Album> =
    when (sort) {
        AlbumSort.Newest -> this
        AlbumSort.TotalSize -> sortedByDescending { it.bytes }
        AlbumSort.ItemCount -> sortedByDescending { it.count }
        AlbumSort.ItemSize -> sortedByDescending { it.averageBytes }
    }

/** The chosen order, kept across launches. */
internal class SortChoice(
    context: Context,
) {
    private val prefs = context.getSharedPreferences("albums_view", Context.MODE_PRIVATE)

    var sort: AlbumSort
        get() = AlbumSort.entries.firstOrNull { it.name == prefs.getString("sort", null) } ?: AlbumSort.Newest
        set(value) = prefs.edit().putString("sort", value.name).apply()
}
