package com.pottyfi.app.core

import android.content.Context
import com.pottyfi.app.BuildConfig
import com.pottyfi.shared.data.ai.Agent
import com.pottyfi.shared.data.ai.ChatSession
import com.pottyfi.shared.data.ai.MusicTools
import com.pottyfi.shared.data.MusicRepository
import com.pottyfi.shared.data.groq.GroqClient
import com.pottyfi.shared.data.ArtistImages
import com.pottyfi.shared.data.lastfm.LastFmClient
import com.pottyfi.shared.data.lyrics.LyricsClient
import com.pottyfi.shared.data.pi.DownloadMonitor
import com.pottyfi.shared.data.pi.PottyFiApiClient
import com.pottyfi.shared.data.ai.ChatHistoryStore
import com.pottyfi.shared.data.LibraryCacheStore
import com.pottyfi.app.data.settings.PinnedStore
import com.pottyfi.app.data.settings.PlaybackStateStore
import com.pottyfi.shared.data.RecentPlaysStore
import com.pottyfi.app.data.settings.PrefsKeyValueStore
import com.pottyfi.app.data.settings.SettingsStore
import com.pottyfi.app.data.settings.ThemeStore
import com.pottyfi.shared.subsonic.SubsonicClient
import com.pottyfi.shared.subsonic.SubsonicConfig
import com.pottyfi.app.playback.OfflineManager
import com.pottyfi.app.playback.PlayerConnection
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor

/**
 * Manual DI. The app is small and the graph is shallow — Hilt would be ceremony.
 */
object ServiceLocator {

    lateinit var appContext: Context
        private set

    fun init(context: Context) {
        appContext = context.applicationContext
        networkMonitor.start()
        // Downloads live on the server, so one can still be running when the app is
        // reopened — or killed and relaunched. Without this the progress card only ever
        // appeared for a download started in this session.
        downloadMonitor.kick()
    }

    val networkMonitor: NetworkMonitor by lazy { NetworkMonitor(appContext, subsonicClient) }

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .apply {
                if (BuildConfig.DEBUG) {
                    addInterceptor(
                        HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC }
                    )
                }
            }
            .build()
    }

    /**
     * For services on the public internet (Groq, Last.fm) that need working DNS.
     *
     * The Pi is addressed by raw IP on both LAN and Tailscale, so it never needs this —
     * which is exactly why playback survives a Tailscale DNS problem while the assistant
     * does not. Only the internet-facing clients pay the fallback cost.
     */
    val internetHttpClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .dns(ResilientDns(okHttpClient))
            .build()
    }

    val settingsStore: SettingsStore by lazy { SettingsStore(appContext) }

    val subsonicClient: SubsonicClient by lazy {
        // The client no longer knows what a SettingsStore is - it asks for the
        // current server details each call, and this supplies them.
        SubsonicClient(
            config = {
                val s = settingsStore.settings.value
                SubsonicConfig(
                    candidateBaseUrls = s.candidateBaseUrls,
                    username = s.username,
                    password = s.password,
                )
            },
            okHttpClient = okHttpClient,
        )
    }

    val musicRepository: MusicRepository by lazy {
        MusicRepository(
            client = subsonicClient,
            // Moved out of the repository when it went into :shared, because the
            // decision was always Android's: metered connections get a cap, Wi-Fi does
            // not. 0 means "don't transcode".
            maxBitRate = {
                val settings = settingsStore.settings.value
                val cm = appContext.getSystemService(android.net.ConnectivityManager::class.java)
                val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
                val unmetered = caps?.hasCapability(
                    android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED
                ) ?: false
                if (unmetered) settings.maxBitRateWifi else settings.maxBitRateMobile
            },
        )
    }

    val playbackStateStore: PlaybackStateStore by lazy { PlaybackStateStore(appContext) }

    val recentPlaysStore: RecentPlaysStore by lazy { RecentPlaysStore(PrefsKeyValueStore(appContext, "pottyfi_recent")) }

    val pinnedStore: PinnedStore by lazy { PinnedStore(appContext) }

    val themeStore: ThemeStore by lazy { ThemeStore(appContext) }

    val chatHistoryStore: ChatHistoryStore by lazy { ChatHistoryStore(appContext.filesDir) }

    val libraryCacheStore: LibraryCacheStore by lazy { LibraryCacheStore(appContext.filesDir) }

    val offlineManager: OfflineManager by lazy {
        OfflineManager(appContext, musicRepository, settingsStore, pinnedStore, okHttpClient)
    }

    val groqClient: GroqClient by lazy { GroqClient(internetHttpClient) }

    val pottyFiApiClient: PottyFiApiClient by lazy { PottyFiApiClient(
            // Same per-call read as the Subsonic client, so changing the server
            // in settings reaches the Pi without a restart.
            hosts = { settingsStore.settings.value.candidateBaseUrls }, okHttpClient) }

    /** Watches server-side downloads so the UI can show a live progress bar. */
    val downloadMonitor: DownloadMonitor by lazy { DownloadMonitor(pottyFiApiClient) }

    val lastFmClient: LastFmClient by lazy { LastFmClient(internetHttpClient) }

    val lyricsClient: LyricsClient by lazy { LyricsClient(internetHttpClient) }

    /** Artist photos from Deezer; Navidrome only has Last.fm's placeholder star. */
    val artistImages: ArtistImages by lazy { ArtistImages(PrefsKeyValueStore(appContext, "pottyfi_artist_images"), internetHttpClient) }

    val musicTools: MusicTools by lazy {
        MusicTools(
            musicRepository, playerConnection, pottyFiApiClient, lastFmClient,
            recentPlaysStore, downloadMonitor,
        )
    }

    val agent: Agent by lazy { Agent(groqClient, musicTools) }

    /** App-scoped: a turn in flight must outlive the chat screen. */
    val chatSession: ChatSession by lazy { ChatSession(agent, chatHistoryStore) }

    val playerConnection: PlayerConnection by lazy {
        PlayerConnection(appContext, musicRepository, playbackStateStore, offlineManager, recentPlaysStore)
    }
}
