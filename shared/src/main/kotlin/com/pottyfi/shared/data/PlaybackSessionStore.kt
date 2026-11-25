package com.pottyfi.shared.data

import com.pottyfi.shared.subsonic.SharedLog
import com.pottyfi.shared.subsonic.Song
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** What was playing when the app closed: the whole queue, where in it, and how far in. */
@Serializable
data class PlaybackSession(
    val queue: List<Song> = emptyList(),
    val index: Int = -1,
    val positionMs: Long = 0L,
)

/**
 * The queue on disk, so reopening the app picks up the song you were on.
 *
 * Songs are stored whole rather than as ids, so the bar can show the track the moment
 * the window opens, server reachable or not. Written to a temp file and moved into
 * place: the app is often closed mid-write by Windows shutting down.
 */
class PlaybackSessionStore(private val file: File) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(): PlaybackSession? = runCatching {
        if (!file.isFile) return null
        json.decodeFromString(PlaybackSession.serializer(), file.readText())
            .takeIf { it.queue.isNotEmpty() && it.index in it.queue.indices }
    }.onFailure { SharedLog.w(TAG, "couldn't read session: ${it.message}") }.getOrNull()

    @Synchronized
    fun save(session: PlaybackSession) {
        runCatching {
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, "${file.name}.tmp")
            temp.writeText(json.encodeToString(PlaybackSession.serializer(), session))
            if (!temp.renameTo(file)) {
                file.delete()
                temp.renameTo(file)
            }
        }.onFailure { SharedLog.w(TAG, "couldn't write session: ${it.message}") }
    }

    private companion object {
        const val TAG = "PlaybackSession"
    }
}
