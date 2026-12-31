package com.tutushubham.keeportoss.feature.review

import android.app.PendingIntent
import android.net.Uri
import android.provider.MediaStore
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tutushubham.keeportoss.core.decisions.Decision
import com.tutushubham.keeportoss.core.decisions.ProgressStore
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.tutushubham.media.MAX_ITEMS_PER_REQUEST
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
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
    /** The album the mark is saved under. */
    val albumId: String = "",
    val albumName: String? = null,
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
    /** Moved to the trash and not yet brought back. */
    val restorable: List<Uri> = emptyList(),
    val restored: Int = 0,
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
        /** Every album's marks, shown album by album. */
        val allAlbums: Boolean = false,
    ) : ReviewState {
        val ticked: List<MediaItem> get() = cells.filter { it.ticked }.map { it.item }
    }
}

/** One album's marks, or with no albumId every album that has any. */
@HiltViewModel
class ReviewViewModel
    @Inject
    constructor(
        private val saved: SavedStateHandle,
        private val media: MediaSource,
        private val progress: ProgressStore,
        private val safety: Safety,
        private val remover: MediaRemover,
    ) : ViewModel() {
        /** Null for every album. "" is an album too: the items in no folder. */
        private val only: String? = saved["albumId"]

        private val mutable = MutableStateFlow<ReviewState>(ReviewState.Loading)
        val state: StateFlow<ReviewState> = mutable.asStateFlow()

        private val lock = Mutex()
        private var reading: Job? = null
        private var version = ""

        /** By album id, as saved. */
        private var decisions = emptyMap<String, Map<Long, Decision>>()
        private var items = emptyMap<String, List<MediaItem>>()
        private var names = emptyMap<String, String?>()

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
            items = emptyMap()
            reading =
                viewModelScope.launch {
                    failingSafely {
                        check(media.access() != MediaAccess.None)
                        version = media.version()
                        decisions =
                            if (only != null) {
                                mapOf(only to progress.load(only, version))
                            } else {
                                progress.all(version).first().filterValues { Decision.Toss in it.values }
                            }
                        // In the albums list's own order, newest first; an album no longer listed comes last.
                        val albums = if (only == null) media.albums().first() else emptyList()
                        names = albums.associate { it.id to it.name }
                        val order = albums.map { it.id }
                        val wanted =
                            decisions.keys.sortedBy { id -> order.indexOf(id).takeIf { it >= 0 } ?: order.size }
                        if (wanted.isEmpty()) {
                            mutable.value = ReviewState.Open(emptyList(), allAlbums = true)
                            return@launch
                        }
                        combine(wanted.map { id -> media.items(id).map { id to it } }) { it.toMap() }
                            .catch { mutable.value = ReviewState.Failed }
                            .collect {
                                // MediaStore was rebuilt: the ids in hand may name other files now.
                                if (media.version() != version) load() else lock.withLock { show(it) }
                            }
                    }
                }
        }

        private suspend fun show(newItems: Map<String, List<MediaItem>>) {
            val present = newItems.values.flatten().mapTo(HashSet()) { it.id }
            forgetGone(newItems, waiting = (mutable.value as? ReviewState.Open)?.waiting == true)
            // Read after the save above, not before it: a removal may have been tapped meanwhile.
            val open = mutable.value as? ReviewState.Open
            // While the dialog is up, what disappears is being removed by it; the report covers that.
            val pending = saved.get<LongArray>(PENDING_IDS)?.toHashSet().orEmpty()
            val gone =
                if (open == null || open.waiting) {
                    0
                } else {
                    open.cells.count { it.item.id !in present && it.item.id !in pending }
                }
            items = newItems
            listed =
                listed +
                newItems.flatMap { (albumId, inAlbum) ->
                    inAlbum.map { it.id }.filter { decisions[albumId]?.get(it) == Decision.Toss }
                }
            mutable.value =
                (open ?: ReviewState.Open(emptyList(), allAlbums = only == null))
                    .copy(cells = cells(), gone = (open?.gone ?: 0) + gone)
        }

        /**
         * The process ended behind the system dialog and the answer has reached a new one. The dialog may still have
         * been up while the albums were read, so what was removed is looked up now. Only with access to everything,
         * where missing means gone.
         */
        private suspend fun recover(approved: Boolean) {
            val ids = saved.get<LongArray>(PENDING_IDS) ?: return
            val bytes = saved.get<LongArray>(PENDING_BYTES)
            val folders = saved.get<Array<String>>(PENDING_FOLDERS)
            val folderOf = saved.get<IntArray>(PENDING_FOLDER_OF)
            val kind = saved.get<String>(PENDING_KIND)?.let(RemovalKind::valueOf)
            if (bytes == null || folders == null || folderOf == null || kind == null) return forgetPending()
            state.first { it != ReviewState.Loading }
            lock.withLock {
                failingSafely {
                    // The answer is for the last dialog: a long removal may already have had others allowed.
                    val check = approved || ids.size > MAX_ITEMS_PER_REQUEST
                    if (check && media.access() != MediaAccess.Full) return@withLock forgetPending()
                    val present =
                        decisions.keys
                            .flatMap { media.items(it).first() }
                            .mapTo(HashSet()) { it.id }
                    val uris = ids.indices.map { "${folders[folderOf[it]]}/${ids[it]}".toUri() }
                    val (gone, here) = ids.indices.partition { check && ids[it] !in present }
                    // A card can be taken out meanwhile: missing from one is not proof of removal.
                    val (removed, unknown) = gone.partition { MediaStore.getVolumeName(uris[it]) in PHONE_VOLUMES }
                    forgetPending()
                    drop(gone.mapTo(HashSet()) { ids[it] })
                    val report =
                        Report(
                            kind = kind,
                            removed = removed.size,
                            notRemoved = here.size,
                            unknown = unknown.size,
                            alreadyGone = 0,
                            bytes = removed.sumOf { bytes[it] },
                            restorable = if (kind == RemovalKind.Trash) removed.map { uris[it] } else emptyList(),
                        )
                    update { it.copy(cells = cells(), report = report, gone = 0) }
                }
            }
        }

        /** Takes removed items off the screen and forgets their marks, so one restored later is not still marked. */
        private suspend fun drop(goneIds: Set<Long>) {
            listed = listed - goneIds
            items = items.mapValues { (_, inAlbum) -> inAlbum.filterNot { it.id in goneIds } }
            val changed = decisions.filterValues { marks -> marks.keys.any { it in goneIds } }.keys
            decisions = decisions.mapValues { (_, marks) -> marks - goneIds }
            // A failed save must not hide what was removed: at worst a restored photo is still marked.
            changed.forEach { saveQuietly(it) }
        }

        /**
         * Kept until the answer is in, in case the process ends while the dialog is up. Compact: saved state is
         * small, and a folder's address is shared by its items.
         */
        private fun keepPending(
            chosen: List<MediaItem>,
            kind: RemovalKind,
        ) {
            val folders = chosen.map { it.uri.toString().substringBeforeLast('/') }
            val distinct = folders.distinct()
            val index = distinct.withIndex().associate { it.value to it.index }
            saved[PENDING_IDS] = chosen.map { it.id }.toLongArray()
            saved[PENDING_BYTES] = chosen.map { it.bytes }.toLongArray()
            saved[PENDING_FOLDERS] = distinct.toTypedArray()
            saved[PENDING_FOLDER_OF] = folders.map { index.getValue(it) }.toIntArray()
            saved[PENDING_KIND] = kind.name
        }

        private fun forgetPending() {
            listOf(PENDING_IDS, PENDING_BYTES, PENDING_FOLDERS, PENDING_FOLDER_OF, PENDING_KIND).forEach { saved.remove<Any>(it) }
        }

        /** The system brought back the first [count] items of the report's list. */
        fun restored(count: Int) {
            update { open ->
                val report = open.report ?: return@update open
                open.copy(
                    report =
                        report.copy(
                            restorable = report.restorable.drop(count),
                            restored = report.restored + count,
                        ),
                )
            }
        }

        /**
         * With access to everything, a marked item missing from its album is gone (trashed, deleted or moved), so the
         * mark goes too: one restored later is not marked again, even if the process died during the removal. With a
         * selection, missing may only mean not selected.
         */
        private suspend fun forgetGone(
            newItems: Map<String, List<MediaItem>>,
            waiting: Boolean,
        ) {
            if (waiting || media.access() != MediaAccess.Full) return
            newItems.forEach { (albumId, inAlbum) ->
                val present = inAlbum.mapTo(HashSet()) { it.id }
                val marks = decisions[albumId].orEmpty()
                val stale = marks.filter { it.value == Decision.Toss && it.key !in present }.keys
                if (stale.isNotEmpty()) {
                    decisions = decisions + (albumId to marks - stale)
                    saveQuietly(albumId)
                }
            }
        }

        /** For forgetting gone items: a failed write must neither hide a report nor stop following the album. */
        private suspend fun saveQuietly(albumId: String) {
            try {
                progress.save(albumId, version, decisions[albumId].orEmpty())
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") _: Exception,
            ) {
            }
        }

        /**
         * Album by album, in the order they were asked for. Each album is read on its own, so an item being moved can
         * be in two for a moment: it is listed once.
         */
        private fun cells(): List<Cell> =
            items
                .flatMap { (albumId, inAlbum) ->
                    inAlbum.filter { it.id in listed }.map {
                        Cell(it, decisions[albumId]?.get(it.id) == Decision.Toss, albumId, names[albumId])
                    }
                }.distinctBy { it.item.id }

        /**
         * Puts an item back to keep, or marks it again. The screen changes before anything suspends, so a removal
         * tapped straight afterwards uses the new set; the save follows, so the set survives the process.
         */
        fun toggle(id: Long) {
            val open = mutable.value as? ReviewState.Open ?: return
            val albumId = open.cells.firstOrNull { it.item.id == id }?.albumId ?: return
            if (open.waiting || id !in listed) return
            val marks = decisions[albumId].orEmpty()
            val decision = if (marks[id] == Decision.Toss) Decision.Keep else Decision.Toss
            decisions = decisions + (albumId to marks + (id to decision))
            mutable.value = open.copy(cells = cells(), report = null, gone = 0)
            viewModelScope.launch {
                // Whatever is current by the time it is this save's turn, so a late one never writes an old set.
                lock.withLock { failingSafely { progress.save(albumId, version, decisions[albumId].orEmpty()) } }
            }
        }

        /**
         * Forgets every choice in the albums shown here, keeps and marks alike, so they can be gone through again.
         * Removes nothing. [done] runs once that is saved.
         */
        fun startOver(done: () -> Unit) {
            val open = mutable.value as? ReviewState.Open ?: return
            if (open.waiting) return
            // Inert from here: a tap on the old cells would save the album again.
            mutable.value = open.copy(waiting = true, report = null, gone = 0)
            reading?.cancel()
            viewModelScope.launch {
                lock.withLock {
                    failingSafely {
                        decisions.keys.forEach { progress.forget(it) }
                        decisions = emptyMap()
                        listed = emptySet()
                        mutable.value = ReviewState.Open(emptyList(), allAlbums = only == null)
                        done()
                    }
                }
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
                    keepPending(chosen, kind)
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
                forgetPending()
                update { it.copy(waiting = false, request = null) }
            }
        }

        private suspend fun finish(
            chosen: List<MediaItem>,
            outcome: RemovalOutcome,
        ) {
            val gone = (outcome.removed + outcome.missing).toSet()
            val goneIds = chosen.filter { it.uri in gone }.mapTo(HashSet()) { it.id }
            drop(goneIds)
            val report =
                Report(
                    kind = outcome.kind,
                    removed = outcome.removed.size,
                    notRemoved = outcome.chunks.sumOf { it.notRemoved.size },
                    unknown = outcome.unknown.size,
                    alreadyGone = outcome.missing.size,
                    bytes = outcome.removedBytes,
                    restorable = if (outcome.kind == RemovalKind.Trash) outcome.removed.toList() else emptyList(),
                )
            update { it.copy(cells = cells(), report = report) }
        }

        /** The dialog was launched: it must not be launched again when the screen is rebuilt. */
        fun launched() = update { it.copy(request = null) }

        /** [approved] is true only for RESULT_OK. */
        fun answered(approved: Boolean) {
            val asking = answer
            answer = null
            if (asking != null) {
                asking.complete(approved)
            } else {
                viewModelScope.launch { recover(approved) }
            }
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
            const val PENDING_IDS = "pendingIds"
            const val PENDING_FOLDERS = "pendingFolders"
            const val PENDING_FOLDER_OF = "pendingFolderOf"
            val PHONE_VOLUMES = setOf(MediaStore.VOLUME_EXTERNAL_PRIMARY, MediaStore.VOLUME_EXTERNAL)
            const val PENDING_BYTES = "pendingBytes"
            const val PENDING_KIND = "pendingKind"
        }
    }
