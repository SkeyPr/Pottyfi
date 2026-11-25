package com.pottyfi.shared.data.pi

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.pottyfi.shared.Secrets
import com.pottyfi.shared.subsonic.Album
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query
import retrofit2.http.Url
import java.util.concurrent.TimeUnit

@Serializable
data class DownloadRequest(
    val query: String,
    val subfolder: String? = null,
    val playlist: String? = null,
)

@Serializable
data class BatchDownloadRequest(
    val queries: List<String>,
    val subfolder: String? = null,
    val playlist: String? = null,
)

@Serializable
data class BatchStarted(
    val queued: Int = 0,
    val playlist: String? = null,
    val note: String = "",
)

@Serializable
data class DownloadStarted(
    @SerialName("job_id") val jobId: String = "",
    val status: String = "",
    val query: String = "",
    val subfolder: String = "",
    val note: String = "",
    val playlist: String? = null,
)

@Serializable
data class RadioRequest(
    @SerialName("seed_artist") val seedArtist: String,
    @SerialName("seed_title") val seedTitle: String,
    val count: Int? = null,
    val playlist: String? = null,
    // Off by default: a mix with nothing familiar in it is not much of a mix. Set only
    // when the request actually says "songs I do not have".
    @SerialName("new_only") val newOnly: Boolean = false,
)

@Serializable
data class RadioStarted(
    @SerialName("job_id") val jobId: String = "",
    val status: String = "",
    val playlist: String = "",
    val note: String = "",
    val error: String? = null,
)

@Serializable
data class JobSummary(
    val id: String = "",
    val title: String = "",
    val status: String = "",
    val started: String = "",
    val eta: String = "",
    val summary: String = "",
    @SerialName("took_min") val tookMin: Double? = null,
    /** 0-100 while a download is actually running; absent otherwise. */
    val progress: Double? = null,
    /** What the server is doing right now, e.g. "writing tags and artwork". */
    val stage: String? = null,
    @SerialName("output_tail") val outputTail: String? = null,
    val playlist: String? = null,
    @SerialName("playlist_result") val playlistResult: String? = null,
)

@Serializable
data class ScriptInfo(
    val name: String = "",
    val description: String = "",
    val eta: String = "",
    val running: Boolean = false,
)

@Serializable
data class ScriptList(val scripts: List<ScriptInfo> = emptyList())

@Serializable
data class RunScriptRequest(val name: String)

@Serializable
data class ScriptStarted(
    @SerialName("job_id") val jobId: String = "",
    val status: String = "",
    val script: String = "",
    val eta: String = "",
    val note: String = "",
    val deduplicated: Boolean = false,
)

@Serializable
data class ScriptLogs(
    val script: String = "",
    val lines: List<String> = emptyList(),
    val note: String = "",
)

@Serializable
data class JobList(val jobs: List<JobSummary> = emptyList())

@Serializable
data class ServerStatus(
    val navidrome: String = "",
    @SerialName("disk_total_gb") val diskTotalGb: Double = 0.0,
    @SerialName("disk_free_gb") val diskFreeGb: Double = 0.0,
    @SerialName("disk_used_pct") val diskUsedPct: Int = 0,
    // The SD card, reported apart from the music drive since the library moved off it.
    // It holds the OS and Navidrome's database, so it filling is its own kind of trouble.
    @SerialName("system_free_gb") val systemFreeGb: Double = 0.0,
    @SerialName("system_used_pct") val systemUsedPct: Int = 0,
    @SerialName("load_1min") val load1Min: Double? = null,
    @SerialName("song_files") val songFiles: Int = 0,
    @SerialName("running_jobs") val runningJobs: List<String> = emptyList(),
)

/** Outcome of the last recovery run, as the server remembers it. */
@Serializable
data class DriveReset(
    val running: Boolean = false,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("finished_at") val finishedAt: String? = null,
    /** null while running, or when nothing has been attempted since the API started. */
    val ok: Boolean? = null,
    val detail: String = "",
)

/**
 * Health of the external music drive.
 *
 * Deliberately cheap on the server: it reports the mount flags and the watchdog's own
 * probe counters rather than reading the disk, because when this drive fails a read
 * blocks in uninterruptible sleep and would wedge the API along with it.
 */
