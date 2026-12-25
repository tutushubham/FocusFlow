package com.tutushubham.keeportoss.feature.review

import android.app.PendingIntent
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tutushubham.keeportoss.core.decisions.Decision
import com.tutushubham.keeportoss.core.decisions.ProgressStore
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.tutushubham.media.MediaAccess
import io.github.tutushubham.media.MediaItem
import io.github.tutushubham.media.MediaRemover
import io.github.tutushubham.media.MediaSource
import io.github.tutushubham.media.RemovalKind
import io.github.tutushubham.media.RemovalOutcome
import io.github.tutushubham.model.FeatureId
import io.github.tutushubham.safety.Safety
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

data class Cell(
    val item: MediaItem,
    /** Still to be tossed. */
    val ticked: Boolean,
)

/** What a removal really did, as checked afterwards. */
data class Report(
    val kind: RemovalKind,
    val removed: Int,
    val notRemoved: Int,
    /** May or may not be gone. */
    val unknown: Int,
    val alreadyGone: Int,
    val bytes: Long,
)

sealed interface ReviewState {
    data object Loading : ReviewState

    data object Failed : ReviewState

    data class Open(
        val cells: List<Cell>,
        /** Marked items another app removed while this was open. */
        val gone: Int = 0,
        /** The system dialog is being asked: nothing on screen responds. */
        val waiting: Boolean = false,
        /** A system dialog to launch, once. */
        val request: PendingIntent? = null,
        val report: Report? = null,
    ) : ReviewState {
        val ticked: List<MediaItem> get() = cells.filter { it.ticked }.map { it.item }
    }
}

