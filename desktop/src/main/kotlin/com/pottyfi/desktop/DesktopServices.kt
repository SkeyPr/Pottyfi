package com.pottyfi.desktop

import com.pottyfi.desktop.art.CoverArtLoader
import com.pottyfi.desktop.playback.AudioCache
import com.pottyfi.desktop.playback.Downloads
import com.pottyfi.shared.data.PlaybackSessionStore
import com.pottyfi.desktop.playback.Playback
import com.pottyfi.desktop.playback.PlayerController
import com.pottyfi.desktop.settings.DesktopSettings
import com.pottyfi.desktop.settings.FileKeyValueStore
import com.pottyfi.desktop.settings.ThemeStore
import com.pottyfi.shared.Secrets
import com.pottyfi.shared.data.ArtistImages
import com.pottyfi.shared.data.ai.Agent
import com.pottyfi.shared.data.ai.ChatHistoryStore
import com.pottyfi.shared.data.ai.ChatSession
import com.pottyfi.shared.data.ai.MusicTools
import com.pottyfi.shared.data.groq.GroqClient
import com.pottyfi.shared.data.lastfm.LastFmClient
import com.pottyfi.shared.data.lyrics.LyricsClient
import com.pottyfi.shared.data.pi.DownloadMonitor
import com.pottyfi.shared.data.pi.PottyFiApiClient
import com.pottyfi.shared.data.LibraryCacheStore
import com.pottyfi.shared.data.MusicRepository
import com.pottyfi.shared.data.RecentPlaysStore
import com.pottyfi.shared.subsonic.SharedLog
import com.pottyfi.shared.subsonic.SubsonicClient
import com.pottyfi.shared.subsonic.SubsonicConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The desktop client's singletons, assembled in one place.
 *
 * Deliberately the same shape as the Android ServiceLocator, because most of what is
 * being wired is literally the same classes - SubsonicClient, MusicRepository, the
 * stores and ArtistImages all come from :shared. Only storage, audio and artwork
 * differ, and each of those is one file.
 */
object DesktopServices {

    /**
     * Outlives any one screen.
     *
     * Playback and the play history must not be cancelled because a composable left the
     * composition - closing the library while a song plays would otherwise stop it.
     */
    val appScope = CoroutineScope(SupervisorJob())

    val settings: DesktopSettings by lazy { DesktopSettings() }

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    val subsonic: SubsonicClient by lazy {
        SubsonicClient(
            // Read per call, so editing settings takes effect without a restart.
            config = {
                val s = settings.settings.value
                SubsonicConfig(
                    candidateBaseUrls = s.candidateBaseUrls,
                    username = s.username,
                    password = s.password,
                )
            },
            okHttpClient = okHttpClient,
        )
    }

    val repository: MusicRepository by lazy {
        // No bitrate cap: the desktop reaches the Pi over a wire or local Wi-Fi, so
        // there is no metered connection to protect and no reason to transcode.
        MusicRepository(client = subsonic, maxBitRate = { 0 })
    }

    val engine: Playback by lazy { Playback() }

    val downloads: Downloads by lazy { Downloads(okHttpClient, dataDir) }

    val player: PlayerController by lazy {
        PlayerController(
            scope = appScope,
            engine = engine,
            repository = repository,
            recentPlays = recentPlays,
            downloads = downloads,
            cache = audioCache,
            session = PlaybackSessionStore(File(dataDir, "session.json")),
        )
    }

    /** Rolling play cache; big, rebuildable, so it lives in LOCALAPPDATA. */
    val audioCache: AudioCache by lazy { AudioCache(okHttpClient, cacheDir) }

    val recentPlays: RecentPlaysStore by lazy {
        RecentPlaysStore(FileKeyValueStore(File(dataDir, "recent.properties")))
    }

    val artistImages: ArtistImages by lazy {
        ArtistImages(FileKeyValueStore(File(dataDir, "artist-images.properties")), okHttpClient)
    }

    val libraryCache: LibraryCacheStore by lazy { LibraryCacheStore(cacheDir) }

