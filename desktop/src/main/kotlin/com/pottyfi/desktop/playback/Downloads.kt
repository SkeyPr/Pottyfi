package com.pottyfi.desktop.playback

import com.pottyfi.desktop.DesktopServices
import com.pottyfi.shared.subsonic.SharedLog
import com.pottyfi.shared.subsonic.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/**
 * Songs kept on this machine, so they play with the server off.
 *
 * Pinned, not cached: the phone distinguishes a rolling play cache that gets evicted
 * from downloads you asked for and that never do. Only the second kind exists here -
 * the desktop has a wire to the Pi and no data cap, so a background cache would buy
 * nothing except disk.
 *
 * Files are named by song id, never by the stream URL: that URL carries a one-time
 * auth salt and whichever host answered, so the same track has endless URLs. This is
 * the same mistake the artwork cache made before it was keyed properly.
 */
class Downloads(private val http: OkHttpClient, root: File) {

    private val dir = File(root, "downloads").apply { mkdirs() }

    private val _pinned = MutableStateFlow(readExisting())
    /** Song ids held on disk. */
    val pinned: StateFlow<Set<String>> = _pinned.asStateFlow()

    private val _working = MutableStateFlow<Set<String>>(emptySet())
    val working: StateFlow<Set<String>> = _working.asStateFlow()

    fun isPinned(songId: String): Boolean = songId in _pinned.value

    /** A local file to play instead of streaming, or null if this one is not held. */
    fun fileFor(songId: String): File? = fileOf(songId).takeIf { it.isFile && it.length() > 0 }

    suspend fun pin(songs: List<Song>) {
        for (song in songs) {
            if (isPinned(song.id) || song.id in _working.value) continue
            _working.update { it + song.id }
            runCatching { download(song) }
                .onFailure { SharedLog.w(TAG, "couldn't download ${song.title}: ${it.message}") }
            _working.update { it - song.id }
            writeIndex()
        }
    }

    fun unpin(songs: List<Song>) {
        songs.forEach { song ->
            runCatching { fileOf(song.id).delete() }
            _pinned.update { it - song.id }
        }
        writeIndex()
    }

    fun unpinAll() {
        runCatching { dir.listFiles()?.forEach { it.delete() } }
        _pinned.value = emptySet()
        writeIndex()
    }

    fun bytesOnDisk(): Long =
        runCatching { dir.listFiles()?.sumOf { it.length() } ?: 0L }.getOrDefault(0L)

    private suspend fun download(song: Song) = withContext(Dispatchers.IO) {
        val url = DesktopServices.repository.streamUrl(song.id).getOrElse { return@withContext }
        val target = fileOf(song.id)
        // Written beside the real name and moved into place, so an interrupted
        // download can never be mistaken for a complete one.
        val temp = File(dir, "${target.name}.part")

        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) return@withContext
            val body = response.body ?: return@withContext
            temp.outputStream().use { out -> body.byteStream().copyTo(out) }
        }
        if (temp.length() <= 0) {
            temp.delete()
            return@withContext
        }
        target.delete()
        if (temp.renameTo(target)) _pinned.update { it + song.id } else temp.delete()
    }

    /**
     * Song ids are Navidrome's, not filenames, so they are hashed rather than trusted
     * to be path-safe.
     */
    private fun fileOf(songId: String): File {
        val digest = MessageDigest.getInstance("SHA-1").digest(songId.toByteArray())
        return File(dir, digest.joinToString("") { "%02x".format(it) })
    }

    /**
     * What is already on disk.
     *
     * The id cannot be recovered from the hashed filename, so a sidecar index maps
     * them back. Rebuilt on every change rather than trusted: the directory is the
     * truth, the index only names what is in it.
     */
    private fun readExisting(): Set<String> {
        val index = File(dir, INDEX)
        if (!index.isFile) return emptySet()
        val held = dir.listFiles()?.map { it.name }?.toSet().orEmpty()
        return runCatching {
            index.readLines()
                .mapNotNull { line -> line.split('\t').takeIf { it.size == 2 } }
                .filter { (hash, _) -> hash in held }
                .map { (_, id) -> id }
                .toSet()
        }.getOrDefault(emptySet())
    }

    /** Kept in step by the operations above; the directory stays the truth. */
    private fun writeIndex() {
        runCatching {
            File(dir, INDEX).writeText(
                _pinned.value.joinToString("\n") { id ->
                    val digest = MessageDigest.getInstance("SHA-1").digest(id.toByteArray())
                    digest.joinToString("") { "%02x".format(it) } + "\t" + id
                }
            )
        }.onFailure { SharedLog.w(TAG, "couldn't write download index: ${it.message}") }
    }

    private companion object {
        const val TAG = "Downloads"
        const val INDEX = "index.tsv"
    }
}
