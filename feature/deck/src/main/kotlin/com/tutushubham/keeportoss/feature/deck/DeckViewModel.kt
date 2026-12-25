package com.tutushubham.keeportoss.feature.deck

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tutushubham.keeportoss.core.decisions.Decision
import com.tutushubham.keeportoss.core.decisions.Deck
import com.tutushubham.keeportoss.core.decisions.ProgressStore
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.tutushubham.media.MediaAccess
import io.github.tutushubham.media.MediaItem
import io.github.tutushubham.media.MediaSource
import io.github.tutushubham.prefs.Settings
import io.github.tutushubham.prefs.SettingsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

sealed interface DeckState {
    data object Loading : DeckState

    /** The album or the stored progress could not be read, or a decision could not be saved. */
    data object Failed : DeckState

    data class Open(
        val deck: Deck,
        val items: Map<Long, MediaItem>,
        /** Opened part-way through. */
        val resumed: Boolean,
        /** Items another app removed while this was open. */
        val gone: Int = 0,
        /** The last thing done, for TalkBack. */
        val last: Action? = null,
    ) : DeckState
}

enum class Action { Kept, Tossed, Undone }

@HiltViewModel
class DeckViewModel
    @Inject
    constructor(
        saved: SavedStateHandle,
        private val media: MediaSource,
        private val progress: ProgressStore,
        repository: SettingsRepository,
    ) : ViewModel() {
        private val albumId: String = saved["albumId"] ?: ""
        val title: String = saved["title"] ?: ""

        private val mutable = MutableStateFlow<DeckState>(DeckState.Loading)
        val state: StateFlow<DeckState> = mutable.asStateFlow()

        /** Still until read, so a user who turned haptics off never feels one. */
        val settings: StateFlow<Settings> =
            repository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings(haptics = false))

        private val lock = Mutex()
        private var reading: Job? = null
        private var version = ""

        init {
            load()
        }

        fun load() {
            reading?.cancel()
            mutable.value = DeckState.Loading
            reading =
                viewModelScope.launch {
                    runCatchingRead {
                        // Without access the gallery reads as empty, which would look like a finished album.
                        check(media.access() != MediaAccess.None)
                        version = media.version()
                        var stored = progress.load(albumId, version)
                        media
                            .items(albumId)
                            .catch { mutable.value = DeckState.Failed }
                            .collect { items ->
                                // MediaStore was rebuilt: the ids in hand may name other files now.
                                if (media.version() != version) {
                                    load()
                                } else {
                                    lock.withLock {
                                        // Marks on items that left while the app was away are stale: see forgetMissing.
                                        if (mutable.value !is DeckState.Open && media.access() == MediaAccess.Full) {
                                            val present = items.mapTo(HashSet()) { it.id }
                                            // Tidying only: failing to write it must not replace the deck with an error.
                                            try {
                                                progress.forgetMissing(albumId, version, present)
                                            } catch (_: IOException) {
                                            }
                                            stored = progress.load(albumId, version)
                                        }
                                        show(items, stored)
                                    }
                                }
                            }
                    }
                }
        }

        private fun show(
            items: List<MediaItem>,
            stored: Map<Long, Decision>,
        ) {
            val byId = items.associateBy { it.id }
            val ids = items.map { it.id }
            val open = mutable.value as? DeckState.Open
            mutable.value =
                if (open == null) {
                    val deck = Deck(ids, stored)
                    DeckState.Open(deck, byId, resumed = deck.reviewed > 0 && deck.current != null)
                } else {
                    val gone = open.deck.items.count { it !in byId && it !in open.deck.decisions }
                    open.copy(deck = open.deck.withItems(ids), items = byId, gone = gone)
                }
        }

        fun decide(
            id: Long,
            decision: Decision,
        ) = change(if (decision == Decision.Keep) Action.Kept else Action.Tossed) { deck ->
            // A late second tap for a card that has already left changes nothing.
            if (deck.current == id) deck.decide(decision) else deck
        }

        /** Back on screen: the review may have changed or removed what was decided here. */
        fun refresh() {
            viewModelScope.launch {
                lock.withLock {
                    val open = mutable.value as? DeckState.Open ?: return@withLock
                    runCatchingRead {
                        val stored = progress.load(albumId, version)
                        if (stored != open.deck.decisions) {
                            val history = open.deck.history.filter { it in stored }
                            mutable.value = open.copy(deck = open.deck.copy(decisions = stored, history = history), last = null)
                        }
                    }
                }
            }
        }

        fun undo() = change(Action.Undone) { it.undo() }

        /** Every choice in this album is forgotten, marks included. Removes nothing. */
        fun startOver() = change(null) { Deck(it.items, emptyMap()) }

        /** Saved first, shown second: the next card never appears over an unsaved decision. */
        private fun change(
            action: Action?,
            edit: (Deck) -> Deck,
        ) {
            viewModelScope.launch {
                lock.withLock {
                    val open = mutable.value as? DeckState.Open ?: return@withLock
                    val deck = edit(open.deck)
                    if (deck == open.deck) return@withLock
                    runCatchingRead {
                        progress.save(albumId, version, deck.decisions)
                        mutable.value = open.copy(deck = deck, gone = 0, last = action)
                    }
                    // Stop following the album: rebuilding from what was read at opening would overwrite later saves.
                    if (mutable.value == DeckState.Failed) reading?.cancel()
                }
            }
        }

        private inline fun runCatchingRead(block: () -> Unit) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                mutable.value = DeckState.Failed
            }
        }
    }
