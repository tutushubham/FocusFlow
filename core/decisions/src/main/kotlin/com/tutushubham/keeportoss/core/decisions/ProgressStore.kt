package com.tutushubham.keeportoss.core.decisions

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

private const val PREFIX = "album:"

/**
 * Decisions per album. Each entry carries the MediaStore version it was made under: after MediaStore rebuilds its
 * database an old id may name another file, so decisions from another version are never returned.
 * Read errors are thrown, never read as "nothing decided"; only a damaged file is replaced by an empty one (see [open]).
 */
class ProgressStore(
    private val store: DataStore<Preferences>,
    /** Where large amounts of saved choices are worked through. */
    val worker: CoroutineContext = EmptyCoroutineContext,
) {
    companion object {
        /** The store on [file]. A damaged file costs the saved choices, not the app. */
        fun open(
            scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
            file: () -> File,
        ) = ProgressStore(
            PreferenceDataStoreFactory.create(
                corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
                scope = scope,
                produceFile = file,
            ),
            Dispatchers.Default,
        )
    }

    suspend fun load(
        albumId: String,
        version: String,
    ): Map<Long, Decision> = withContext(worker) { decode(store.data.first()[key(albumId)], version) }

    /** Starts the album over: nothing about it stays saved, unlike saving no decisions. */
    suspend fun forget(albumId: String) {
        store.edit { it.remove(key(albumId)) }
    }

    suspend fun hasRecord(albumId: String): Boolean = key(albumId) in store.data.first()

    /** Drops what was saved under another MediaStore version, which nothing can read; true if it held choices. */
    suspend fun dropStale(version: String): Boolean {
        var dropped = false
        store.edit { preferences ->
            val stale =
                preferences.asMap().entries.filter {
                    it.key.name.startsWith(PREFIX) && (it.value as? String)?.substringBefore('\n') != version
                }
            stale.forEach { preferences.remove(it.key) }
            // An album that was started over holds no choice: nothing to tell about.
            dropped = stale.any { (it.value as? String)?.substringAfter('\n', "")?.isNotEmpty() == true }
        }
        return dropped
    }

    suspend fun save(
        albumId: String,
        version: String,
        decisions: Map<Long, Decision>,
    ) {
        store.edit { it[key(albumId)] = encode(version, decisions) }
    }

    /**
     * Drops the toss marks on items that are no longer in the album, so one restored from the trash later is not
     * marked again. Only for a caller that can see every photo and video: otherwise missing may mean not selected.
     */
    suspend fun forgetMissing(
        albumId: String,
        version: String,
        present: Set<Long>,
    ) {
        // Read and written in one edit, so a decision saved meanwhile by another screen is never overwritten.
        store.edit { preferences ->
            val stored = decode(preferences[key(albumId)], version)
            val kept = stored.filterNot { it.value == Decision.Toss && it.key !in present }
            if (kept.size != stored.size) preferences[key(albumId)] = encode(version, kept)
        }
    }

    /**
     * Decisions per album id, for the albums list and the review of every album. Some may be of items that have
     * since gone.
     */
    fun all(version: String): Flow<Map<String, Map<Long, Decision>>> =
        store.data
            .map { preferences ->
                preferences
                    .asMap()
                    .entries
                    .filter { it.key.name.startsWith(PREFIX) }
                    .associate { it.key.name.removePrefix(PREFIX) to decode(it.value as? String, version) }
            }.flowOn(worker)

    private fun encode(
        version: String,
        decisions: Map<Long, Decision>,
    ) = version + "\n" + decisions.entries.joinToString(",") { "${it.key}:${it.value.name.first()}" }

    private fun key(albumId: String) = stringPreferencesKey(PREFIX + albumId)

    private fun decode(
        stored: String?,
        version: String,
    ): Map<Long, Decision> {
        if (stored == null || stored.substringBefore('\n') != version) return emptyMap()
        return stored
            .substringAfter('\n')
            .split(',')
            .mapNotNull { entry ->
                val id = entry.substringBefore(':').toLongOrNull()
                val decision =
                    when (entry.substringAfter(':')) {
                        "K" -> Decision.Keep
                        "T" -> Decision.Toss
                        else -> null
                    }
                // A damaged entry is dropped: the item is simply asked about again.
                if (id == null || decision == null) null else id to decision
            }.toMap()
    }
}
