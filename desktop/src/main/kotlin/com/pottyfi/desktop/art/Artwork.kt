package com.pottyfi.desktop.art

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.pottyfi.desktop.DesktopServices

/**
 * One picture, loaded off the UI thread and faded in.
 *
 * Keyed on the *stable* cover key rather than the URL, so a cover already loaded is not
 * reloaded when the resolved host changes - see [CoverArtLoader] for why that matters.
 */
@Composable
fun Artwork(
    url: String?,
    modifier: Modifier = Modifier,
    fallback: ImageVector? = null,
    contentScale: ContentScale = ContentScale.Crop,
    /**
     * What to paint while there is no bitmap.
     *
     * Transparent when the caller has already drawn something worth seeing underneath
     * - the artist grid puts the initial behind the photo, and an opaque placeholder
     * covered it with a flat disc for every artist whose picture had not arrived yet.
     */
    placeholder: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
) {
    var bitmap by remember(stableKey(url) ?: url) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(stableKey(url) ?: url) {
        bitmap = DesktopServices.coverArt.load(url)
    }

    // Fading in is not decoration: a grid of 40 covers pops in over a second or two as
    // each lands, and without it the whole page flickers.
    val fade by animateFloatAsState(
        targetValue = if (bitmap != null) 1f else 0f,
        animationSpec = tween(220),
        label = "artwork-fade",
    )

    Box(
        modifier = modifier.background(placeholder),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap == null && fallback != null) {
            Icon(
                fallback,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxSize(0.4f),
            )
        }
        bitmap?.let { image ->
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize().alpha(fade),
            )
        }
    }
}

/**
 * A playlist's cover, built from the album art of the songs actually in it.
 *
 * Playlists have no artwork of their own worth showing, so this stitches the first four
 * songs' covers into a tile, in playlist order.
 *
 * The phone's version used to shuffle a wider pool on every launch. That looked good,
 * but the four it landed on were rarely the four already cached, so the library spent
 * each open refetching its own artwork. A fixed four is cached once and stays instant.
 */
@Composable
fun PlaylistMosaic(
    covers: List<String>,
    modifier: Modifier = Modifier,
) {
    if (covers.isEmpty()) {
        Box(
            modifier = modifier
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.PlaylistPlay,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(40.dp),
            )
        }
        return
    }

    // Always the same four, in playlist order, so they stay cache hits.
    val tiles = remember(covers) { covers.take(4) }

    Box(modifier = modifier.clip(MaterialTheme.shapes.medium)) {
        if (tiles.size == 1) {
            Artwork(tiles[0], Modifier.fillMaxSize())
        } else {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    Artwork(tiles.getOrNull(0), Modifier.weight(1f).fillMaxSize())
                    Artwork(tiles.getOrNull(1) ?: tiles[0], Modifier.weight(1f).fillMaxSize())
                }
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    Artwork(tiles.getOrNull(2) ?: tiles[0], Modifier.weight(1f).fillMaxSize())
                    Artwork(
                        tiles.getOrNull(3) ?: tiles.getOrNull(1) ?: tiles[0],
                        Modifier.weight(1f).fillMaxSize(),
                    )
                }
            }
        }
    }
}
