package com.pottyfi.shared.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Raw PCM in, spectrum bands out - in the same shape JavaFX's analyser reports on the
 * desktop: [bands] linear-frequency bands, each 0..1 on a dB scale from [floorDb] to 0.
 * Matching that shape is what lets both apps feed one [AudioReactor] with one tuning.
 *
 * Mono samples are pushed as they're decoded; [compute] runs a Hann-windowed FFT over
 * the most recent [fftSize] of them. Not thread-safe - one producer thread.
 */
class SpectrumAnalyzer(
    val bands: Int = 128,
    val fftSize: Int = 2048,
    private val floorDb: Float = -60f,
) {
    init {
        require(fftSize and (fftSize - 1) == 0) { "fftSize must be a power of two" }
        require((fftSize / 2) % bands == 0) { "bands must divide fftSize / 2" }
    }

    private val window = FloatArray(fftSize) { 0.5f - 0.5f * cos(2.0 * PI * it / (fftSize - 1)).toFloat() }
    private val ring = FloatArray(fftSize)
    private var pos = 0
    private var filled = 0
    private val re = FloatArray(fftSize)
    private val im = FloatArray(fftSize)

    fun push(sample: Float) {
        ring[pos] = sample
        pos = (pos + 1) and (fftSize - 1)
        if (filled < fftSize) filled++
    }

    fun reset() {
        filled = 0
        pos = 0
    }

    /** Bands for the latest window, or null until a full window has been pushed. */
    fun compute(): FloatArray? {
        if (filled < fftSize) return null
        for (i in 0 until fftSize) {
            re[i] = ring[(pos + i) and (fftSize - 1)] * window[i]
            im[i] = 0f
        }
        fft(re, im)

        val perBand = (fftSize / 2) / bands
        // A full-scale sine through a Hann window peaks at fftSize / 4.
        val norm = fftSize / 4f
        return FloatArray(bands) { b ->
            var peak = 0f
            for (k in b * perBand until (b + 1) * perBand) {
                val mag = sqrt(re[k] * re[k] + im[k] * im[k]) / norm
                if (mag > peak) peak = mag
            }
            val db = 20f * log10(peak.coerceAtLeast(1e-9f))
            ((db - floorDb) / -floorDb).coerceIn(0f, 1f)
        }
    }

    /**
     * dB per FFT bin (fftSize / 2 of them, 0dB = a full-scale sine) for the latest
     * window, or null until one has been pushed. Feed to [LogBands].
     */
    fun computeDb(): FloatArray? {
        if (filled < fftSize) return null
        for (i in 0 until fftSize) {
            re[i] = ring[(pos + i) and (fftSize - 1)] * window[i]
            im[i] = 0f
        }
        fft(re, im)
        val norm = fftSize / 4f
        return FloatArray(fftSize / 2) { k ->
            val mag = sqrt(re[k] * re[k] + im[k] * im[k]) / norm
            20f * log10(mag.coerceAtLeast(1e-10f))
        }
    }

    /**
     * The latest [span] samples as [points] values, starting at a rising zero crossing
     * so successive snapshots line up - an oscilloscope "trigger". Without it the
     * waveform slides around every frame and reads as noise.
     */
    fun waveform(points: Int = 256, span: Int = 1024): FloatArray? {
        if (filled < fftSize || span * 2 > fftSize) return null
        val startOfWindow = pos // oldest sample in the ring
        fun at(i: Int) = ring[(startOfWindow + fftSize - span * 2 + i) and (fftSize - 1)]
        var trigger = 0
        for (i in 0 until span - 1) {
            if (at(i) <= 0f && at(i + 1) > 0f) { trigger = i; break }
        }
        val step = span.toFloat() / points
        return FloatArray(points) { at(trigger + (it * step).toInt()) }
    }

    /** In-place iterative radix-2 FFT. */
    private fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }
        var len = 2
        while (len <= n) {
            val angle = -2.0 * PI / len
            val wRe = cos(angle).toFloat()
            val wIm = sin(angle).toFloat()
            var start = 0
            while (start < n) {
                var curRe = 1f
                var curIm = 0f
                for (k in 0 until len / 2) {
                    val a = start + k
                    val b = a + len / 2
                    val tRe = re[b] * curRe - im[b] * curIm
                    val tIm = re[b] * curIm + im[b] * curRe
                    re[b] = re[a] - tRe
                    im[b] = im[a] - tIm
                    re[a] += tRe
                    im[a] += tIm
                    val nextRe = curRe * wRe - curIm * wIm
                    curIm = curRe * wIm + curIm * wRe
                    curRe = nextRe
                }
                start += len
            }
            len = len shl 1
        }
    }
}
