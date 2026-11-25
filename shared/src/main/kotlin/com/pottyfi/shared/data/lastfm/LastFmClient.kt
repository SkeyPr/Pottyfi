package com.pottyfi.shared.data.lastfm

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.pottyfi.shared.Secrets
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

@Serializable
data class SimilarArtist(val name: String = "")

@Serializable
data class SimilarTrack(
    val name: String = "",
    val artist: SimilarArtist = SimilarArtist(),
    @SerialName("match") val match: Double? = null,
)

@Serializable
data class SimilarTracks(
    @SerialName("track") val tracks: List<SimilarTrack> = emptyList(),
)

@Serializable
data class SimilarResponse(
    @SerialName("similartracks") val similarTracks: SimilarTracks? = null,
    val message: String? = null,
    val error: Int? = null,
)

@Serializable
data class SimilarArtists(
    @SerialName("artist") val artists: List<SimilarArtist> = emptyList(),
)

@Serializable
data class ArtistResponse(
    @SerialName("similarartists") val similarArtists: SimilarArtists? = null,
    val message: String? = null,
    val error: Int? = null,
)

private interface LastFmService {
    @GET("2.0/")
    suspend fun similar(
        @Query("method") method: String = "track.getsimilar",
        @Query("artist") artist: String,
        @Query("track") track: String,
        @Query("api_key") apiKey: String,
        @Query("format") format: String = "json",
        @Query("limit") limit: Int = 40,
        @Query("autocorrect") autocorrect: Int = 1,
    ): SimilarResponse

    @GET("2.0/")
    suspend fun similarArtists(
        @Query("method") method: String = "artist.getsimilar",
        @Query("artist") artist: String,
        @Query("api_key") apiKey: String,
        @Query("format") format: String = "json",
        @Query("limit") limit: Int = 40,
        @Query("autocorrect") autocorrect: Int = 1,
    ): ArtistResponse
}

/**
 * Last.fm is only used for "songs like this one". Spotify's own recommendations API was
 * closed to new clients in Nov 2024, so this is the remaining option.
 */
class LastFmClient(okHttpClient: OkHttpClient) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val service: LastFmService = Retrofit.Builder()
        .baseUrl(BASE_URL)
        .client(
            okHttpClient.newBuilder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()
        )
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(LastFmService::class.java)

    val hasKey: Boolean get() = Secrets.lastFmApiKey.isNotBlank()

    suspend fun similarTracks(artist: String, title: String, limit: Int = 40): Result<List<SimilarTrack>> {
        if (!hasKey) {
            return Result.failure(IllegalStateException("No Last.fm API key in this build."))
        }
        return try {
            val response = service.similar(
                artist = artist,
                track = title,
                apiKey = Secrets.lastFmApiKey,
                limit = limit,
            )
            response.message?.let { return Result.failure(IllegalStateException("Last.fm: $it")) }
            Result.success(response.similarTracks?.tracks.orEmpty().filter { it.name.isNotBlank() })
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Artists in the seed's neighbourhood. Needed for "play a Drake radio", where there is
     * no seed track to hang track.getsimilar off.
     */
    suspend fun similarArtists(artist: String, limit: Int = 40): Result<List<String>> {
        if (!hasKey) {
            return Result.failure(IllegalStateException("No Last.fm API key in this build."))
        }
        return try {
            val response = service.similarArtists(
                artist = artist,
                apiKey = Secrets.lastFmApiKey,
                limit = limit,
            )
            response.message?.let { return Result.failure(IllegalStateException("Last.fm: $it")) }
            Result.success(
                response.similarArtists?.artists.orEmpty().map { it.name }.filter { it.isNotBlank() }
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private companion object {
        const val BASE_URL = "http://ws.audioscrobbler.com/"
    }
}
