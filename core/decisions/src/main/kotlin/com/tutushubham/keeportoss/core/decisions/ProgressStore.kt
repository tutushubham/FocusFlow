package com.tutushubham.keeportoss.core.decisions

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private const val PREFIX = "album:"

/**
 * Decisions per album. Each entry carries the MediaStore version it was made under: after MediaStore rebuilds its
 * database an old id may name another file, so decisions from another version are never returned.
 * Read errors are thrown, never read as "nothing decided".
 */
class ProgressStore(
    private val store: DataStore<Preferences>,
) {
    suspend fun load(
        albumId: String,
        version: String,
    ): Map<Long, Decision> = decode(store.data.first()[key(albumId)], version)

    suspend fun save(
        albumId: String,
        version: String,
        decisions: Map<Long, Decision>,
    ) {
        store.edit { preferences ->
            val body = decisions.entries.joinToString(",") { "${it.key}:${it.value.name.first()}" }
            preferences[key(albumId)] = "$version\n$body"
        }
    }

    suspend fun clear(albumId: String) {
        store.edit { it.remove(key(albumId)) }
    }

    /** Decided item ids per album id, for the albums list. Some may be of items that have since gone. */
    fun decided(version: String): Flow<Map<String, Set<Long>>> =
        store.data.map { preferences ->
            preferences
                .asMap()
                .entries
                .filter { it.key.name.startsWith(PREFIX) }
                .associate { it.key.name.removePrefix(PREFIX) to decode(it.value as? String, version).keys }
        }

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