    /**
     * Its own file, not a key in settings.properties.
     *
     * That one holds the sealed password and is read before the first frame; this is
     * rewritten every time a palette is picked. Keeping them apart means fiddling with
     * colours can never rewrite the file holding the credentials.
     */
    val themeStore: ThemeStore by lazy {
        ThemeStore(FileKeyValueStore(File(dataDir, "theme.properties")))
    }

    /** Full player look (visualizer, cover size, bass pulse). Own file, like the theme. */
    val playerPrefsStore: FileKeyValueStore by lazy {
        FileKeyValueStore(File(dataDir, "player.properties"))
    }

    val coverArt: CoverArtLoader by lazy { CoverArtLoader(okHttpClient, cacheDir) }

    val lastFm: LastFmClient by lazy { LastFmClient(okHttpClient) }

    val lyrics: LyricsClient by lazy { LyricsClient(okHttpClient) }

    val groq: GroqClient by lazy { GroqClient(okHttpClient) }

    val pottyFiApi: PottyFiApiClient by lazy {
        PottyFiApiClient(
            // Same per-call read as the Subsonic client, so changing the server in
            // settings reaches the Pi without a restart.
            hosts = { settings.settings.value.candidateBaseUrls },
            okHttpClient = okHttpClient,
        )
    }

    val downloadMonitor: DownloadMonitor by lazy { DownloadMonitor(pottyFiApi) }

    val chatHistory: ChatHistoryStore by lazy { ChatHistoryStore(dataDir) }

    val musicTools: MusicTools by lazy {
        MusicTools(
            repository = repository,
            player = player,
            api = pottyFiApi,
            lastFm = lastFm,
            downloads = downloadMonitor,
            recentPlays = recentPlays,
        )
    }

    val agent: Agent by lazy { Agent(groq, musicTools) }

    val chat: ChatSession by lazy { ChatSession(agent, chatHistory) }

    /** Settings and history: small, and worth keeping. Roams with the Windows profile. */
    private val dataDir: File by lazy {
        File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "PottyFi")
            .apply { mkdirs() }
    }

    /**
     * Artwork and the library snapshot: rebuildable, and far too big to roam.
     *
     * LOCALAPPDATA rather than APPDATA for exactly that reason - a 256MB artwork cache
     * in a roaming profile is a network copy on every sign-in.
     */
    private val cacheDir: File by lazy {
        File(
            System.getenv("LOCALAPPDATA") ?: System.getenv("APPDATA")
                ?: System.getProperty("user.home"),
            "PottyFi/cache",
        ).apply { mkdirs() }
    }

    fun init() {
        // The clients in :shared read their keys from here rather than from Android's
        // generated BuildConfig, which is what used to tie them to one platform. Both
        // apps take these from the same local.properties at build time.
        Secrets.groqApiKey = GeneratedSecrets.GROQ_API_KEY
        Secrets.lastFmApiKey = GeneratedSecrets.LASTFM_API_KEY
        Secrets.pottyFiApiToken = GeneratedSecrets.POTTYFI_API_TOKEN

        // :shared logs through a sink rather than depending on a platform. On the
        // desktop that is stderr; on the phone it is Logcat.
        // The packaged app has no console, so stderr goes nowhere - which hid why
        // artist photos stopped loading. Everything also lands in a small log file
        // (%LOCALAPPDATA%\PottyFi\pottyfi.log), restarted when it passes 1MB.
        val logFile = File(cacheDir.parentFile, "pottyfi.log")
        SharedLog.sink = { level, tag, message ->
            val line = "${java.time.LocalTime.now().withNano(0)} [$level] $tag: $message"
            System.err.println(line)
            runCatching {
                synchronized(logFile) {
                    if (logFile.length() > 1_000_000) logFile.delete()
                    logFile.appendText(line + "\n")
                }
            }
        }
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            SharedLog.w("Crash", "${thread.name}: ${error.stackTraceToString().take(2000)}")
        }
    }
}
