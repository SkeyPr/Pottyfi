package com.pottyfi.shared.subsonic

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import java.io.IOException
import java.util.concurrent.TimeUnit

/** What a failed Subsonic call looks like to the rest of the app. */
sealed class SubsonicFailure(open val message: String) {
    data class NotConfigured(override val message: String = "Server not configured yet") : SubsonicFailure(message)
    data class Unreachable(override val message: String) : SubsonicFailure(message)
    /** status == "failed": the server answered, with a Subsonic error code. */
    data class Api(val code: Int, override val message: String) : SubsonicFailure(message)
    data class Unexpected(override val message: String) : SubsonicFailure(message)
}

class SubsonicException(val failure: SubsonicFailure) : Exception(failure.message)

/**
 * Talks to Navidrome, and picks *which* Navidrome address to talk to.
 *
 * LAN first with a short timeout, Tailscale second — so the app just works at home
 * and away with no user action. The winning host is cached until it fails or the
 * settings change.
 */
class SubsonicClient(
    /** Read fresh on every call: the user can change servers mid-session. */
    private val config: () -> SubsonicConfig,
    private val okHttpClient: OkHttpClient,
) {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    /** Normal calls: the Pi is slow, and during the 05:00 cron it is very slow. */
    private val callClient: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /**
     * Reachability probe.
     *
     * This used to be 3s, which was fine on a LAN and wrong everywhere else: over
     * Tailscale on mobile data the connection is often relayed through a DERP server, and
     * a Pi 3B+ answering through a relay can easily take longer than that. The app then
     * declared the server unreachable while it was merely slow. Probes now run in
     * parallel, so a generous timeout costs nothing in the common case.
     */
    private val probeClient: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val callService = retrofit(callClient)
    private val probeService = retrofit(probeClient)

    private val hostLock = Mutex()

    @Volatile
    private var resolvedBaseUrl: String? = null

    @Volatile
    private var resolvedForSettings: String? = null

    /** The address currently in use, for display. Null until something has connected. */
    fun currentBaseUrlOrNull(): String? = resolvedBaseUrl

    private fun retrofit(client: OkHttpClient): SubsonicService = Retrofit.Builder()
        // Every call supplies an absolute @Url; this base is never actually used.
        .baseUrl("http://localhost/")
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(SubsonicService::class.java)

    /** Forget the cached host, e.g. after the user edits settings or a call fails. */
    suspend fun invalidateHost() = hostLock.withLock {
        resolvedBaseUrl = null
        resolvedForSettings = null
    }

    /**
     * @return the base URL that answered `ping`, or a failure if none did.
     */
    suspend fun resolveBaseUrl(): Result<String> = hostLock.withLock {
        val settings = config()
        if (!settings.isConfigured) {
            return@withLock Result.failure(SubsonicException(SubsonicFailure.NotConfigured()))
        }

        val fingerprint = settings.fingerprint
        resolvedBaseUrl?.let { cached ->
            if (resolvedForSettings == fingerprint) return@withLock Result.success(cached)
        }

        val candidates = settings.candidateBaseUrls

        // All candidates are probed at once, but the result is taken in preference order
        // and returned the moment a winner is known — waiting for every probe to finish
        // meant the LAN address (which black-holes on mobile data rather than refusing)
        // burned its whole timeout on every single lookup, even when Tailscale had
        // already answered in milliseconds.
        //
        // The LAN gets a deliberately short budget: on the home network it answers almost
        // instantly, and anywhere else it is never coming back at all.
        val winner = coroutineScope {
            val probes = candidates.mapIndexed { index, baseUrl ->
                async {
                    val budget = if (index == 0) LAN_PROBE_MS else REMOTE_PROBE_MS
                    baseUrl to (withTimeoutOrNull(budget) { probe(baseUrl, settings) } ?: false)
                }
            }
            var found: String? = null
            for (deferred in probes) {
                val (baseUrl, ok) = deferred.await()
                if (ok) {
                    found = baseUrl
                    break
                }
            }
            // Whoever is still in flight is no longer interesting.
            probes.forEach { it.cancel() }
            found
        }

        if (winner != null) {
            resolvedBaseUrl = winner
            resolvedForSettings = fingerprint
            SharedLog.i(TAG, "Using $winner")
            return@withLock Result.success(winner)
        }
        val attempted = candidates
        Result.failure(
            SubsonicException(
                SubsonicFailure.Unreachable(
                    "No server answered. Tried: ${attempted.joinToString()}"
                )
            )
        )
    }

    private suspend fun probe(baseUrl: String, settings: SubsonicConfig): Boolean = try {
        val url = buildUrl(baseUrl, "ping", emptyList(), settings)
        val response = probeService.get(url).response
        // A wrong password still proves the host is reachable — that is a credentials
        // problem, not a routing one, and switching hosts would not help.
        response.isOk || response.error != null
    } catch (e: Exception) {
        SharedLog.d(TAG, "Probe failed for $baseUrl: ${e.message}")
        false
    }

    /**
     * Run a Subsonic endpoint. Params are a list of pairs so repeated keys
     * (songId, songIndexToRemove) survive.
     */
    suspend fun call(
        endpoint: String,
        params: List<Pair<String, String>> = emptyList(),
    ): Result<SubsonicResponse> = withContext(Dispatchers.IO) {
        val settings = config()
        val baseUrl = resolveBaseUrl().getOrElse { return@withContext Result.failure(it) }

        try {
            val url = buildUrl(baseUrl, endpoint, params, settings)
            val response = callService.get(url).response
            if (response.isOk) {
                Result.success(response)
            } else {
                val error = response.error
                Result.failure(
                    SubsonicException(
                        SubsonicFailure.Api(
                            code = error?.code ?: -1,
                            message = error?.message ?: "Server returned status=failed",
                        )
                    )
                )
            }
        } catch (e: IOException) {
            // The cached host just stopped answering — force a re-probe next time so
            // walking out of the house switches to Tailscale on its own.
            invalidateHost()
            Result.failure(SubsonicException(SubsonicFailure.Unreachable(e.message ?: "Network error")))
        } catch (e: Exception) {
            Result.failure(SubsonicException(SubsonicFailure.Unexpected(e.message ?: e.toString())))
        }
    }

    /** `ping` — used by the Test connection button. */
    suspend fun ping(): Result<String> = call("ping").map { it.serverVersion ?: it.version ?: "ok" }

    /**
     * A direct, fully-authenticated URL. Used for stream/coverArt, which are consumed
     * by ExoPlayer and Coil rather than parsed as JSON.
     */
    suspend fun mediaUrl(
        endpoint: String,
        params: List<Pair<String, String>>,
    ): Result<String> {
        val settings = config()
        val baseUrl = resolveBaseUrl().getOrElse { error ->
            // Offline: build the URL from saved settings anyway rather than giving up.
            // Downloaded songs are served out of the pinned cache, which is keyed on the
            // song id, so the URL never has to be reachable for them to play. Anything
            // not downloaded fails later at the network layer, which is correct.
            settings.candidateBaseUrls.firstOrNull() ?: return Result.failure(error)
        }
        return Result.success(buildUrl(baseUrl, endpoint, params, settings))
    }

    private fun buildUrl(
        baseUrl: String,
        endpoint: String,
        params: List<Pair<String, String>>,
        settings: SubsonicConfig,
    ): String {
        val root: HttpUrl = (baseUrl.removeSuffix("/") + "/rest/" + endpoint).toHttpUrlOrNull()
            ?: throw SubsonicException(SubsonicFailure.Unexpected("Bad server address: $baseUrl"))
        val builder = root.newBuilder()
        SubsonicAuth.params(settings.username, settings.password).forEach { (k, v) ->
            builder.addQueryParameter(k, v)
        }
        params.forEach { (k, v) -> builder.addQueryParameter(k, v) }
        return builder.build().toString()
    }


    private companion object {
        const val TAG = "SubsonicClient"

        /** The LAN either answers straight away or is not reachable at all. */
        const val LAN_PROBE_MS = 2_500L

        /** Tailscale can be relayed through a DERP server, so it needs real headroom. */
        const val REMOTE_PROBE_MS = 10_000L
    }
}
