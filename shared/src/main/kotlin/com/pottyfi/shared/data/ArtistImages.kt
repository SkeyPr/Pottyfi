package com.pottyfi.shared.data

import com.pottyfi.shared.subsonic.SharedLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder

/**
 * Artist photographs, because Navidrome has none.
 *
 * Navidrome serves artist art through getCoverArt, but what comes back for this library
 * is a 546-byte placeholder - Last.fm's default star, which it hands out for every
 * artist it has no picture for. A grid of 544 identical stars is worse than no pictures
 * at all.
 *
 * Deezer's public search needs no key and returns a real photo for almost everybody.
 * Only the artist's name is sent, which is the same public metadata already going to
 * Last.fm for similar-artist lookups.
 *
 * Results are cached and never expire. A miss is cached too, as an empty string: an
 * artist Deezer does not know would otherwise be looked up again on every scroll, and
 * the answer is not going to change.
 */
class ArtistImages(
    private val store: KeyValueStore,
    private val http: OkHttpClient,
) {

    private val memory = mutableMapOf<String, String>()
    private val lock = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Cache key. Versioned: answers saved before the exact-name, most-fans matching
     * were never re-checked - the phone still had a 201-fan stranger's face saved as
     * "drake". Bumping the version makes every artist get looked up once more.
     */
    private fun keyOf(name: String) = "$CACHE_VERSION:" + name.trim().lowercase()

    /** Cached answer, or null if this artist has not been looked up yet. */
    fun cached(name: String): String? {
        val key = keyOf(name)
        memory[key]?.let { return it.ifEmpty { null } }
        val stored = store.getString(key) ?: return null
        memory[key] = stored
        return stored.ifEmpty { null }
    }

    /** True once this artist has an answer, successful or not. */
    fun isResolved(name: String): Boolean {
        val key = keyOf(name)
        return memory.containsKey(key) || store.getString(key) != null
    }

    /** Look the artist up, remembering the result either way. */
    suspend fun resolve(name: String): String? {
        val key = keyOf(name)
        if (isResolved(name)) return cached(name)

        // One lookup at a time: the grid asks for a dozen at once as it scrolls, and
        // without this the same artist can be in flight several times over.
        return lock.withLock {
            if (isResolved(name)) return@withLock cached(name)
            val url = fetch(name).orEmpty()
            memory[key] = url
            runCatching { store.putString(key, url) }
                .onSuccess { SharedLog.d(TAG, "saved $key") }
                .onFailure { SharedLog.w(TAG, "couldn't save $key: $it") }
            url.ifEmpty { null }
        }
    }

    private suspend fun fetch(name: String): String? = withContext(Dispatchers.IO) {
        val query = URLEncoder.encode(name.trim(), "UTF-8")
        // Several results, not one. Searching "Drake" returns four artists of that
        // name and the first has 196 fans - some unknown act - while the one everybody
        // means has 24 million and sits second. Taking result [0] put a stranger's
        // face on Drake.
        val request = Request.Builder()
            .url("https://api.deezer.com/search/artist?limit=10&q=$query")
            .build()
        runCatching {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string() ?: return@use null
                val data = json.parseToJsonElement(body)
                    .jsonObject["data"] as? JsonArray ?: return@use null

                var best: JsonObject? = null
                for (element in data) {
                    val candidate = element.jsonObject
                    // Deezer searches fuzzily, and the wrong artist's face is worse
                    // than none, so the name has to match exactly.
                    if (!candidate.str("name").trim().equals(name.trim(), true)) continue
                    if (best == null || candidate.fans() > best.fans()) best = candidate
                }
                // picture_big is 500px, plenty for a grid cell and still small.
                best?.str("picture_big")?.takeIf { it.isNotBlank() }
            }
        }.onFailure { SharedLog.d(TAG, "no image for $name: ${it.message}") }.getOrNull()
    }

    /**
     * org.json tolerated anything; kotlinx.serialization throws.
     *
     * This parses a third party's response, so a missing or wrongly-typed field has to
     * read as "not there" rather than take down an artist lookup.
     */
    private fun JsonObject.str(key: String): String =
        runCatching { this[key]?.jsonPrimitive?.content }.getOrNull().orEmpty()

    private fun JsonObject.fans(): Int =
        runCatching { this["nb_fan"]?.jsonPrimitive?.int }.getOrNull() ?: 0

    private companion object {
        const val TAG = "ArtistImages"
        const val CACHE_VERSION = "v2"
    }
}
