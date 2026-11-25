package com.pottyfi.shared.data

import com.pottyfi.shared.subsonic.SharedLog
import com.pottyfi.shared.subsonic.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class PlayedSong(
    val song: Song,
    val playedAt: Long,
    val playCount: Int = 1,
)

/**
 * Only the id and name are kept. Song count and cover art are read from the live playlist
 * list instead, so a stored row can never show a stale count for a playlist the nightly
 * rebuild has since changed.
 */
@Serializable
data class PlayedPlaylist(
    val id: String,
    val name: String,
    val playedAt: Long,
    /**
     * How many times it has been played. Defaults to 1 so rows written before this
     * field existed decode as "played once" rather than "never played".
     */
    val playCount: Int = 1,
)

/**
 * The app's own play history.
 *
 * Navidrome only counts a play when a client *scrobbles* one, so before this existed the
 * server's "recently played" reflected the web UI alone — everything listened to on the
 * phone was invisible. The player now scrobbles, but the
 * local copy is still what the app reads: it is instant, survives the Pi being offline,
 * and keeps song-level ordering that Subsonic only exposes per album.
 */
class RecentPlaysStore(private val prefs: KeyValueStore) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _recent = MutableStateFlow(read())
    val recent: StateFlow<List<PlayedSong>> = _recent.asStateFlow()

    private val _recentPlaylists = MutableStateFlow(readPlaylists())
    val recentPlaylists: StateFlow<List<PlayedPlaylist>> = _recentPlaylists.asStateFlow()

    /**
     * Called wherever a whole playlist is handed to the player — the agent's play_playlist
     * and the play/shuffle buttons on a playlist screen. Playing one again moves it to the
     * front rather than adding a second row.
     */
    fun recordPlaylist(id: String, name: String, atMillis: Long = System.currentTimeMillis()) {
        // Carry the previous count forward rather than restarting at 1, so the library
        // can order playlists by how much they actually get played.
        val previous = _recentPlaylists.value.firstOrNull { it.id == id }?.playCount ?: 0
        val updated = buildList {
            add(PlayedPlaylist(id = id, name = name, playedAt = atMillis, playCount = previous + 1))
            addAll(_recentPlaylists.value.filter { it.id != id })
        }.take(MAX_PLAYLISTS)

        _recentPlaylists.value = updated
        runCatching {
            prefs.putString(KEY_RECENT_PLAYLISTS, json.encodeToString(PlaylistSerializer, updated))
        }.onFailure { SharedLog.w(TAG, "Couldn't save playlist history: ${it.message}") }
    }

    private fun readPlaylists(): List<PlayedPlaylist> {
        val encoded = prefs.getString(KEY_RECENT_PLAYLISTS) ?: return emptyList()
        return runCatching { json.decodeFromString(PlaylistSerializer, encoded) }.getOrElse {
            SharedLog.w(TAG, "Couldn't read playlist history: ${it.message}")
            emptyList()
        }
    }

    /**
     * Records one play, newest first. A repeat of something already in the list moves it
     * to the top and bumps its count rather than adding a second row, so the history
     * reads as "what I have been listening to" instead of a raw event log.
     */
    fun record(song: Song, atMillis: Long = System.currentTimeMillis()) {
        val current = _recent.value
        val previous = current.firstOrNull { it.song.id == song.id }
        val updated = buildList(MAX_ENTRIES) {
            add(
                PlayedSong(
                    song = song,
                    playedAt = atMillis,
                    playCount = (previous?.playCount ?: 0) + 1,
                )
            )
            addAll(current.filter { it.song.id != song.id })
        }.take(MAX_ENTRIES)

        _recent.value = updated
        write(updated)
    }

    fun clear() {
        _recent.value = emptyList()
        _recentPlaylists.value = emptyList()
        prefs.remove(KEY_RECENT)
        prefs.remove(KEY_RECENT_PLAYLISTS)
    }

    private fun read(): List<PlayedSong> {
        val encoded = prefs.getString(KEY_RECENT) ?: return emptyList()
        return runCatching { json.decodeFromString(ListSerializer, encoded) }.getOrElse {
            SharedLog.w(TAG, "Couldn't read play history: ${it.message}")
            emptyList()
        }
    }

    private fun write(entries: List<PlayedSong>) {
        runCatching {
            prefs.putString(KEY_RECENT, json.encodeToString(ListSerializer, entries))
        }.onFailure { SharedLog.w(TAG, "Couldn't save play history: ${it.message}") }
    }

    private companion object {
        val ListSerializer = kotlinx.serialization.builtins.ListSerializer(PlayedSong.serializer())
        val PlaylistSerializer =
            kotlinx.serialization.builtins.ListSerializer(PlayedPlaylist.serializer())
        const val KEY_RECENT = "recent_plays"
        const val KEY_RECENT_PLAYLISTS = "recent_playlists"
        const val MAX_ENTRIES = 120
        const val MAX_PLAYLISTS = 20
        const val TAG = "RecentPlaysStore"
    }
}
