package com.pottyfi.app.ui.theme

import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import com.pottyfi.app.stableCoverKey

/**
 * Keeps the ambient palette in step with whatever is playing.
 *
 * Does nothing at all unless ambient mode is on, so the cost in every other mode is one
 * skipped effect per track change.
 *
 * Keyed on the track and on the cover's *stable* identity - never on the artwork URL
 * itself, since cover URLs carry a fresh auth salt and the host that answered, so the
 * same picture has endless URLs and keying on one would re-decode it constantly.
 *
 * Both keys are needed. On a cold start the player reports its restored track about a
 * second before its metadata arrives, so an effect keyed on the track alone ran once
 * with no artwork, bailed, and never ran again - leaving ambient mode stuck on the
 * random fallback palette until you happened to play a different song. Adding the
 * cover key means the effect runs again the moment the artwork actually shows up.
 */
@Composable
fun AmbientThemeEffect(trackId: String?, artworkUri: String?) {
    val context = LocalContext.current
    val ambient = AppTheme.isAmbient
    val coverKey = stableCoverKey(artworkUri)

    LaunchedEffect(trackId, coverKey, ambient) {
        if (!ambient || artworkUri.isNullOrBlank()) return@LaunchedEffect

        val request = ImageRequest.Builder(context)
            .data(artworkUri)
            // Palette reads pixels straight out of the bitmap, and a hardware bitmap has
            // none to read on the CPU side - it throws. This line is the whole reason
            // this is a separate loader call instead of reusing what the UI already has.
            .allowHardware(false)
            // 96px is plenty to find a dominant hue and keeps the decode cheap enough to
            // run on every track change.
            .size(96)
            .scale(Scale.FILL)
            .build()

        val result = runCatching { context.imageLoader.execute(request) }.getOrNull()
        val bitmap = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
            ?: return@LaunchedEffect

        // A cover with nothing usable in it leaves the previous palette alone, which
        // looks far better than snapping to grey for one track.
        AppTheme.onAmbientArt(AmbientPalette.from(bitmap))
    }
}
