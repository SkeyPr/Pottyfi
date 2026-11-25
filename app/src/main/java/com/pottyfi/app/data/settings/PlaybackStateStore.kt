package com.pottyfi.app.data.settings

import android.content.Context
import android.util.Log
import com.pottyfi.shared.subsonic.Song
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class SavedQueue(
    val songs: List<Song> = emptyList(),
    val index: Int = 0,
    val positionMs: Long = 0L,
)

/**
 * Remembers what was playing so closing the app doesn't lose your place.
 *
 * The full song rows are stored, not just ids, so restoring needs no server round trip —
 * the queue is on screen instantly even if the Pi is slow or unreachable.
 */
class PlaybackStateStore(context: Context) {

    private val prefs = context.getSharedPreferences("pottyfi_playback", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun save(songs: List<Song>, index: Int, positionMs: Long) {
        if (songs.isEmpty()) {
            clear()
            return
        }
        runCatching {
            val encoded = json.encodeToString(
                SavedQueue.serializer(),
                SavedQueue(songs = songs, index = index.coerceIn(songs.indices), positionMs = positionMs),
            )
            prefs.edit().putString(KEY_QUEUE, encoded).apply()
        }.onFailure { Log.w(TAG, "Couldn't save queue: ${it.message}") }
    }

    fun load(): SavedQueue? {
        val encoded = prefs.getString(KEY_QUEUE, null) ?: return null
        return runCatching { json.decodeFromString(SavedQueue.serializer(), encoded) }
            .getOrNull()
            ?.takeIf { it.songs.isNotEmpty() }
    }

    fun clear() = prefs.edit().remove(KEY_QUEUE).apply()

    private companion object {
        const val KEY_QUEUE = "saved_queue"
        const val TAG = "PlaybackStateStore"
    }
}
