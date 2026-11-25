package com.pottyfi.app.ui.library

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

/**
 * A playlist's cover, built from the album art of the songs actually in it.
 *
 * Playlists have no artwork of their own worth showing, so this stitches the first four
 * songs' covers into a tile, in playlist order.
 *
 * It used to shuffle a wider pool on every launch. That looked good, but the four it
 * landed on were rarely the four already in Coil's cache, so the library spent each
 * open refetching its own artwork. A fixed four is cached once and stays instant.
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
    val shown = remember(covers) { covers.take(4) }

    Crossfade(
        targetState = shown,
        animationSpec = tween(900),
        label = "mosaic",
        modifier = modifier.clip(MaterialTheme.shapes.medium),
    ) { tiles ->
        when (tiles.size) {
            1 -> Tile(tiles[0], Modifier.fillMaxSize())
            else -> Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    Tile(tiles.getOrNull(0), Modifier.weight(1f).fillMaxSize())
                    Tile(tiles.getOrNull(1) ?: tiles[0], Modifier.weight(1f).fillMaxSize())
                }
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    Tile(tiles.getOrNull(2) ?: tiles[0], Modifier.weight(1f).fillMaxSize())
                    Tile(tiles.getOrNull(3) ?: tiles.getOrNull(1) ?: tiles[0], Modifier.weight(1f).fillMaxSize())
                }
            }
        }
    }
}

@Composable
private fun Tile(url: String?, modifier: Modifier) {
    Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

