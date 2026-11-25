package com.pottyfi.desktop.playback

import javafx.animation.KeyFrame
import javafx.animation.KeyValue
import javafx.animation.Timeline
import javafx.application.Platform
import javafx.scene.media.Media
import javafx.scene.media.MediaPlayer
import javafx.util.Duration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicBoolean

data class PlaybackState(
    val url: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val error: String? = null,
) {
    val progress: Float
        get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/**
 * Audio for the desktop client, on JavaFX's MediaPlayer.
 *
 * JavaFX is here purely as a decoder. The library is MP3 and AAC/M4A in roughly equal
 * measure: Java Sound plays neither without extra SPI jars, and VLCJ would require VLC
 * to be installed on the machine. JavaFX handles both out of the box and ships as three
 * jars on the classpath.
 *
 * Everything that touches MediaPlayer has to run on the JavaFX application thread, which
 * is a different thread from the AWT one Compose Desktop draws on - hence [onFx]. Getting
 * this wrong does not throw reliably; it just produces silence or a frozen position, so
 * every mutation goes through it.
 */
class Playback {

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var player: MediaPlayer? = null

    private val _spectrum = MutableStateFlow<com.pottyfi.shared.audio.LogBands.Frame?>(null)
    /**
     * Log-spaced bars plus the kick level, ~60 times a second while playing. JavaFX's
     * analyser gives fine linear bands (~21Hz each); [logBands] groups them by pitch.
     */
    val spectrum: StateFlow<com.pottyfi.shared.audio.LogBands.Frame?> = _spectrum.asStateFlow()
    private val logBands = com.pottyfi.shared.audio.LogBands()

    private val spectrumListener = javafx.scene.media.AudioSpectrumListener { timestamp, _, magnitudes, _ ->
        // Already dB per band; JavaFX reuses the array, so it's read, never kept.
        val frame = logBands.analyse(magnitudes.copyOf(), SAMPLE_RATE / 2f / SPECTRUM_BANDS)
        _spectrum.value = frame
        val now = System.nanoTime()
        val dueNs = if (autoSync) {
            // Auto: JavaFX says which point in the song this spectrum describes; the
            // player says which point is playing. The difference is when to show it.
            val playingS = player?.currentTime?.toSeconds() ?: timestamp
            now + ((timestamp - playingS) * 1e9).toLong() + fineMs * 1_000_000L
        } else {
            now + syncMs * 1_000_000L
        }
        publishAt(dueNs, frame)
    }

    /** Frames waiting for their moment, so the UI shows each one when it's heard. */
    private val timeline = ArrayDeque<Pair<Long, com.pottyfi.shared.audio.LogBands.Frame>>()
    private var shown: com.pottyfi.shared.audio.LogBands.Frame? = null

    @Volatile var autoSync: Boolean = true
    @Volatile var fineMs: Int = 0
    @Volatile var syncMs: Int = 0

    private fun publishAt(dueNs: Long, frame: com.pottyfi.shared.audio.LogBands.Frame) = synchronized(timeline) {
        timeline.addLast(dueNs to frame)
        while (timeline.size > 240) timeline.removeFirst()
    }

    /** The newest frame whose sound is playing at [nowNs]. */
    fun frameAt(nowNs: Long): com.pottyfi.shared.audio.LogBands.Frame? = synchronized(timeline) {
        while (timeline.isNotEmpty() && timeline.first().first <= nowNs) shown = timeline.removeFirst().second
        shown
    }

    /**
     * Whether JavaFX should run its analyser. Only the full player shows the spectrum,
     * so it's on while that's open and off otherwise - no FFT behind the library.
     */
    @Volatile
    var spectrumEnabled: Boolean = false
        set(value) {
            field = value
            onFx { player?.audioSpectrumListener = if (value) spectrumListener else null }
        }

    /** Called when the current track finishes, so a queue can advance. */
    var onFinished: (() -> Unit)? = null

    /** Called when a track can't be loaded or played, so a queue can move on. */
    var onError: (() -> Unit)? = null

    init {
        startToolkit()
    }

    /**
     * [startMs] and [autoplay] exist for restoring last session: the track is loaded
     * paused at where it was left, so the bar shows the right time and Play resumes.
     */
    fun play(url: String, startMs: Long = 0L, autoplay: Boolean = true) = onFx {
        // Release the previous one first: MediaPlayer holds a native decoder and an
        // open connection, and leaking those eventually stalls playback entirely.
        fade?.stop()
        player?.dispose()

        _state.value = PlaybackState(url = url, isBuffering = true)
        val created = runCatching { MediaPlayer(Media(url)) }.getOrElse { error ->
            _state.update { it.copy(isBuffering = false, error = describe(error)) }
            return@onFx
        }
        player = created
        created.volume = currentVolume.toDouble()
        created.audioSpectrumNumBands = SPECTRUM_BANDS
        created.audioSpectrumInterval = 1.0 / 30
        created.audioSpectrumThreshold = SPECTRUM_FLOOR_DB
        created.audioSpectrumListener = if (spectrumEnabled) spectrumListener else null

        created.setOnReady {
            _state.update {
                it.copy(
                    isBuffering = false,
                    durationMs = created.media.duration.toMillisOrZero(),
                    positionMs = startMs,
                )
            }
            if (startMs > 0) created.seek(Duration.millis(startMs.toDouble()))
            if (autoplay) created.play()
        }
        created.currentTimeProperty().addListener { _, _, now ->
            _state.update { it.copy(positionMs = now.toMillisOrZero()) }
        }
        created.setOnPlaying { _state.update { it.copy(isPlaying = true, isBuffering = false) } }
        created.setOnPaused { _state.update { it.copy(isPlaying = false) } }
        created.setOnStalled { _state.update { it.copy(isBuffering = true) } }
        created.setOnEndOfMedia {
            _state.update { it.copy(isPlaying = false) }
            onFinished?.invoke()
        }
        created.setOnError {
            _state.update {
                it.copy(isPlaying = false, isBuffering = false, error = describe(created.error))
            }
            onError?.invoke()
        }
        // play() before ready is queued by JavaFX anyway; doing it in onReady instead
        // lets a restored track seek first and then decide whether to start at all.
    }

    /** Whether anything is loaded - false right after launch, before a restore lands. */
    val hasMedia: Boolean get() = player != null

    /**
     * Pause and resume fade over [FADE_MS] instead of cutting. The button flips at
     * once (state is updated before the fade, not after it), so the UI never lags the
     * click; only the audio eases. A resume during a fade-out just turns it around.
     */
    fun pause() = onFx {
        val p = player ?: return@onFx
        _state.update { it.copy(isPlaying = false) }
        fadeTo(p, 0.0) {
            p.pause()
            // Leave the player at the real level so a seek/scrub while paused, or a
            // later resume that skips the fade, isn't silently stuck at zero.
            p.volume = currentVolume.toDouble()
        }
    }

    fun resume() = onFx {
        val p = player ?: return@onFx
        fade?.stop()
        if (p.status != MediaPlayer.Status.PLAYING) {
            p.volume = 0.0
            p.play()
        }
        _state.update { it.copy(isPlaying = true) }
        fadeTo(p, currentVolume.toDouble())
    }

    private var fade: Timeline? = null

    private fun fadeTo(p: MediaPlayer, target: Double, then: (() -> Unit)? = null) {
        fade?.stop()
        fade = Timeline(
            KeyFrame(Duration.millis(FADE_MS), KeyValue(p.volumeProperty(), target))
        ).apply {
            setOnFinished { then?.invoke() }
            play()
        }
    }

    fun stop() = onFx {
        fade?.stop()
        player?.dispose()
        player = null
        _state.value = PlaybackState()
    }

    fun seekTo(ms: Long) = onFx { player?.seek(Duration.millis(ms.toDouble())) }

    /**
     * 0..1. Kept here rather than only on the MediaPlayer: each track gets a fresh
     * MediaPlayer at full volume, which is why turning it down lasted one song.
     */
    @Volatile
    var currentVolume: Float = 1f
        private set

    fun setVolume(level: Float) {
        currentVolume = level.coerceIn(0f, 1f)
        onFx { player?.volume = currentVolume.toDouble() }
    }

    private fun describe(error: Throwable?): String =
        error?.message?.takeIf { it.isNotBlank() } ?: "playback failed"

    private companion object {
        const val FADE_MS = 500.0
        const val SPECTRUM_BANDS = 1024
        /** JavaFX doesn't report it; the whole library is 44.1kHz. */
        const val SAMPLE_RATE = 44_100f
        const val SPECTRUM_FLOOR_DB = -100
        private val started = AtomicBoolean(false)

        /**
         * JavaFX needs its toolkit running before any Media object exists, and
         * Platform.startup throws if called twice - which is easy to do when the engine
         * is recreated. The flag makes it safe to construct Playback more than once.
         */
        fun startToolkit() {
            if (started.compareAndSet(false, true)) {
                runCatching { Platform.startup {} }
                    .onFailure {
                        // Already running, e.g. something else initialised it first.
                        Platform.setImplicitExit(false)
                    }
            }
        }

        /** Run on the JavaFX thread, wherever the caller happens to be. */
        fun onFx(block: () -> Unit) {
            if (Platform.isFxApplicationThread()) block() else Platform.runLater(block)
        }

        fun Duration?.toMillisOrZero(): Long {
            val value = this?.toMillis() ?: return 0L
            return if (value.isNaN() || value < 0) 0L else value.toLong()
        }
    }
}
