package com.pottyfi.shared.data.lyrics

import com.pottyfi.shared.subsonic.SharedLog
import com.pottyfi.shared.subsonic.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Lyrics from LRCLIB, a free, keyless database with time-synced lyrics for most
 * popular songs.
 *
 * Only artist, title, album and length are sent - the same public metadata already
 * going to Last.fm and Deezer. Answers are cached per song id for the session, misses
 * included, so reopening the player or skipping back never asks twice.
 */
class LyricsClient(private val http: OkHttpClient) {

    @Serializable
    private data class Record(
        val trackName: String? = null,
        val artistName: String? = null,
        val duration: Double? = null,
        val instrumental: Boolean = false,
        val plainLyrics: String? = null,
        val syncedLyrics: String? = null,
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val cache = ConcurrentHashMap<String, Lyrics>()

    suspend fun lyricsFor(song: Song): Lyrics {
        cache[song.id]?.let { return it }
        val found = runCatching { fetch(song) }
            .onFailure { SharedLog.d(TAG, "no lyrics for ${song.title}: ${it.message}") }
            // A network failure is not cached: next open may well succeed.
            .getOrElse { return Lyrics.None }
        cache[song.id] = found
        return found
    }

    private suspend fun fetch(song: Song): Lyrics = withContext(Dispatchers.IO) {
        val artist = leadArtist(song.artist)
        val title = cleanTitle(song.title)

        // Exact lookup first: cheap, and right whenever the tags are clean - unless
        // the upload it found is a censored one.
        val exact = exact(artist, title, song.album, song.duration)
        if (exact != null && exact.hasWords() && !exact.censored()) return@withContext exact.toLyrics()

        // Otherwise pool the exact hit with the search results and choose. Only results
        // that are plausibly this recording count: a radio edit and an extended mix share
        // a title, and the length tells them apart.
        val candidates = (listOfNotNull(exact) + search(artist, title))
            .filter { it.hasWords() || it.instrumental }
            .filter { r -> song.duration == null || r.duration == null || abs(r.duration - song.duration) <= 8 }
        val best = candidates.sortedWith(
            // Fewest masks first, then synced before plain. A censored version still
            // beats nothing at all.
            compareBy<Record> { Lyrics.censorScore(it.syncedLyrics ?: it.plainLyrics) }
                .thenByDescending { it.syncedLyrics != null }
        ).firstOrNull()
        best?.toLyrics() ?: Lyrics.None
    }

    private fun exact(artist: String, title: String, album: String?, seconds: Int?): Record? {
        val url = "$BASE/get".toHttpUrl().newBuilder()
            .addQueryParameter("artist_name", artist)
            .addQueryParameter("track_name", title)
            .apply { if (!album.isNullOrBlank()) addQueryParameter("album_name", album) }
            .apply { if (seconds != null) addQueryParameter("duration", seconds.toString()) }
            .build()
        return get(url.toString())?.let { json.decodeFromString(Record.serializer(), it) }
    }

    private fun search(artist: String, title: String): List<Record> {
        val url = "$BASE/search".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist)
            .build()
        val body = get(url.toString()) ?: return emptyList()
        return json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Record.serializer()), body)
    }

    /** Body of a 200, or null for a 404 (LRCLIB's "not found"). Anything else throws. */
    private fun get(url: String): String? {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        http.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful) error("LRCLIB answered ${response.code}")
            return response.body?.string()
        }
    }

    private fun Record.toLyrics() = Lyrics.parse(syncedLyrics, plainLyrics, instrumental)

    private fun Record.hasWords() = !syncedLyrics.isNullOrBlank() || !plainLyrics.isNullOrBlank()

    private fun Record.censored() = Lyrics.looksCensored(syncedLyrics ?: plainLyrics)

    companion object {
        private const val TAG = "LyricsClient"
        private const val BASE = "https://lrclib.net/api"
        /** LRCLIB asks clients to identify themselves; this names the kind of client only. */
        private const val USER_AGENT = "self-hosted-music-client/1.0"

        /** "Drake, 21 Savage" -> "Drake": LRCLIB indexes the lead credit. */
        internal fun leadArtist(credit: String?): String =
            credit.orEmpty().split(",", "&", " feat.", " ft.").first().trim()

        /** Feature credits and remaster notes in the title stop the exact lookup matching. */
        internal fun cleanTitle(title: String): String =
            title.replace(Regex("""\s*[(\[](feat|ft|with|prod|remaster|from)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE), "")
                .trim()
    }
}
