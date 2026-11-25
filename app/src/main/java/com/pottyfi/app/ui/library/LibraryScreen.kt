package com.pottyfi.app.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import com.pottyfi.app.core.ServiceLocator
import com.pottyfi.shared.subsonic.Album
import com.pottyfi.shared.subsonic.Artist
import com.pottyfi.shared.subsonic.Playlist
import com.pottyfi.shared.subsonic.Song
import com.pottyfi.app.ui.components.ShimmerBox

/** Stable list key, so focusing the search field can find its row index. */
private const val PLAYLIST_SEARCH_KEY = "playlist-search"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onOpenArtist: (Artist) -> Unit,
    // Owned by the caller so it survives opening an album or artist — see LibraryTab.
    selectedTab: LibraryTab,
    onSelectTab: (LibraryTab) -> Unit,
    modifier: Modifier = Modifier,
    // Hoisted by the caller so scroll position survives opening a playlist — this
    // composable leaves composition entirely while a collection is on screen, which
    // would otherwise reset it to the top on the way back.
    listState: LazyListState = rememberLazyListState(),
    viewModel: LibraryViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val libraryTab = selectedTab

    // Coming back to the app after connecting Tailscale should just work.
    LifecycleResumeEffect(Unit) {
        viewModel.refreshIfStale()
        onPauseOrDispose { }
    }

    if (state.error != null && state.playlists.isEmpty()) {
        ServerUnreachable(message = state.error!!, onRetry = { viewModel.refresh() }, modifier = modifier)
        return
    }

    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = { viewModel.refresh(pullToRefresh = true) },
        modifier = modifier.fillMaxSize(),
    ) {
    LazyColumn(
        state = listState,
        // Without imePadding the grid keeps its full height and the matches render
        // underneath the keyboard, so you have to dismiss it to see what you searched for.
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(
                text = "Library",
                style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.padding(start = 20.dp, top = 24.dp, bottom = 8.dp),
            )
        }

        if (state.offline) {
            item { OfflineBanner(onRetry = { viewModel.refresh() }) }
        }

        // Every playlist now lives in the grid at the bottom, so the top row is only
        // worth the space when it says something that grid does not.
        if (state.recentPlaylists.isNotEmpty()) {
            item { RowHeader("Recently played playlists") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.recentPlaylists, key = { it.id }) { playlist ->
                        PlaylistCard(
                            playlist = playlist,
                            covers = state.playlistCovers[playlist.id].orEmpty(),
                            onClick = { onOpenPlaylist(playlist) },
                        )
                    }
                }
            }
        }

        if (state.recentSongs.isNotEmpty()) {
            item { RowHeader("Recently played") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.recentSongs.take(20), key = { "recent-" + it.id }) { song ->
                        RecentSongCard(
                            song = song,
                            artworkUrl = state.artworkUrls[song.id],
                            onClick = { viewModel.playRecent(song) },
                        )
                    }
                }
            }
        }

        item { RowHeader("Recently added") }
        item {
            if (state.loading) {
                PlaceholderRow(itemWidth = 150.dp, itemHeight = 190.dp)
            } else {
                AlbumRow(state.newestAlbums, state.artworkUrls, onOpenAlbum)
            }
        }

        if (state.recentAlbums.isNotEmpty()) {
            item { RowHeader("Albums on rotation") }
            item { AlbumRow(state.recentAlbums, state.artworkUrls, onOpenAlbum) }
        }

        if (state.playlists.isNotEmpty()) {
            // One section, two tabs. An album arrives as a download-made playlist named
            // after the record, so it is the same kind of object as a playlist - it just
            // should not be mixed in among the ones you made yourself.
            item {
                LibraryTabs(
                    selected = libraryTab,
                    playlistCount = state.ownPlaylists.size,
                    albumCount = state.allAlbums.count { it.songCount > 1 },
                    artistCount = state.mergedArtists.size,
                    onSelect = onSelectTab,
                )
            }
            item(key = PLAYLIST_SEARCH_KEY) {
                PlaylistSearchField(
                    query = state.playlistQuery,
                    total = when (libraryTab) {
                        LibraryTab.Albums -> state.allAlbums.count { a -> a.songCount > 1 }
                        LibraryTab.Artists -> state.mergedArtists.size
                        LibraryTab.Playlists -> state.ownPlaylists.size
                    },
                    noun = libraryTab.label.lowercase(),
                    onQueryChange = viewModel::onPlaylistQueryChange,
                    onFocused = {
                        // Park the field at the top so the whole grid below it sits in the
                        // space the keyboard leaves, instead of starting off-screen.
                        scope.launch {
                            val index = listState.layoutInfo.visibleItemsInfo
                                .firstOrNull { it.key == PLAYLIST_SEARCH_KEY }?.index
                            if (index != null) listState.animateScrollToItem(index)
                        }
                    },
                )
            }

            // Albums and Artists have their own grids below; this one is playlists.
            val visible = if (libraryTab == LibraryTab.Playlists) state.ownPlaylists
            else emptyList()
            val artistsVisible = state.visibleArtists

            val nothingToShow = when (libraryTab) {
                LibraryTab.Playlists -> visible.isEmpty()
                LibraryTab.Albums -> state.visibleAlbums.isEmpty()
                LibraryTab.Artists -> artistsVisible.isEmpty()
            }
            if (nothingToShow) {
                item {
                    Text(
                        text = if (state.playlistQuery.isBlank()) {
                            when (libraryTab) {
                                LibraryTab.Albums -> "No albums yet. Downloading one files its tracks here."
                                LibraryTab.Artists -> "No artists yet."
                                LibraryTab.Playlists -> "No playlists yet."
                            }
                        } else {
                            val what = when (libraryTab) {
                                LibraryTab.Albums -> "album"
                                LibraryTab.Artists -> "artist"
                                LibraryTab.Playlists -> "playlist"
                            }
                            "No $what matching \"${state.playlistQuery}\"."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                    )
                }
            }

            // Two per row, emitted as chunks: a LazyVerticalGrid cannot nest inside a
            // LazyColumn, and chunking keeps rows lazy instead of measuring all 42.
            items(
                items = visible.chunked(2),
                // The tab is part of the key: without it the two lists would share
                // keys and Compose would reuse a playlist cell for an album one.
                key = { pair -> libraryTab.name + "-" + pair.joinToString("-") { it.id } },
            ) { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    pair.forEach { playlist ->
                        PlaylistGridCell(
                            playlist = playlist,
                            covers = state.playlistCovers[playlist.id].orEmpty(),
                            onClick = { onOpenPlaylist(playlist) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    // An odd count must not stretch the last cell across the whole row.
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            // Three to a row: a round picture needs less width than an album tile, and
            // two per row left each one comically large.
            if (libraryTab == LibraryTab.Artists) {
                items(
                    items = artistsVisible.chunked(3),
                    key = { row -> "artist-" + row.joinToString("-") { it.id } },
                ) { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        row.forEach { artist ->
                            ArtistGridCell(
                                artist = artist,
                                onClick = { onOpenArtist(artist) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        // Short final rows must not stretch their cells.
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }

            // Real albums, two to a row.
            if (libraryTab == LibraryTab.Albums) {
                items(
                    items = state.visibleAlbums.chunked(2),
                    key = { row -> "album-" + row.joinToString("-") { it.id } },
                ) { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        row.forEach { album ->
                            AlbumGridCell(
                                album = album,
                                artworkUrl = state.artworkUrls[album.id],
                                onClick = { onOpenAlbum(album) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
    }
}

/**
 * Full-width playlist row for browsing the whole set, rather than scrolling a carousel
 * sideways to find one.
 */
/** One album in the grid: square art, title, artist. */
@Composable
private fun AlbumGridCell(
    album: Album,
    artworkUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            if (artworkUrl != null) {
                AsyncImage(
                    model = artworkUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.size(6.dp))
        Text(
            text = album.name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = album.artist.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * One artist: a round picture with the name under it, three to a row.
 *
 * The initial sits behind the image rather than instead of it, so an artist Navidrome
 * has no picture for still reads as a deliberate avatar instead of an empty circle.
 */
@Composable
private fun ArtistGridCell(
    artist: Artist,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Navidrome's own artist art is deliberately ignored: for this library it is
    // Last.fm's placeholder star, identical for all 544. The real photo comes from
    // Deezer, resolved as the cell scrolls into view and cached on disk, so each
    // artist costs one request ever and none are fetched up front.
    var shown by remember(artist.id) {
        mutableStateOf(ServiceLocator.artistImages.cached(artist.name))
    }
    LaunchedEffect(artist.id) {
        if (!ServiceLocator.artistImages.isResolved(artist.name)) {
            shown = ServiceLocator.artistImages.resolve(artist.name)
        }
    }
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = artist.name.trim().take(1).uppercase().ifBlank { "?" },
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            if (shown != null) {
                AsyncImage(
                    model = shown,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                )
            }
        }
        Spacer(Modifier.size(8.dp))
        Text(
            text = artist.name,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PlaylistGridCell(
    playlist: Playlist,
    covers: List<String>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) {
        PlaylistMosaic(
            covers = covers,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
        )
        Text(
            text = playlist.name,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            text = "${playlist.songCount} songs",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * The three ways into the bottom section.
 *
 * Hoisted out of this file because the caller has to own the selection: this composable
 * leaves composition entirely while an album or artist is open, so a `remember` here
 * would reset to Playlists every time you came back.
 */
enum class LibraryTab(val label: String) {
    Playlists("Playlists"),
    Albums("Albums"),
    Artists("Artists"),
}

/**
 * Switches the bottom section between your playlists and the records that arrived as
 * downloads. Both are Subsonic playlists underneath - an album download files its
 * tracks into a playlist named after the record - so they share the grid below and
 * only the source list changes.
 */
@Composable
private fun LibraryTabs(
    selected: LibraryTab,
    playlistCount: Int,
    albumCount: Int,
    artistCount: Int,
    onSelect: (LibraryTab) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LibraryTab.entries.forEach { tab ->
            val count = when (tab) {
                LibraryTab.Albums -> albumCount
                LibraryTab.Artists -> artistCount
                LibraryTab.Playlists -> playlistCount
            }
            FilterChip(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                shape = MaterialTheme.shapes.large,
                label = {
                    Text(
                        text = "${tab.label}  $count",
                        fontWeight = if (tab == selected) FontWeight.Bold else FontWeight.Normal,
                    )
                },
            )
        }
    }
}

/** Filters the grid below it. Local to this screen — the Search tab searches songs. */
@Composable
private fun PlaylistSearchField(
    query: String,
    total: Int,
    /** What is being searched, so the hint reads "Search 4 albums" on the Albums tab. */
    noun: String = "playlists",
    onQueryChange: (String) -> Unit,
    onFocused: () -> Unit = {},
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        shape = MaterialTheme.shapes.large,
        placeholder = { Text("Search $total $noun") },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Clear")
                }
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .onFocusChanged { if (it.isFocused) onFocused() },
    )
}

/**
 * Shown when the server can't be reached but a snapshot exists — the library is still
 * browsable, and anything pinned still plays.
 */
@Composable
private fun OfflineBanner(onRetry: () -> Unit) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(22.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Offline",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    text = "Showing your saved library. Downloads still play.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                )
            }
            TextButton(onClick = onRetry) { Text("Retry") }
        }
    }
}

@Composable
private fun RowHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 10.dp),
    )
}

/** Square art, title, artist — a tap resumes the history from that point. */
@Composable
private fun RecentSongCard(song: Song, artworkUrl: String?, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(120.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) {
        Artwork(
            url = artworkUrl,
            fallback = Icons.Rounded.MusicNote,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
        )
        Text(
            text = song.title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            text = song.artist.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AlbumRow(
    albums: List<Album>,
    artwork: Map<String, String>,
    onOpen: (Album) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(albums, key = { it.id }) { album ->
            AlbumCard(album = album, artworkUrl = artwork[album.id], onClick = { onOpen(album) })
        }
    }
}

@Composable
private fun AlbumCard(album: Album, artworkUrl: String?, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(150.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) {
        Artwork(
            url = artworkUrl,
            fallback = Icons.Rounded.Album,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
        )
        Text(
            text = album.name,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            text = album.artist.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PlaylistCard(playlist: Playlist, covers: List<String>, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(150.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) {
        PlaylistMosaic(
            covers = covers,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
        )
        Text(
            text = playlist.name,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            text = "${playlist.songCount} songs",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun Artwork(
    url: String?,
    fallback: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    /** Rounded everywhere else; the full player passes a square. */
    shape: androidx.compose.ui.graphics.Shape = MaterialTheme.shapes.medium,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (url == null) {
            Icon(
                fallback,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(32.dp),
            )
        } else {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun PlaceholderRow(itemWidth: androidx.compose.ui.unit.Dp, itemHeight: androidx.compose.ui.unit.Dp) {
    Row(
        modifier = Modifier.padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(3) {
            ShimmerBox(
                modifier = Modifier
                    .width(itemWidth)
                    .height(itemHeight)
                    .clip(MaterialTheme.shapes.medium)
            )
        }
    }
}

@Composable
private fun ServerUnreachable(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(30.dp),
            )
        }
        Text(
            text = "Can't reach your server",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
        Button(
            onClick = onRetry,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.padding(top = 20.dp),
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("  Try again")
        }
    }
}
