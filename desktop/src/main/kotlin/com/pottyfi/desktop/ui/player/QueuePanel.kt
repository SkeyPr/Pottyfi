package com.pottyfi.desktop.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pottyfi.desktop.DesktopServices
import com.pottyfi.desktop.art.Artwork
import com.pottyfi.desktop.ui.detail.asTrackLength
import com.pottyfi.desktop.ui.onHover

/**
 * What is lined up, as a panel down the right-hand side.
 *
 * A panel rather than a page, because the queue is something you glance at while
 * looking at something else - and on a desktop there is room for both.
 */
@Composable
fun QueuePanel(onClose: () -> Unit, modifier: Modifier = Modifier) {
    val player = DesktopServices.player
    val queue by player.queue.collectAsState()
    val listState = rememberLazyListState()

    // Artwork URLs need the resolved host, so they are built once per queue rather
    // than per row; the loader dedups the fetches anyway.
    var artwork by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(queue.queue.map { it.id }) {
        artwork = queue.queue.distinctBy { it.id }.mapNotNull { song ->
            val art = song.coverArt ?: song.albumId ?: return@mapNotNull null
            DesktopServices.repository.coverArtUrl(art, 200)?.let { song.id to it }
        }.toMap()
    }

    // Follow the playhead. A long queue otherwise leaves you scrolled to wherever you
    // last looked, which is never where the music is.
    LaunchedEffect(queue.index) {
        if (queue.index >= 0) {
            runCatching { listState.animateScrollToItem(queue.index.coerceAtLeast(0)) }
        }
    }

    Column(
        modifier = modifier
            .width(330.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Queue", style = MaterialTheme.typography.titleLarge)
            Box(Modifier.weight(1f))
            if (queue.queue.isNotEmpty()) {
                TextButton(onClick = player::clearQueue) { Text("Clear") }
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = "Close queue")
            }
        }

        if (queue.queue.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Nothing queued yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Column
        }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        ) {
            itemsIndexed(queue.queue, key = { i, song -> "$i-${song.id}" }) { index, song ->
                val isCurrent = index == queue.index
                var hovered by remember { mutableStateOf(false) }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .background(
                            if (hovered) MaterialTheme.colorScheme.surfaceContainerHigh
                            else Color.Transparent
                        )
                        .onHover { hovered = it }
                        .clickable { player.skipTo(index) }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Artwork(
                            url = artwork[song.id],
                            fallback = Icons.Rounded.Album,
                            modifier = Modifier.size(40.dp).clip(MaterialTheme.shapes.extraSmall),
                        )
                        if (hovered) {
                            Box(
                                Modifier.size(40.dp)
                                    .clip(MaterialTheme.shapes.extraSmall)
                                    .background(Color.Black.copy(alpha = 0.5f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }

                    Column(Modifier.weight(1f)) {
                        Text(
                            song.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                            color = if (isCurrent) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            song.artist.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    when {
                        // Hover turns the right-hand side into the controls for this
                        // row. There is no drag handle because a 330dp panel has no
                        // room for one; up/down does the same job in less space and
                        // is easier to hit.
                        hovered -> Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                            IconButton(
                                onClick = { player.move(index, index - 1) },
                                enabled = index > 0,
                                modifier = Modifier.size(26.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.KeyboardArrowUp,
                                    contentDescription = "Move up",
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            IconButton(
                                onClick = { player.move(index, index + 1) },
                                enabled = index < queue.queue.lastIndex,
                                modifier = Modifier.size(26.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Move down",
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            IconButton(
                                onClick = { player.removeAt(index) },
                                modifier = Modifier.size(26.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Remove from queue",
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }

                        isCurrent -> Icon(
                            Icons.Rounded.VolumeUp,
                            contentDescription = "Playing",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp),
                        )

                        else -> Text(
                            song.duration.asTrackLength(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