@Serializable
data class DriveStatus(
    /** ok | failing | read_only | unmounted | gone */
    val health: String = "unknown",
    @SerialName("device_present") val devicePresent: Boolean = false,
    val mounted: Boolean = false,
    @SerialName("read_only") val readOnly: Boolean = false,
    val source: String? = null,
    val fstype: String? = null,
    @SerialName("probe_failures") val probeFailures: Int? = null,
    @SerialName("recovery_failures") val recoveryFailures: Int? = null,
    /** Software recovery has failed repeatedly; the cable or the power needs attention. */
    @SerialName("needs_human") val needsHuman: Boolean = false,
    val reset: DriveReset = DriveReset(),
    @SerialName("recent_log") val recentLog: List<String> = emptyList(),
) {
    val isHealthy: Boolean get() = health == "ok"

    /**
     * What the last reset actually did, in words for the settings card.
     *
     * drive-recover reads a real song before touching anything and stops if that
     * works. The apps used to report that as "Drive is back: drive already healthy,
     * nothing to do", which made a reset that correctly found no fault look like a
     * button that did nothing - usually pressed when the real problem was somewhere
     * else entirely, like a failing download. One wording, shared by both apps.
     */
    val resetSummary: String
        get() = when {
            reset.detail.contains("nothing to do") ->
                "The drive was already fine, so there was nothing to reset. If songs " +
                    "won't play or downloads keep failing, the drive isn't the cause."
            isHealthy -> "Drive is back: ${reset.detail.substringAfterTimestamp()}"
            reset.ok == true -> reset.detail.substringAfterTimestamp()
            else -> reset.detail.substringAfterTimestamp().ifBlank { "Recovery failed" }
        }
}

/** drive-recover prefixes every line with "yyyy-MM-dd HH:mm:ss "; the card has no use for it. */
private fun String.substringAfterTimestamp(): String =
    replace(Regex("""^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}\s*"""), "")

/**
 * Albums ordered by the newest track they contain.
 *
 * Subsonic's getAlbumList2(type=newest) orders by the album's own created_at, which is
 * fixed when the album first appears. Adding fifteen tracks to an album from June
 * leaves it in June, so none of the new music shows under "Recently added". The server
 * answers this one straight from the library database.
 *
 * The objects are shaped like Subsonic albums on purpose, so they decode into the same
 * [Album] model the rest of the app uses.
 */
@Serializable
data class RecentAlbums(val albums: List<Album> = emptyList())

@Serializable
data class DriveResetStarted(
    val started: Boolean = false,
    val reason: String? = null,
    val drive: DriveStatus? = null,
)

private interface PottyFiApiService {
    @POST
    suspend fun download(
        @Url url: String,
        @Header("Authorization") auth: String,
        @Body body: DownloadRequest,
    ): DownloadStarted

    @POST
    suspend fun downloadBatch(
        @Url url: String,
        @Header("Authorization") auth: String,
        @Body body: BatchDownloadRequest,
    ): BatchStarted

    @POST
    suspend fun radio(
        @Url url: String,
        @Header("Authorization") auth: String,
        @Body body: RadioRequest,
    ): RadioStarted

    @GET
    suspend fun jobs(
        @Url url: String,
        @Header("Authorization") auth: String,
        @Query("limit") limit: Int,
    ): JobList

    @GET
    suspend fun status(@Url url: String, @Header("Authorization") auth: String): ServerStatus

    @GET
    suspend fun scripts(@Url url: String, @Header("Authorization") auth: String): ScriptList

    @POST
    suspend fun runScript(
        @Url url: String,
        @Header("Authorization") auth: String,
        @Body body: RunScriptRequest,
    ): ScriptStarted

    @GET
    suspend fun logs(
        @Url url: String,
        @Header("Authorization") auth: String,
        @Query("name") name: String,
        @Query("lines") lines: Int,
    ): ScriptLogs

    @GET
    suspend fun recentAlbums(
        @Url url: String,
        @Header("Authorization") auth: String,
        @Query("limit") limit: Int,
    ): RecentAlbums

    @GET
    suspend fun drive(@Url url: String, @Header("Authorization") auth: String): DriveStatus

    /** No body: the server takes no options, it just starts recovery. */
    @POST
    suspend fun driveReset(
        @Url url: String,
        @Header("Authorization") auth: String,
    ): DriveResetStarted
}

/**
 * The small privileged service on the Pi (port 8000): spotDL downloads, job status,
 * host health. Everything else the app does goes straight to Subsonic.
 *
 * It reuses whichever host Subsonic resolved to — LAN at home, Tailscale away — so
 * failover is inherited rather than reimplemented.
 */
