package com.pottyfi.desktop.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.pottyfi.desktop.DesktopServices
import com.pottyfi.shared.theme.AmbientPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Repaints the app in the colours of whatever is playing.
 *
 * Does nothing unless the Ambient palette is selected, so the cost is only paid by
 * someone who asked for it. The cover is already in the artwork cache by the time this
 * runs - the now-playing bar drew it - so this is a cache hit and some arithmetic.
 */
@Composable
fun AmbientThemeEffect() {
    val queue by DesktopServices.player.queue.collectAsState()
    val song = queue.current

    LaunchedEffect(song?.id, AppTheme.isAmbient) {
        if (!AppTheme.isAmbient || song == null) return@LaunchedEffect

        val url = DesktopServices.repository.coverArtUrl(song.coverArt ?: song.albumId, 200)
        val bitmap = DesktopServices.coverArt.load(url) ?: return@LaunchedEffect

        val derived = withContext(Dispatchers.Default) {
            // Downsampled hard: the hue vote wants a representative sample, not every
            // pixel, and reading a 200px cover in full is a hundred times the work for
            // the same answer.
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.readPixels(pixels)
            AmbientPalette.fromPixels(pixels.everyNth(SAMPLE_STEP))
        }
        AppTheme.onAmbientArt(derived)
    }
}

/** Every nth pixel, which for a photograph is as good as all of them. */
private fun IntArray.everyNth(step: Int): IntArray {
    if (step <= 1 || size <= step) return this
    val out = IntArray(size / step)
    for (i in out.indices) out[i] = this[i * step]
    return out
}

private const val SAMPLE_STEP = 7
