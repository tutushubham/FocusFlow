package com.tutushubham.keeportoss.feature.albums

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tutushubham.keeportoss.core.decisions.Decision
import com.tutushubham.keeportoss.core.decisions.ProgressStore
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.tutushubham.media.Album
import io.github.tutushubham.media.MediaAccess
import io.github.tutushubham.media.MediaSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

data class Marked(
    val count: Int,
    val bytes: Long,
)

sealed interface AlbumsState {
    data object Loading : AlbumsState

    data class Loaded(
        val albums: List<Album>,
        /** Decided items by album id. */
        val reviewed: Map<String, Int> = emptyMap(),
        /** Items marked to toss, by album id; only albums that have any. */
        val marked: Map<String, Marked> = emptyMap(),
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

        private val wasReset = MutableStateFlow(false)

        /** Android rebuilt its media database, so earlier choices could no longer be trusted. */
        val reset: StateFlow<Boolean> = wasReset.asStateFlow()

        fun dismissReset() = wasReset.update { false }

        @OptIn(ExperimentalCoroutinesApi::class)
        val state: StateFlow<AlbumsState> =
            read
                .flatMapLatest { if (it.access == PhotoAccess.None) flowOf(AlbumsState.Loading) else albums() }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AlbumsState.Loading)

        /** A permission change emits nothing from MediaStore, so the albums are read again when the access differs. */
        fun show(access: PhotoAccess) = read.update { it.copy(access = access) }

        /** Retry after a failure, or a new photo selection that left the access the same. */
        fun reload() = read.update { it.copy(attempt = it.attempt + 1) }

        /**
         * Only decisions on items still there count: "All reviewed" must never cover one that was not seen. Every
         * album with decisions is read, listed or not: one whose items were all trashed is no longer listed.
         */
        private suspend fun loaded(
            albums: List<Album>,
            decisions: Map<String, Map<Long, Decision>>,
        ): AlbumsState.Loaded =
            withContext(progress.worker) {
                val reviewed = mutableMapOf<String, Int>()
                val marked = mutableMapOf<String, Marked>()
                decisions.filterValues { it.isNotEmpty() }.forEach { (albumId, decided) ->
                    val items = media.items(albumId).first()
                    val present = items.mapTo(HashSet()) { it.id }
                    if (media.access() == MediaAccess.Full && !present.containsAll(decided.keys)) {
                        // Tidying only: failing to write it must not replace the list with an error.
                        try {
                            progress.forgetMissing(albumId, media.version(), present)
                        } catch (_: IOException) {
                        }
                    }
                    reviewed[albumId] = decided.keys.count { it in present }
                    val tossed = items.filter { decided[it.id] == Decision.Toss }
                    if (tossed.isNotEmpty()) marked[albumId] = Marked(tossed.size, tossed.sumOf { it.bytes })
                }
                AlbumsState.Loaded(albums, reviewed, marked)
            }

        @OptIn(ExperimentalCoroutinesApi::class)
        private fun albums(): Flow<AlbumsState> =
            media
                .albums()
                // The version is read with every list: a MediaStore rebuilt meanwhile makes older decisions void.
                .flatMapLatest { albums ->
                    val version = media.version()
                    // Tidying: failing to write it only means the notice is not shown.
                    try {
                        // Together: a newer list must not cancel this between the drop and the notice.
                        withContext(NonCancellable) { if (progress.dropStale(version)) wasReset.value = true }
                    } catch (_: IOException) {
                    }
                    progress.all(version).mapLatest<_, AlbumsState> { loaded(albums, it) }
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
