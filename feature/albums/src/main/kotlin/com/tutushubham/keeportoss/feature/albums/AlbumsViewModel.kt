package com.tutushubham.keeportoss.feature.albums

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tutushubham.keeportoss.core.decisions.ProgressStore
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.tutushubham.media.Album
import io.github.tutushubham.media.MediaSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

sealed interface AlbumsState {
    data object Loading : AlbumsState

    data class Loaded(
        val albums: List<Album>,
        /** Decided items by album id. */
        val reviewed: Map<String, Int> = emptyMap(),
    ) : AlbumsState

    /** MediaStore did not answer. Not the same as an empty gallery. */
    data object Failed : AlbumsState
}

private data class Read(
    val access: PhotoAccess,
    val attempt: Int,
)

@HiltViewModel
class AlbumsViewModel
    @Inject
    constructor(
        private val media: MediaSource,
        private val progress: ProgressStore,
    ) : ViewModel() {
        private val read = MutableStateFlow(Read(PhotoAccess.None, 0))

        private var failed = false

        @OptIn(ExperimentalCoroutinesApi::class)
        val state: StateFlow<AlbumsState> =
            read
                .flatMapLatest { if (it.access == PhotoAccess.None) flowOf(AlbumsState.Loading) else albums() }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AlbumsState.Loading)

        /** A permission change emits nothing from MediaStore, so the albums are read again when the access differs. */
        fun show(access: PhotoAccess) = read.update { it.copy(access = access) }

        /** Retry after a failure, or a new photo selection that left the access the same. */
        fun reload() = read.update { it.copy(attempt = it.attempt + 1) }

        /** Only decisions on items still there count: "All reviewed" must never cover one that was not seen. */
        private suspend fun reviewed(
            albums: List<Album>,
            decided: Map<String, Set<Long>>,
        ): Map<String, Int> =
            albums
                .filter { !decided[it.id].isNullOrEmpty() }
                .associate { album ->
                    val ids = decided.getValue(album.id)
                    album.id to media.items(album.id).first().count { it.id in ids }
                }

        private fun albums(): Flow<AlbumsState> =
            media
                .albums()
                .combine(flow { emitAll(progress.decided(media.version())) }, ::Pair)
                .mapLatest { (albums, decided) ->
                    AlbumsState.Loaded(albums, reviewed(albums, decided)) as AlbumsState
                }
                // Only after a failure: a re-read over a list keeps the list on screen.
                .onStart {
                    if (failed) emit(AlbumsState.Loading)
                    failed = false
                }.catch {
                    failed = true
                    emit(AlbumsState.Failed)
                }
    }
