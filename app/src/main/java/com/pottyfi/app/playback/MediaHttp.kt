package com.pottyfi.app.playback

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.io.IOException

/**
 * Stops the player caching a server error as if it were audio.
 *
 * Subsonic reports a failed stream as **HTTP 200** with a JSON error body rather than an
 * error status. ExoPlayer caches any successful response, and [MediaCache.KEY_FACTORY]
 * keys cache entries on the song id, so when the music drive was unmounted on 4 Nov the
 * player wrote 332 bytes of
 *
 *     {"subsonic-response":{"status":"failed", ... "error":{"code":0,"message":
 *      "Internal Server Error: open /opt/navidrome/music/Downloads/Travis Scott -
 *      Antidote.m4a: no such file or directory"}}}
 *
 * into the cache under each song's id. Cache entries do not expire, so twelve tracks
 * stayed unplayable long after the drive came back: the player served that JSON from
 * disk and never asked the server again. The symptom was an
 * `UnrecognizedInputFormatException` naming every extractor it had tried, which points
 * at the audio file and says nothing about the real cause.
 *
 * Turning the lie into a real failure fixes both halves. A thrown [IOException] makes
 * `OkHttpDataSource` fail during `open()`, so `CacheDataSource` writes nothing, and the
 * message that surfaces names the actual problem instead of blaming the file.
 *
 * This is applied only to the media data sources. The same OkHttp client serves the
 * Subsonic API, where a JSON body is exactly what is expected, so it must never be
 * installed on that client globally.
 */
object MediaHttp {

    /**
     * Content types that cannot be audio. Matched as a prefix because servers append
     * charset parameters, and deliberately a deny-list: Navidrome serves audio under
     * the `audio` type today, but a passthrough of some formats can arrive as
     * `application/octet-stream`, which an allow-list would wrongly reject.
     *
     * Note for anyone editing this: Kotlin nests block comments, so writing the type as
     * `audio` followed by a slash and a star here would open a comment and break the
     * file. That is not a hypothetical.
     */
    private val NOT_AUDIO = Regex("^(application/(json|xml)|text/)", RegexOption.IGNORE_CASE)

    private val guard = Interceptor { chain ->
        val response = chain.proceed(chain.request())
        val type = response.header("Content-Type").orEmpty()
        if (response.isSuccessful && NOT_AUDIO.containsMatchIn(type)) {
            // peekBody leaves the body intact, though nothing downstream will read it.
            // The detail is worth carrying: it is the server's own explanation, and it
            // is the line that would otherwise be silently cached as a song.
            val detail = try {
                response.peekBody(PEEK_BYTES).string().trim()
            } catch (_: IOException) {
                ""
            }
            response.close()
            throw IOException(
                "Expected audio but the server sent $type" +
                    if (detail.isEmpty()) "" else ": ${detail.take(DETAIL_CHARS)}"
            )
        }
        response
    }

    /** The same client, plus the guard. Use for playback and offline downloads only. */
    fun guarded(client: OkHttpClient): OkHttpClient =
        client.newBuilder().addInterceptor(guard).build()

    private const val PEEK_BYTES = 512L
    private const val DETAIL_CHARS = 240
}
