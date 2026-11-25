package com.pottyfi.shared.audio

/**
 * A cover's three strongest colours, as ARGB ints, for the full player's aurora.
 *
 * Pixels vote into twelve hue buckets, weighted towards saturated, bright ones so a
 * black border or grey sky can't win. The top buckets' average colours are lifted a
 * little, since a glow in the cover's exact muddy mid-tones reads as dirt. A greyscale
 * cover stays grey-white rather than being handed a hue it doesn't have.
 *
 * Plain maths (no java.awt), so the phone can use it too.
 */
object CoverColors {
    fun dominant(pixels: IntArray, step: Int = 5): List<Int> {
        val bins = 12
        val weight = FloatArray(bins)
        val sumR = FloatArray(bins)
        val sumG = FloatArray(bins)
        val sumB = FloatArray(bins)
        val sumS = FloatArray(bins)
        val hsv = FloatArray(3)
        var i = 0
        while (i < pixels.size) {
            val p = pixels[i]
            i += step
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            toHsv(r, g, b, hsv)
            if (hsv[2] < 0.12f) continue
            val w = hsv[1] * hsv[1] * hsv[2] + 0.015f
            val bin = (hsv[0] * bins).toInt().coerceIn(0, bins - 1)
            weight[bin] += w
            sumR[bin] += r * w
            sumG[bin] += g * w
            sumB[bin] += b * w
            sumS[bin] += hsv[1] * w
        }
        return (0 until bins)
            .filter { weight[it] > 0f }
            .sortedByDescending { weight[it] }
            .take(3)
            .map { bin ->
                val w = weight[bin]
                toHsv((sumR[bin] / w).toInt(), (sumG[bin] / w).toInt(), (sumB[bin] / w).toInt(), hsv)
                val grey = sumS[bin] / w < 0.12f
                val sat = if (grey) hsv[1] else maxOf(hsv[1], 0.5f)
                val value = maxOf(hsv[2], 0.75f)
                fromHsv(hsv[0], sat, value)
            }
    }

    /** Hue 0..1, saturation 0..1, value 0..1. */
    private fun toHsv(r: Int, g: Int, b: Int, out: FloatArray) {
        val rf = r / 255f
        val gf = g / 255f
        val bf = b / 255f
        val max = maxOf(rf, gf, bf)
        val min = minOf(rf, gf, bf)
        val d = max - min
        val h = when {
            d == 0f -> 0f
            max == rf -> ((gf - bf) / d).let { if (it < 0) it + 6f else it } / 6f
            max == gf -> ((bf - rf) / d + 2f) / 6f
            else -> ((rf - gf) / d + 4f) / 6f
        }
        out[0] = h
        out[1] = if (max == 0f) 0f else d / max
        out[2] = max
    }

    private fun fromHsv(h: Float, s: Float, v: Float): Int {
        val hh = (h * 6f) % 6f
        val c = v * s
        val x = c * (1f - kotlin.math.abs(hh % 2f - 1f))
        val m = v - c
        val (r, g, b) = when (hh.toInt()) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        fun ch(f: Float) = ((f + m) * 255f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    }
}
