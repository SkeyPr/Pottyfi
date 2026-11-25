package com.pottyfi.app.data.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What has been saved for offline. Kept separate from the cache itself so the UI can
 * show pin state instantly without walking the cache index.
 */
class PinnedStore(context: Context) {

    private val prefs = context.getSharedPreferences("pottyfi_pinned", Context.MODE_PRIVATE)

    private val _songIds = MutableStateFlow(prefs.getStringSet(KEY_SONGS, emptySet())!!.toSet())
    val songIds: StateFlow<Set<String>> = _songIds.asStateFlow()

    private val _collections = MutableStateFlow(prefs.getStringSet(KEY_COLLECTIONS, emptySet())!!.toSet())
    val collections: StateFlow<Set<String>> = _collections.asStateFlow()

    fun addSong(id: String) = mutateSongs { it + id }
    fun removeSong(id: String) = mutateSongs { it - id }
    fun addCollection(key: String) = mutateCollections { it + key }
    fun removeCollection(key: String) = mutateCollections { it - key }

    fun clear() {
        prefs.edit().clear().apply()
        _songIds.value = emptySet()
        _collections.value = emptySet()
    }

    private fun mutateSongs(transform: (Set<String>) -> Set<String>) {
        val updated = transform(_songIds.value)
        prefs.edit().putStringSet(KEY_SONGS, updated).apply()
        _songIds.value = updated
    }

    private fun mutateCollections(transform: (Set<String>) -> Set<String>) {
        val updated = transform(_collections.value)
        prefs.edit().putStringSet(KEY_COLLECTIONS, updated).apply()
        _collections.value = updated
    }

    private companion object {
        const val KEY_SONGS = "pinned_songs"
        const val KEY_COLLECTIONS = "pinned_collections"
    }
}
