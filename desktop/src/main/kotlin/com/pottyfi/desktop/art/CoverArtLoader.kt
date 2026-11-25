package com.pottyfi.desktop.art

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.pottyfi.shared.subsonic.SharedLog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jetbrains.skia.Image
import java.io.File
import java.net.URI
import java.security.MessageDigest

/**
 * Artwork, cached so it is fetched once.
 *
 * Hand-rolled rather than Coil, which is Android-only at the version the phone app
 * uses. The whole job is small, but it has one trap that cost the phone app dearly and
 * is repeated here deliberately:
 *
 * **Never key the cache on the URL.** A Subsonic cover URL carries a single-use auth
 * salt and whichever host answered (LAN at home, Tailscale away), so the same picture
 * has infinitely many URLs. Keying on the URL meant every load missed, re-downloaded,
 * and wrote a fresh entry nothing would ask for again - the phone's disk cache reached
 * 31,000 entries for a library of a few hundred covers, thrashing against its own size
 * limit while every cold start began empty. The cover-art id and the requested size are
 * what identify an image, so that is the key.
 */
class CoverArtLoader(
    private val http: OkHttpClient,
    cacheRoot: File,
) {

    private val dir = File(cacheRoot, "artwork").apply { mkdirs() }

    /**
     * Completed and in-flight loads share one map, so it is both the memory cache and
     * the dedup table: the grid asks for the same cover from several cells at once and
     * only the first starts a download.
     */
    private val inMemory = LinkedHashMap<String, CompletableDeferred<ImageBitmap?>>()

    /**
     * Downloads run here, not in the caller's coroutine.
     *
     * They used to run inline, which quietly coupled every waiter to whichever cell
     * happened to ask first: that cell scrolling out of the grid cancelled the shared
     * fetch, and every other cell waiting on the same cover got null. The first launch
     * logged 25 of these. Owning the work means a caller giving up cancels only its own
     * await.
     */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        trimDisk()
    }

    /**
     * The bitmap for [url], from memory, then disk, then the network.
     *
     * Returns null for anything that cannot be decoded, which the caller draws as a
     * placeholder. Cancelling the caller abandons only its own wait - the download
     * carries on for whoever else asked.
     */
    suspend fun load(url: String?): ImageBitmap? {
        // Music-server covers get the salt-free key; anything else (Deezer artist
        // photos) is keyed by a hash of its URL, which for them is already stable.
        // This used to `return null` for every non-server URL, so artist photos were
        // found, then silently never drawn.
        val key = stableKey(url) ?: otherImageKey(url) ?: return null

        val deferred = synchronized(inMemory) {
            inMemory[key] ?: CompletableDeferred<ImageBitmap?>().also { fresh ->
                inMemory[key] = fresh
                // Oldest-out once the map is full. Covers are ~200KB decoded, so this
                // is the real memory ceiling of the screen.
                while (inMemory.size > MAX_IN_MEMORY) {
                    val oldest = inMemory.keys.first()
                    if (oldest == key) break
                    inMemory.remove(oldest)
                }
                scope.launch {
                    val bitmap = runCatching { fetch(key, url!!) }.getOrElse { error ->
                        SharedLog.d(TAG, "load failed for $key: ${error.message}")
                        null
                    }
                    if (bitmap == null) {
                        // Drop it so a later attempt retries rather than inheriting
                        // the failure: a cover that failed is usually the server being
                        // briefly unreachable, unlike a genuinely missing artist photo.
                        synchronized(inMemory) { inMemory.remove(key) }
                    }
                    fresh.complete(bitmap)
                }
            }
        }

        return deferred.await()
    }

    private suspend fun fetch(key: String, url: String): ImageBitmap? = withContext(Dispatchers.IO) {
        val file = File(dir, fileNameFor(key))

        if (file.exists()) {
            decode(file.readBytes())?.let {
                // Touch it so disk trimming treats recently-used art as recent.
                file.setLastModified(System.currentTimeMillis())
                return@withContext it
            }
            // Unreadable bytes from an interrupted write; fall through and refetch.
            file.delete()
        }

        val bytes = http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) return@withContext null
            response.body?.bytes()
        } ?: return@withContext null

        val bitmap = decode(bytes) ?: return@withContext null
        runCatching { file.writeBytes(bytes) }
            .onFailure { SharedLog.d(TAG, "couldn't cache $key: ${it.message}") }
        bitmap
    }

    private fun decode(bytes: ByteArray): ImageBitmap? =
        runCatching { Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()

    /**
     * Keep the cache bounded, oldest first.
     *
     * Run once at startup rather than on every write: the only thing that grows this is
     * browsing, and a session's worth of browsing cannot overshoot far enough to matter.
     */
    private fun trimDisk() {
        runCatching {
            val files = dir.listFiles()?.sortedBy { it.lastModified() } ?: return
            var total = files.sumOf { it.length() }
            if (total <= MAX_DISK_BYTES) return
            for (file in files) {
                if (total <= MAX_DISK_BYTES) break
                total -= file.length()
                file.delete()
            }
        }
    }

    private fun fileNameFor(key: String): String {
        // The key contains the cover-art id verbatim, and Navidrome's ids are safe
        // enough - but hashing means a future id format cannot produce a path.
        val digest = MessageDigest.getInstance("SHA-1").digest(key.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val TAG = "CoverArtLoader"
        const val MAX_IN_MEMORY = 300
        const val MAX_DISK_BYTES = 256L * 1024 * 1024
    }
}

/**
 * The stable identity of a cover-art request, ignoring the parts that change per call.
 *
 * Mirrors `stableCoverKey` in the Android app, for the same reason and with the same
 * key format, so the two clients reason about artwork identically.
 */
/** Cache key for an image that isn't a music-server cover: a hash of its URL. */
internal fun otherImageKey(url: String?): String? {
    if (url == null || !url.startsWith("http") || url.contains("/rest/")) return null
    val digest = java.security.MessageDigest.getInstance("SHA-1").digest(url.toByteArray())
    return "img-" + digest.joinToString("") { "%02x".format(it) }
}

internal fun stableKey(url: String?): String? {
    if (url == null || !url.contains("/rest/getCoverArt")) return null
    val query = runCatching { URI(url).rawQuery }.getOrNull() ?: return null
    var id: String? = null
    var size = ""
    for (pair in query.split("&")) {
        val name = pair.substringBefore('=')
        val value = pair.substringAfter('=', "")
        when (name) {
            "id" -> id = value
            "size" -> size = value
        }
    }
    return id?.let { "coverArt-$it-$size" }
}
