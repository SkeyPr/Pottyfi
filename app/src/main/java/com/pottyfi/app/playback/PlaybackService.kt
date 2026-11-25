package com.pottyfi.app.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.pottyfi.app.MainActivity
import com.pottyfi.app.core.ServiceLocator

/**
 * The player lives here, not in the UI. A MediaSessionService keeps it alive when the
 * app is backgrounded and hands Android the session it needs for the notification,
 * lock screen, Bluetooth controls and Assistant.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()

        // Guarded, not the bare client: Subsonic signals a failed stream with HTTP 200
        // and a JSON body, which CacheDataSource would happily store as the song. See
        // MediaHttp — this is what left twelve tracks permanently unplayable after the
        // drive outage on 4 Nov.
        val httpFactory = OkHttpDataSource.Factory(MediaHttp.guarded(ServiceLocator.okHttpClient))

        // Reads fall through pinned -> LRU -> network. A pinned song never hits the
        // server; anything else played is written into the LRU cache on the way past.
        val recentCache = CacheDataSource.Factory()
            .setCache(MediaCache.recent(this, ServiceLocator.settingsStore.settings.value.maxCacheBytes))
            .setUpstreamDataSourceFactory(httpFactory)
            .setCacheKeyFactory(MediaCache.KEY_FACTORY)

        val pinnedThenRecent = CacheDataSource.Factory()
            .setCache(MediaCache.pinned(this))
            .setUpstreamDataSourceFactory(recentCache)
            .setCacheKeyFactory(MediaCache.KEY_FACTORY)
            // Never write into the pinned cache as a side effect of playing — pinning is
            // an explicit user action, not something playback does behind their back.
            .setCacheWriteDataSinkFactory(null)

        val dataSourceFactory = DefaultDataSource.Factory(this, pinnedThenRecent)

        val player = ExoPlayer.Builder(this)
            .setRenderersFactory(
                // The audio sink gets a tee: decoded PCM also flows to SpectrumSink,
                // which is where the full player's visualizer gets its data.
                object : DefaultRenderersFactory(this) {
                    override fun buildAudioSink(
                        context: android.content.Context,
                        enableFloatOutput: Boolean,
                        enableAudioTrackPlaybackParams: Boolean,
                    ): androidx.media3.exoplayer.audio.AudioSink {
                        val sink = androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
                            .setEnableFloatOutput(enableFloatOutput)
                            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                            .setAudioProcessors(
                                arrayOf(androidx.media3.exoplayer.audio.TeeAudioProcessor(SpectrumSink()))
                            )
                            .build()
                        // Auto sync: as each chunk goes in, the gap between its position
                        // in the song and the position actually being heard right now is
                        // exactly how far ahead the visualizer's data is. ExoPlayer works
                        // that heard position out from the AudioTrack's own timestamps,
                        // so it follows the output - speaker, wired, Bluetooth.
                        return object : androidx.media3.exoplayer.audio.ForwardingAudioSink(sink) {
                            override fun handleBuffer(
                                buffer: java.nio.ByteBuffer,
                                presentationTimeUs: Long,
                                encodedAccessUnitCount: Int,
                            ): Boolean {
                                val heardUs = getCurrentPositionUs(false)
                                if (heardUs != androidx.media3.exoplayer.audio.AudioSink.CURRENT_POSITION_NOT_SET) {
                                    AudioSpectrum.reportLead(presentationTimeUs - heardUs)
                                }
                                return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
                            }
                        }
                    }
                }
                    .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
            )
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            // Pause when the headphones come out instead of blasting the speaker.
            .setHandleAudioBecomingNoisy(true)
            // Keep the network up while streaming with the screen off.
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            // Without this the notification and lock screen showed no artwork at all:
            // Android's own loader runs in system_server, refuses an http:// album-art URI
            // outright ("Invalid album art uri" in logcat), and our URLs are http and carry
            // single-use auth params it knows nothing about. Loading the bitmap in-process
            // with the same OkHttp client the player streams through means the platform
            // gets a finished Bitmap instead of a URI it will not touch.
            .setBitmapLoader(
                CacheBitmapLoader(
                    DataSourceBitmapLoader(
                        DataSourceBitmapLoader.DEFAULT_EXECUTOR_SERVICE.get(),
                        OkHttpDataSource.Factory(ServiceLocator.okHttpClient),
                        /* options = */ null,
                        // A notification icon is small; decoding 1200px covers for it
                        // would waste memory on a phone for pixels nobody sees.
                        MAX_ARTWORK_PX,
                    )
                )
            )
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    private companion object {
        /** Plenty for a notification icon and a lock-screen background. */
        const val MAX_ARTWORK_PX = 512
    }

    /**
     * Swiping the app away should not kill music that is still playing — but if it is
     * paused, there is nothing to keep the service alive for.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