class PottyFiApiClient(
    /**
     * Where the Pi might be, in order. Read per call rather than captured, so changing
     * the server in settings takes effect without a restart - the same arrangement the
     * Subsonic client uses.
     */
    private val hosts: () -> List<String>,
    okHttpClient: OkHttpClient,
) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val service: PottyFiApiService = Retrofit.Builder()
        .baseUrl("http://localhost/")
        .client(
            okHttpClient.newBuilder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
        )
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(PottyFiApiService::class.java)

    val hasToken: Boolean get() = Secrets.pottyFiApiToken.isNotBlank()

    private val auth: String get() = "Bearer ${Secrets.pottyFiApiToken}"

    /** Same hosts as Subsonic, port 8000. */
    private fun baseUrls(): List<String> = hosts()
        .mapNotNull { it.substringBeforeLast(':').takeIf { url -> url.startsWith("http") } }
        .map { "$it:$PORT" }

    private suspend fun <T> attempt(block: suspend (String) -> T): Result<T> {
        if (!hasToken) {
            return Result.failure(
                IllegalStateException("No pottyfi-api token in this build. Add POTTYFI_API_TOKEN to local.properties.")
            )
        }
        val hosts = baseUrls()
        if (hosts.isEmpty()) return Result.failure(IllegalStateException("Server address not configured"))

        var last: Exception? = null
        for (host in hosts) {
            try {
                return Result.success(block(host))
            } catch (e: Exception) {
                last = e
            }
        }
        return Result.failure(
            IllegalStateException(
                "Couldn't reach pottyfi-api on ${hosts.joinToString()} — ${last?.message ?: "unknown error"}"
            )
        )
    }

    suspend fun download(query: String, subfolder: String?, playlist: String? = null): Result<DownloadStarted> =
        attempt { host ->
            service.download("$host/download", auth, DownloadRequest(query, subfolder, playlist))
        }

    suspend fun downloadBatch(
        queries: List<String>,
        subfolder: String?,
        playlist: String?,
    ): Result<BatchStarted> = attempt { host ->
        service.downloadBatch("$host/download_batch", auth, BatchDownloadRequest(queries, subfolder, playlist))
    }

    /**
     * One server-side call that builds a whole radio station: Last.fm similars, keep what
     * is already owned, download the rest, file it all into a playlist. Replaces the
     * model chaining similar_songs -> download_songs, which cost up to 8 Groq round trips
     * and could misroute to play_radio (which downloads nothing).
     */
    suspend fun radio(
        seedArtist: String,
        seedTitle: String,
        count: Int? = null,
        playlist: String? = null,
        newOnly: Boolean = false,
    ): Result<RadioStarted> = attempt { host ->
        service.radio(
            "$host/radio", auth,
            RadioRequest(seedArtist, seedTitle, count, playlist, newOnly),
        )
    }

    suspend fun jobs(limit: Int = 5): Result<JobList> =
        attempt { host -> service.jobs("$host/jobs", auth, limit) }

    suspend fun status(): Result<ServerStatus> =
        attempt { host -> service.status("$host/status", auth) }

    suspend fun scripts(): Result<ScriptList> =
        attempt { host -> service.scripts("$host/scripts", auth) }

    suspend fun runScript(name: String): Result<ScriptStarted> =
        attempt { host -> service.runScript("$host/run_script", auth, RunScriptRequest(name)) }

    suspend fun logs(name: String, lines: Int): Result<ScriptLogs> =
        attempt { host -> service.logs("$host/logs", auth, name, lines) }

    /**
     * Albums ordered by their newest track. See [RecentAlbums] for why Subsonic cannot
     * answer this. Callers should fall back to getAlbumList2 if this fails, so an older
     * server or an unreachable service degrades to the previous behaviour rather than
     * an empty row.
     */
    suspend fun recentAlbums(limit: Int = 24): Result<List<Album>> =
        attempt { host -> service.recentAlbums("$host/recent_albums", auth, limit).albums }

    suspend fun drive(): Result<DriveStatus> =
        attempt { host -> service.drive("$host/drive", auth) }

    /**
     * Starts recovery and returns at once. A full escalation ends in a USB power cycle
     * and a spin-up from stopped, which outlasts any sane HTTP read timeout, so the
     * outcome is collected by polling [drive] until `reset.running` goes false.
     */
    suspend fun resetDrive(): Result<DriveResetStarted> =
        attempt { host -> service.driveReset("$host/drive/reset", auth) }

    private companion object {
        const val PORT = 8000
    }
}
