package com.pottyfi.desktop.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pottyfi.desktop.art.Artwork
import com.pottyfi.desktop.ui.CollectionRef
import com.pottyfi.desktop.ui.theme.Sizes
import com.pottyfi.desktop.ui.theme.Space
import com.pottyfi.desktop.art.PlaylistMosaic
import com.pottyfi.shared.subsonic.Album
import com.pottyfi.shared.subsonic.Artist
import com.pottyfi.shared.subsonic.Playlist

/**
 * The library: playlists, albums and artists, as three tabs.
 *
 * The phone shows these in a scrolling column with a row of "recently added" on top,
 * because it has one column's width to work with. A 1180dp window does not need the
 * compromise - the grid gets the whole page and fits six or seven covers across, which
 * is the point of having built this at all.
 */
@Composable
fun LibraryScreen(
    model: LibraryModel,
    tab: LibraryTab,
    onSelectTab: (LibraryTab) -> Unit,
    onOpen: (CollectionRef) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by model.state.collectAsState()
    val photos by model.artistPhotos.collectAsState()

    // The sidebar owns which tab is showing, so the screen is told rather than
    // deciding - that is what makes Back from an album return to the right grid.
    LaunchedEffect(tab) { model.selectTab(tab) }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.xxl, vertical = Space.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.lg),
        ) {
            Text(tab.label, style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.weight(1f))
            SearchField(
                value = state.playlistQuery,
                onValueChange = model::onQueryChange,
                placeholder = "Filter ${tab.label.lowercase()}",
            )
            if (state.refreshing) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            } else {
                IconButton(onClick = model::refresh) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh")
                }
            }
        }

        if (state.offline) {
            OfflineBanner(onRetry = model::refresh)
        }

        state.error?.let { message ->
            if (!state.hasContent) {
                ServerUnreachable(message, onRetry = model::refresh)
                return@Column
            }
        }

        if (state.loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Column
        }

        when (tab) {
            LibraryTab.Playlists -> PlaylistGrid(
                playlists = state.ownPlaylists,
                covers = state.playlistCovers,
                onOpen = { onOpen(CollectionRef.OfPlaylist(it.id, it.name)) },
            )
            LibraryTab.Albums -> AlbumGrid(
                albums = state.visibleAlbums,
                artwork = state.artworkUrls,
                onOpen = { onOpen(CollectionRef.OfAlbum(it.id, it.name)) },
            )
            LibraryTab.Artists -> ArtistGrid(
                artists = state.visibleArtists,
                photos = photos,
                onRequestPhoto = model::requestArtistPhoto,
                onOpen = { onOpen(CollectionRef.OfArtist(it.name)) },
            )
        }
    }
}

/**
 * Grids are sized by minimum cell width, not a column count.
 *
 * A window that can be dragged from half-screen to 4K has no single right number of
 * columns; Adaptive picks as many as fit and the covers stay the size they should be.
 */
private val ALBUM_CELL = Sizes.albumCell
private val ARTIST_CELL = Sizes.artistCell

/**
 * Grid padding plus each cell's own [Space.sm] inset lands the first cover exactly
 * under the screen title (32dp). It used to be 20 + 8 = 28, a 4dp jog nobody could
 * name but everybody could see.
 */
private val GRID_PADDING = PaddingValues(
    start = Space.xl, end = Space.xl, top = Space.xs, bottom = Space.xxl,
)

@Composable
private fun AlbumGrid(
    albums: List<Album>,
    artwork: Map<String, String>,
    onOpen: (Album) -> Unit,
) {
    if (albums.isEmpty()) {
        EmptyNote("No albums match.")
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(ALBUM_CELL),
        contentPadding = GRID_PADDING,
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        items(albums, key = { it.id }) { album ->
            Column(
                modifier = Modifier
                    .clip(MaterialTheme.shapes.medium)
                    .clickable { onOpen(album) }
                    .padding(8.dp),
            ) {
                Artwork(
                    url = artwork[album.id],
                    fallback = Icons.Rounded.Album,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(MaterialTheme.shapes.medium),
                )
                Spacer(Modifier.height(8.dp))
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
 * One artist per cell: a round photo with the name under it.
 *
 * Navidrome's own artist art is deliberately ignored - for this library it is Last.fm's
 * placeholder star, identical for all 544 of them. The real photo comes from Deezer,
 * requested as the cell first composes and cached, so each artist costs one lookup ever
 * and none are fetched up front. The initial sits behind the photo rather than instead
 * of it, so an artist with no picture still reads as a deliberate avatar.
 */
@Composable
private fun ArtistGrid(
    artists: List<Artist>,
    photos: Map<String, String>,
    onRequestPhoto: (Artist) -> Unit,
    onOpen: (Artist) -> Unit,
) {
    if (artists.isEmpty()) {
        EmptyNote("No artists match.")
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(ARTIST_CELL),
        contentPadding = GRID_PADDING,
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        items(artists, key = { it.name.lowercase() }) { artist ->
            LaunchedEffect(artist.name) { onRequestPhoto(artist) }

            Column(
                modifier = Modifier
                    .clip(MaterialTheme.shapes.medium)
                    .clickable { onOpen(artist) }
                    .padding(horizontal = Space.sm, vertical = Space.md),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    // A muted disc, not primaryContainer: 544 saturated discs in the
                    // accent colour shouted over the few real photos that had loaded.
                    Text(
                        artist.name.trim().take(1).uppercase().ifBlank { "?" },
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    photos[artist.name.trim().lowercase()]?.let { url ->
                        // Transparent placeholder: the initial is already drawn
                        // behind this, and covering it with a flat disc until the
                        // photo lands looks worse than no photo at all.
                        Artwork(
                            url = url,
                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                            placeholder = Color.Transparent,
                        )
                    }
                }
                Spacer(Modifier.height(Space.md))
                Text(
                    artist.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun PlaylistGrid(
    playlists: List<Playlist>,
    covers: Map<String, List<String>>,
    onOpen: (Playlist) -> Unit,
) {
    if (playlists.isEmpty()) {
        EmptyNote("No playlists match.")
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(ALBUM_CELL),
        contentPadding = GRID_PADDING,
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        items(playlists, key = { it.id }) { playlist ->
            Column(
                modifier = Modifier
                    .clip(MaterialTheme.shapes.medium)
                    .clickable { onOpen(playlist) }
                    .padding(8.dp),
            ) {
                PlaylistMosaic(
                    covers = covers[playlist.id].orEmpty(),
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    playlist.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${playlist.songCount} tracks",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, style = MaterialTheme.typography.bodySmall) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodySmall,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.width(260.dp).then(com.pottyfi.desktop.ui.TypingTarget),
    )
}

@Composable
private fun OfflineBanner(onRetry: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            Icons.Rounded.CloudOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Text(
            "Showing the last known library — the server didn't answer.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onRetry) { Text("Retry") }
    }
}

@Composable
private fun ServerUnreachable(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(40.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Rounded.CloudOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(40.dp),
        )
        Text("Can't reach the server", style = MaterialTheme.typography.titleMedium)
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        TextButton(onClick = onRetry) { Text("Try again") }
    }
}

@Composable
private fun EmptyNote(text: String) {
    Box(Modifier.fillMaxSize().padding(40.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
