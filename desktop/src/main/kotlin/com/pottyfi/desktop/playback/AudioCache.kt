package com.pottyfi.desktop.playback

import com.pottyfi.shared.subsonic.SharedLog
import com.pottyfi.shared.subsonic.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * A rolling cache of everything played, separate from pinned downloads.
 *
 * The old reasoning for not having one - "the desktop has a wire to the Pi" - did not
 * survive the Pi's USB drive dropping out mid-song. With this, anything heard once
 * replays from disk, and the next track in the queue is fetched ahead of time, so a
 * dropout costs at most the song in progress.
 *
 * Least-recently-played files are evicted past [capBytes]. File mtime is the LRU clock:
 * it is touched on every play, so no index is needed and the directory is the truth.
 * Named by hashed song id, never by URL - the URL carries a one-time auth salt.
 */
class AudioCache(
    private val http: OkHttpClient,
    root: File,
    private val capBytes: Long = 4L * 1024 * 1024 * 1024,
) {
    private val dir = File(root, "audio").apply { mkdirs() }
    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    /** A cached copy to play, touched so it counts as recently used. */
    fun fileFor(songId: String): File? =
        fileOf(songId).takeIf { it.isFile && it.length() > 0 }
            ?.also { it.setLastModified(System.currentTimeMillis()) }

    /** Fetch [song] into the cache if it isn't there. Safe to call repeatedly. */
    suspend fun fetch(song: Song, streamUrl: suspend () -> String?) = withContext(Dispatchers.IO) {
        val target = fileOf(song.id)
        if (target.isFile && target.length() > 0) return@withContext
        if (!inFlight.add(song.id)) return@withContext
        val temp = File(dir, "${target.name}.part")
        try {
            val url = streamUrl() ?: return@withContext
            http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return@withContext
                val body = response.body ?: return@withContext
                temp.outputStream().use { out -> body.byteStream().copyTo(out) }
            }
            if (temp.length() > 0 && temp.renameTo(target)) evict() else temp.delete()
        } catch (e: Exception) {
            temp.delete()
            SharedLog.w(TAG, "couldn't cache ${song.title}: ${e.message}")
        } finally {
            inFlight.remove(song.id)
        }
    }

    fun bytesOnDisk(): Long =
        runCatching { dir.listFiles()?.sumOf { it.length() } ?: 0L }.getOrDefault(0L)

    fun clear() {
        runCatching { dir.listFiles()?.forEach { it.delete() } }
    }

    private fun evict() {
        val files = dir.listFiles { f -> f.isFile && !f.name.endsWith(".part") } ?: return
        var total = files.sumOf { it.length() }
        if (total <= capBytes) return
        for (file in files.sortedBy { it.lastModified() }) {
            if (total <= capBytes) break
            val size = file.length()
            if (file.delete()) total -= size
        }
    }

    private fun fileOf(songId: String): File {
        val digest = MessageDigest.getInstance("SHA-1").digest(songId.toByteArray())
        return File(dir, digest.joinToString("") { "%02x".format(it) })
    }

    private companion object {
        const val TAG = "AudioCache"
    }
}