@HiltViewModel
class ReviewViewModel
    @Inject
    constructor(
        saved: SavedStateHandle,
        private val media: MediaSource,
        private val progress: ProgressStore,
        private val safety: Safety,
        private val remover: MediaRemover,
    ) : ViewModel() {
        private val albumId: String = saved["albumId"] ?: ""

        private val mutable = MutableStateFlow<ReviewState>(ReviewState.Loading)
        val state: StateFlow<ReviewState> = mutable.asStateFlow()

        private val lock = Mutex()
        private var reading: Job? = null
        private var version = ""
        private var decisions = emptyMap<Long, Decision>()
        private var items = emptyList<MediaItem>()

        /** Marked when this screen first saw them: a cell put back to keep stays, so it can be ticked again. */
        private var listed = emptySet<Long>()
        private var answer: CompletableDeferred<Boolean>? = null

        init {
            load()
        }

        fun load() {
            reading?.cancel()
            mutable.value = ReviewState.Loading
            listed = emptySet()
            reading =
                viewModelScope.launch {
                    failingSafely {
                        check(media.access() != MediaAccess.None)
                        version = media.version()
                        decisions = progress.load(albumId, version)
                        media
                            .items(albumId)
                            .catch { mutable.value = ReviewState.Failed }
                            .collect {
                                // MediaStore was rebuilt: the ids in hand may name other files now.
                                if (media.version() != version) load() else lock.withLock { show(it) }
                            }
                    }
                }
        }

        private suspend fun show(newItems: List<MediaItem>) {
            val present = newItems.mapTo(HashSet()) { it.id }
            forgetGone(present, waiting = (mutable.value as? ReviewState.Open)?.waiting == true)
            // Read after the save above, not before it: a removal may have been tapped meanwhile.
            val open = mutable.value as? ReviewState.Open
            // While the dialog is up, what disappears is being removed by it; the report covers that.
            val gone = if (open == null || open.waiting) 0 else open.cells.count { it.item.id !in present }
            items = newItems
            listed = listed + newItems.map { it.id }.filter { decisions[it] == Decision.Toss }
            mutable.value = (open ?: ReviewState.Open(emptyList())).copy(cells = cells(), gone = (open?.gone ?: 0) + gone)
        }

        /**
         * With access to everything, a marked item missing from its album is gone (trashed, deleted or moved), so the
         * mark goes too: one restored later is not marked again, even if the process died during the removal. With a
         * selection, missing may only mean not selected.
         */
        private suspend fun forgetGone(
            present: Set<Long>,
            waiting: Boolean,
        ) {
            if (waiting || media.access() != MediaAccess.Full) return
            val stale = decisions.filter { it.value == Decision.Toss && it.key !in present }.keys
            if (stale.isEmpty()) return
            decisions = decisions - stale
            saveQuietly()
        }

        /** For forgetting gone items: a failed write must neither hide a report nor stop following the album. */
        private suspend fun saveQuietly() {
            try {
                progress.save(albumId, version, decisions)
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") _: Exception,
            ) {
            }
        }

        private fun cells(): List<Cell> = items.filter { it.id in listed }.map { Cell(it, decisions[it.id] == Decision.Toss) }

        /**
         * Puts an item back to keep, or marks it again. The screen changes before anything suspends, so a removal
         * tapped straight afterwards uses the new set; the save follows, so the set survives the process.
         */
        fun toggle(id: Long) {
            val open = mutable.value as? ReviewState.Open ?: return
            if (open.waiting || id !in listed) return
            decisions = decisions + (id to if (decisions[id] == Decision.Toss) Decision.Keep else Decision.Toss)
            mutable.value = open.copy(cells = cells(), report = null, gone = 0)
            viewModelScope.launch {
                // Whatever is current by the time it is this save's turn, so a late one never writes an old set.
                lock.withLock { failingSafely { progress.save(albumId, version, decisions) } }
            }
        }

        /** The user's confirming tap. A second one while the first is running does nothing. */
        fun remove(kind: RemovalKind) {
            val open = mutable.value as? ReviewState.Open ?: return
            val chosen = open.ticked
            if (open.waiting || chosen.isEmpty()) return
            mutable.value = open.copy(waiting = true, report = null, gone = 0)
            viewModelScope.launch {
                failingSafely {
                    // MediaStore was rebuilt: these ids may name other files now.
                    if (media.version() != version) {
                        load()
                        return@launch
                    }
                    // Null when nothing was asked: the screen is only unlocked again.
                    val confirmation = safety.preview(FEATURE, chosen.map { it.uri.toString() }).confirm()
                    val outcome =
                        confirmation?.let {
                            remover.remove(safety, it, kind) { request ->
                                val result = CompletableDeferred<Boolean>()
                                answer = result
                                update { open -> open.copy(request = request) }
                                result.await()
                            }
                        }
                    if (outcome != null) lock.withLock { finish(chosen, outcome) }
                }
                update { it.copy(waiting = false, request = null) }
            }
        }

        private suspend fun finish(
            chosen: List<MediaItem>,
            outcome: RemovalOutcome,
        ) {
            val gone = (outcome.removed + outcome.missing).toSet()
            val goneIds = chosen.filter { it.uri in gone }.mapTo(HashSet()) { it.id }
            listed = listed - goneIds
            items = items.filterNot { it.id in goneIds }
            // Forgotten, so a photo restored from the trash is not still marked.
            decisions = decisions - goneIds
            val report =
                Report(
                    kind = outcome.kind,
                    removed = outcome.removed.size,
                    notRemoved = outcome.chunks.sumOf { it.notRemoved.size },
                    unknown = outcome.unknown.size,
                    alreadyGone = outcome.missing.size,
                    bytes = outcome.removedBytes,
                )
            // A failed save must not hide what was removed: at worst a restored photo is still marked.
            saveQuietly()
            update { it.copy(cells = cells(), report = report) }
        }

        /** The dialog was launched: it must not be launched again when the screen is rebuilt. */
        fun launched() = update { it.copy(request = null) }

        /** [approved] is true only for RESULT_OK. */
        fun answered(approved: Boolean) {
            answer?.complete(approved)
            answer = null
        }

        private fun update(change: (ReviewState.Open) -> ReviewState.Open) {
            mutable.update { if (it is ReviewState.Open) change(it) else it }
        }

        private inline fun failingSafely(block: () -> Unit) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                // A report already on screen says what was removed: keep it rather than hide it behind an error.
                if ((mutable.value as? ReviewState.Open)?.report == null) {
                    mutable.value = ReviewState.Failed
                    reading?.cancel()
                }
            }
        }

        private companion object {
            val FEATURE = FeatureId("review")
        }
    }
