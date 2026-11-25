package com.pottyfi.app.ui.theme

import android.graphics.Bitmap
import androidx.core.graphics.get
import com.pottyfi.shared.theme.Palette
import com.pottyfi.shared.theme.AmbientPalette as SharedAmbient

/**
 * Reads the cover's pixels; the colour thinking happens in :shared.
 *
 * This used to use androidx.palette, which the desktop has no equivalent of - so the
 * eleven-role derivation moved into [SharedAmbient] where both apps run the same
 * arithmetic, and only "get the pixels out of a Bitmap" stays here.
 */
object AmbientPalette {

    /** Shown in the picker and written to disk as the chosen "palette". */
    const val NAME = SharedAmbient.NAME

    /**
     * Derive a palette, or null if the cover has nothing usable in it.
     *
     * The bitmap must be a software bitmap - see `AmbientThemeEffect`, which disables
     * hardware bitmaps precisely because their pixels cannot be read back.
     */
    fun from(bitmap: Bitmap): Palette? {
        val pixels = runCatching { bitmap.sampled() }.getOrNull() ?: return null
        return SharedAmbient.fromPixels(pixels)
    }

    /**
     * A grid of samples rather than every pixel.
     *
     * The hue vote wants a representative sample; reading a full-size cover is orders
     * of magnitude more work for the same answer.
     */
    private fun Bitmap.sampled(target: Int = 64): IntArray {
        val stepX = (width / target).coerceAtLeast(1)
        val stepY = (height / target).coerceAtLeast(1)
        val out = ArrayList<Int>((width / stepX + 1) * (height / stepY + 1))
        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                out.add(this[x, y])
                x += stepX
            }
            y += stepY
        }
        return out.toIntArray()
    }
}
