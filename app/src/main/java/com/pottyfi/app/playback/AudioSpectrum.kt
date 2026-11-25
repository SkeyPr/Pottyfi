package com.pottyfi.app.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import com.pottyfi.shared.audio.LogBands
import com.pottyfi.shared.audio.SpectrumAnalyzer
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The spectrum of whatever is playing, for the full player's visualizer.
 *
 * Fed from inside ExoPlayer's own audio pipeline (see [SpectrumSink]), not Android's
 * Visualizer API - that one needs the microphone permission. The service runs in the
 * app's process, so a plain singleton is how the UI reads it.
 *
 * Frames are stored with the moment their sound actually plays, and the UI asks for
 * "whatever is due now" every frame ([frameAt]). Before, frames were released only when
 * ExoPlayer happened to hand over the next ~23ms chunk, so the visuals moved in steps
 * and no sync setting could line them up: 10ms read late and -10ms read early.
 */
object AudioSpectrum {
    private val timeline = ArrayDeque<Pair<Long, LogBands.Frame>>()
    private var shown: LogBands.Frame? = null

    /**
     * Whether anything is showing the spectrum. Only the full player does, and only
     * while it's on screen; the rest of the time the tap skips the FFT entirely.
     */
    @Volatile
    var enabled: Boolean = false
        set(value) {
            field = value
            if (!value) synchronized(timeline) { timeline.clear() }
        }

    /** Only the Scope style needs the raw waveform; skip copying it otherwise. */
    @Volatile
    var wantWave: Boolean = false

    /** Manual mode: the visual delay, ms - the manual Sync setting. */
    @Volatile
    var latencyMs: Int = 0

    /** Auto mode times frames from the measured lead; manual uses [latencyMs]. */
    @Volatile
    var autoSync: Boolean = true

    /** Auto mode: a small nudge on top of the measured lead, ms. */
    @Volatile
    var fineMs: Int = 0

    /** Measured: how far ahead of what's heard the audio being processed is, smoothed. */
    @Volatile
    private var leadUs: Double = -1.0

    /** The measured delay in ms, or -1 before there's a reading - shown in Settings. */
    val measuredLeadMs: Int get() = if (leadUs < 0) -1 else (leadUs / 1000).toInt()

    internal fun reportLead(us: Long) {
        if (us < 0 || us > 4_000_000) return // nonsense around seeks and track starts
        val current = leadUs
        // Smoothed: the heard position updates in steps, so single readings jitter.
        leadUs = if (current < 0) us.toDouble() else current * 0.92 + us * 0.08
    }

    internal fun resetLead() {
        leadUs = -1.0
    }

    /** Auto-mode lead in ns, or null before the first reading. */
    internal val leadNs: Long? get() = leadUs.takeIf { it >= 0 }?.let { (it * 1000).toLong() }

    internal fun publishAt(dueNs: Long, frame: LogBands.Frame) = synchronized(timeline) {
        timeline.addLast(dueNs to frame)
        while (timeline.size > 240) timeline.removeFirst()
    }

    internal fun clear() = synchronized(timeline) { timeline.clear() }

    /** The newest frame whose sound is playing at [nowNs] (System.nanoTime clock). */
    fun frameAt(nowNs: Long): LogBands.Frame? = synchronized(timeline) {
        while (timeline.isNotEmpty() && timeline.first().first <= nowNs) {
            shown = timeline.removeFirst().second
        }
        shown
    }
}

/**
 * Sees every decoded PCM buffer on its way to the AudioTrack, folds it to mono, and
 * runs a 2048-point FFT about 60 times a second.
 *
 * Timing: a buffer is handed over just as the AudioTrack has room for it, i.e. right
 * after everything queued ahead of it, so its *last* sample plays roughly
 * [AudioSpectrum.latencyMs] from now and each earlier sample 1/sampleRate before that.
 * Every analysis is stamped with the play time of its newest sample, sample-accurate,
 * instead of all of a buffer's analyses sharing one "now".
 *
 * 2048 points (46ms) rather than 4096: a kick enters the analysis window over its full
 * length, so the longer window smeared every hit across ~90ms - early onset, late peak.
 */
@OptIn(UnstableApi::class)
class SpectrumSink : TeeAudioProcessor.AudioBufferSink {
    private val analyzer = SpectrumAnalyzer(fftSize = FFT_SIZE)
    private val bands = LogBands()
    private var sampleRate = 44_100
    private var channels = 2
    private var encoding = C.ENCODING_PCM_16BIT
    private var sinceLast = 0

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        sampleRate = sampleRateHz.coerceAtLeast(1)
        channels = channelCount.coerceAtLeast(1)
        this.encoding = encoding
        analyzer.reset()
        AudioSpectrum.clear()
        AudioSpectrum.resetLead()
        sinceLast = 0
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        if (!AudioSpectrum.enabled) return
        val data = buffer.duplicate().order(ByteOrder.nativeOrder())
        val bytesPerSample = when (encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_FLOAT -> 4
            else -> return // other encodings: no visualizer rather than garbage
        }
        val frameBytes = bytesPerSample * channels
        val frames = data.remaining() / frameBytes
        if (frames == 0) return

        val interval = sampleRate / 60
        val nsPerFrame = 1_000_000_000.0 / sampleRate
        val now = System.nanoTime()
        // Auto: the measured lead says when this buffer's *first* sample is heard.
        // Manual (or no reading yet): the old rule - its last sample plays about
        // latencyMs from now.
        val lead = if (AudioSpectrum.autoSync) AudioSpectrum.leadNs else null
        val startNs = if (lead != null) {
            now + lead + AudioSpectrum.fineMs * 1_000_000L
        } else {
            now + AudioSpectrum.latencyMs * 1_000_000L - ((frames - 1) * nsPerFrame).toLong()
        }

        for (k in 0 until frames) {
            var sum = 0f
            if (bytesPerSample == 2) repeat(channels) { sum += data.short / 32768f }
            else repeat(channels) { sum += data.float }
            analyzer.push(sum / channels)
            if (++sinceLast >= interval) {
                sinceLast = 0
                val db = analyzer.computeDb() ?: continue
                val wave = if (AudioSpectrum.wantWave) analyzer.waveform() else null
                val frame = bands.analyse(db, sampleRate.toFloat() / FFT_SIZE, wave)
                val dueNs = startNs + (k * nsPerFrame).toLong()
                AudioSpectrum.publishAt(dueNs, frame)
            }
        }
    }

    private companion object {
        const val FFT_SIZE = 2048
    }
}
