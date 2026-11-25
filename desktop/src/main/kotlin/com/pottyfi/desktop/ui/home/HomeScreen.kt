package com.pottyfi.desktop.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pottyfi.desktop.art.Artwork
import com.pottyfi.desktop.art.PlaylistMosaic
import com.pottyfi.desktop.ui.CollectionRef
import com.pottyfi.desktop.ui.library.LibraryModel
import com.pottyfi.desktop.ui.onHover
import com.pottyfi.desktop.ui.theme.Sizes
import com.pottyfi.desktop.ui.theme.Space
import com.pottyfi.desktop.ui.theme.AppTheme
import com.pottyfi.desktop.ui.theme.toColor
import com.pottyfi.shared.subsonic.Album
import com.pottyfi.shared.subsonic.Playlist
import java.time.LocalTime

/**
 * The first thing you see.
 *
 * Opening on a wall of 800 albums is not welcoming, it is a filing cabinet. This is
 * the handful of things actually worth one click: what you play most, what you played
 * last, and what has just landed on the server. Everything else is two clicks away in
 * the sidebar, which is the right distance for it.
 */
@Composable
fun HomeScreen(
    model: LibraryModel,
    onOpen: (CollectionRef) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by model.state.collectAsState()
    val palette = AppTheme.palette

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            // The tint at the top is the same trick the detail hero uses: the page
            // starts in the palette's colour and settles into the background, so the
            // window has a top rather than being a flat slab.
            .background(
                Brush.verticalGradient(
                    0f to palette.mid.toColor().copy(alpha = 0.20f),
                    0.28f to MaterialTheme.colorScheme.background,
                )
            ),
        contentPadding = PaddingValues(bottom = 36.dp),
    ) {
        item { Greeting() }

        val shortcuts = state.visiblePlaylists.take(6)
        if (shortcuts.isNotEmpty()) {
            item {
                ShortcutGrid(
                    playlists = shortcuts,
                    covers = state.playlistCovers,
                    onOpen = { onOpen(CollectionRef.OfPlaylist(it.id, it.name)) },
                )
            }
        }

        val recentAlbums = state.recentAlbumsForRail()
        if (recentAlbums.size >= 3) {
            item { SectionTitle("Pick up where you left off") }
            item {
                AlbumRail(
                    albums = recentAlbums,
                    artwork = state.artworkUrls,
                    onOpen = { onOpen(CollectionRef.OfAlbum(it.id, it.name)) },
                )
            }
        }

        if (state.newestAlbums.isNotEmpty()) {
            item { SectionTitle("Recently added") }
            item {
                AlbumRail(
                    albums = state.newestAlbums.take(12),
                    artwork = state.artworkUrls,
                    onOpen = { onOpen(CollectionRef.OfAlbum(it.id, it.name)) },
                )
            }
        }

        val favourites = state.visibleAlbums.take(12)
        if (favourites.isNotEmpty()) {
            item { SectionTitle("From your library") }
            item {
                AlbumRail(
                    albums = favourites,
                    artwork = state.artworkUrls,
                    onOpen = { onOpen(CollectionRef.OfAlbum(it.id, it.name)) },
                )
            }
        }

        if (!state.hasContent && !state.loading) {
            item {
                Box(Modifier.fillMaxWidth().padding(60.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "Nothing here yet. Check the server settings.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** "Good evening" - the clock, not the server. */
@Composable
private fun Greeting() {
    val hour = remember { LocalTime.now().hour }
    val greeting = when (hour) {
        in 0..4 -> "Still up?"
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        else -> "Good evening"
    }
    Text(
        greeting,
        style = MaterialTheme.typography.headlineLarge,
        modifier = Modifier.padding(start = Space.xxl, top = Space.xxl, bottom = Space.lg),
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(start = Space.xxl, top = Space.section, bottom = Space.md),
    )
}

/**
 * The wide tiles at the top: art on the left, name on the right.
 *
 * Two rows of three, because this shape only works when there are few of them - it is
 * the "you obviously want one of these" row, and six is already generous.
 */
@Composable
private fun ShortcutGrid(
    playlists: List<Playlist>,
    covers: Map<String, List<String>>,
    onOpen: (Playlist) -> Unit,
) {
    // Column count comes from the width actually available, not a guess: the number
    // that fits at 1240px is wrong at half-screen and wrong again maximised.
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 32.dp)) {
        val columns = ((maxWidth + 10.dp) / 290.dp).toInt().coerceIn(1, 3)
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        playlists.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                row.forEach { playlist ->
                    ShortcutTile(
                        playlist = playlist,
                        covers = covers[playlist.id].orEmpty(),
                        onOpen = { onOpen(playlist) },
                        modifier = Modifier.weight(1f),
                    )
                }
                // Keeps a short last row aligned with the one above instead of
                // stretching two tiles across the whole width.
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    }
}

@Composable
private fun ShortcutTile(
    playlist: Playlist,
    covers: List<String>,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var hovered by remember { mutableStateOf(false) }
    Surface(
        color = if (hovered) MaterialTheme.colorScheme.surfaceContainerHigh
        else MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.small,
        modifier = modifier.height(64.dp).onHover { hovered = it }.clickable(onClick = onOpen),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlaylistMosaic(covers = covers, modifier = Modifier.size(64.dp))
            Text(
                playlist.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            )
            if (hovered) {
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    shape = CircleShape,
                    modifier = Modifier.padding(end = 12.dp),
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(30.dp).padding(5.dp),
                    )
                }
            }
        }
    }
}

/** A horizontal row of covers. */
@Composable
private fun AlbumRail(
    albums: List<Album>,
    artwork: Map<String, String>,
    onOpen: (Album) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = Space.xl),
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        items(albums, key = { it.id }) { album ->
            var hovered by remember { mutableStateOf(false) }
            Column(
                modifier = Modifier
                    .width(Sizes.railCard)
                    .clip(MaterialTheme.shapes.medium)
                    .background(
                        if (hovered) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                        else androidx.compose.ui.graphics.Color.Transparent
                    )
                    .onHover { hovered = it }
                    .clickable { onOpen(album) }
                    .padding(Space.sm),
            ) {
                Box {
                    Artwork(
                        url = artwork[album.id],
                        fallback = Icons.Rounded.Album,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .shadow(if (hovered) 16.dp else 0.dp, MaterialTheme.shapes.small, clip = false)
                            .clip(MaterialTheme.shapes.small),
                    )
                    // Rises out of the bottom-right corner on hover, the way every
                    // music app does it - it reads as "this tile is a button".
                    if (hovered) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            shape = CircleShape,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp)
                                .shadow(10.dp, CircleShape),
                        ) {
                            Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(40.dp).padding(8.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(Space.sm))
                Text(
                    album.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    album.artist.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * The albums behind the most recently played songs, newest first.
 *
 * Falls back to a stub built from the song's own tags when the album is not in the
 * library list - a track can be played from search before the paged album fetch has
 * finished, and a missing row should not punch a hole in the rail.
 */
private fun com.pottyfi.shared.data.LibraryUiState.recentAlbumsForRail(): List<Album> =
    recentSongs
        .mapNotNull { song -> song.albumId?.let { it to song } }
        .distinctBy { it.first }
        .take(12)
        .mapNotNull { (albumId, song) ->
            allAlbums.firstOrNull { it.id == albumId }
                ?: Album(id = albumId, name = song.album.orEmpty(), artist = song.artist)
                    .takeIf { it.name.isNotBlank() }
        }
