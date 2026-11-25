package com.pottyfi.desktop.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pottyfi.desktop.DesktopServices
import com.pottyfi.desktop.art.Artwork
import com.pottyfi.desktop.ui.CollectionRef
import com.pottyfi.desktop.ui.detail.asTrackLength
import com.pottyfi.desktop.ui.onHover
import com.pottyfi.desktop.ui.theme.Space
import com.pottyfi.shared.data.LibraryUiState
import com.pottyfi.shared.subsonic.Artist
import com.pottyfi.shared.subsonic.Song

@Composable
fun SearchScreen(
    model: SearchModel,
    onOpen: (CollectionRef) -> Unit,
    modifier: Modifier = Modifier,
    /** The Artists grid's Deezer photos, lowercased name to URL; shared, not re-fetched. */
    artistPhotos: Map<String, String> = emptyMap(),
    onRequestPhoto: (Artist) -> Unit = {},
) {
    val state by model.state.collectAsState()
    // Navidrome returns credit strings ("Drake, 21 Savage"), so search showed the same
    // person three times. Same merge as the Artists grid; people the query actually
    // names come first, so "drake" doesn't lead with 21 Savage.
    val artists = remember(state.artists, state.query) {
        val merged = LibraryUiState(artists = state.artists).mergedArtists
        val needle = state.query.trim().lowercase()
        val (named, rest) = merged.partition { it.name.lowercase().contains(needle) }
        named + rest
    }
    val queue by DesktopServices.player.queue.collectAsState()
    val nowPlayingId = queue.current?.id
    val focus = remember { FocusRequester() }

    // The whole point of opening Search is to type, so the caret is already there.
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Column(modifier = modifier.fillMaxSize()) {
        OutlinedTextField(
            value = state.query,
            onValueChange = model::onQueryChange,
            placeholder = { Text("Songs, albums, artists…") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(onClick = { model.onQueryChange("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear")
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { }),
            shape = MaterialTheme.shapes.large,
            textStyle = MaterialTheme.typography.titleMedium,
            modifier = Modifier
                .padding(horizontal = Space.xxl, vertical = Space.xl)
                .width(560.dp)
                .focusRequester(focus)
                .then(com.pottyfi.desktop.ui.TypingTarget),
        )

        if (state.searching) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }

        if (state.query.isBlank()) {
            Hint()
            return@Column
        }

        if (!state.searching && state.isEmpty) {
            Text(
                "Nothing matching \"${state.query}\".\n" +
                    "The library is plain-text searchable only — try an artist or an exact title.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(40.dp),
            )
            return@Column
        }

        LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
            if (state.songs.isNotEmpty()) {
                item { SectionLabel("Songs") }
                items(state.songs, key = { "s-${it.id}" }) { song ->
                    SongRow(
                        song = song,
                        artworkUrl = state.artworkUrls[song.id],
                        isPlaying = song.id == nowPlayingId,
                        onPlay = { model.play(song) },
                        onPlayNext = { model.playNext(song) },
                        onEnqueue = { model.enqueue(song) },
                    )
                }
            }
            if (state.albums.isNotEmpty()) {
                item { SectionLabel("Albums") }
                items(state.albums, key = { "al-${it.id}" }) { album ->
                    ResultRow(
                        title = album.name,
                        subtitle = album.artist.orEmpty(),
                        artworkUrl = state.artworkUrls[album.id],
                        fallback = Icons.Rounded.Album,
                        round = false,
                        onClick = { onOpen(CollectionRef.OfAlbum(album.id, album.name)) },
                    )
                }
            }
            if (artists.isNotEmpty()) {
                item { SectionLabel("Artists") }
                items(artists, key = { "ar-${it.name.lowercase()}" }) { artist ->
                    LaunchedEffect(artist.name) { onRequestPhoto(artist) }
                    ResultRow(
                        title = artist.name,
                        subtitle = "Artist",
                        artworkUrl = artistPhotos[artist.name.trim().lowercase()],
                        fallback = Icons.Rounded.Person,
                        round = true,
                        onClick = { onOpen(CollectionRef.OfArtist(artist.name)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        // Row inset (xxl) + row padding (sm): the label starts where the artwork does.
        modifier = Modifier.padding(start = Space.xxl + Space.sm, top = Space.xl, bottom = Space.sm),
    )
}

@Composable
private fun SongRow(
    song: Song,
    artworkUrl: String?,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onEnqueue: () -> Unit,
) {
    var hovered by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.xxl)
            .clip(MaterialTheme.shapes.small)
            .background(if (hovered) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
            .onHover { hovered = it }
            .clickable(onClick = onPlay)
            .padding(horizontal = Space.sm, vertical = Space.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Artwork(
                url = artworkUrl,
                fallback = Icons.Rounded.Album,
                modifier = Modifier.size(44.dp).clip(MaterialTheme.shapes.extraSmall),
            )
            if (hovered) {
                Box(
                    Modifier.size(44.dp)
                        .clip(MaterialTheme.shapes.extraSmall)
                        .background(Color.Black.copy(alpha = 0.5f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(24.dp))
                }
            }
        }

        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(song.artist, song.album).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (isPlaying) {
            Icon(
                Icons.Rounded.VolumeUp,
                contentDescription = "Playing",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }

        Text(
            song.duration.asTrackLength(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Box(Modifier.width(40.dp)) {
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    Icons.Rounded.MoreHoriz,
                    contentDescription = "More",
                    tint = if (hovered) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                    modifier = Modifier.size(20.dp),
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Play next") },
                    leadingIcon = { Icon(Icons.Rounded.QueueMusic, contentDescription = null) },
                    onClick = { onPlayNext(); menuOpen = false },
                )
                DropdownMenuItem(
                    text = { Text("Add to queue") },
                    leadingIcon = { Icon(Icons.Rounded.QueueMusic, contentDescription = null) },
                    onClick = { onEnqueue(); menuOpen = false },
                )
            }
        }
    }
}

@Composable
private fun ResultRow(
    title: String,
    subtitle: String,
    artworkUrl: String?,
    fallback: androidx.compose.ui.graphics.vector.ImageVector,
    round: Boolean,
    onClick: () -> Unit,
) {
    var hovered by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.xxl)
            .clip(MaterialTheme.shapes.small)
            .background(if (hovered) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
            .onHover { hovered = it }
            .clickable(onClick = onClick)
            .padding(horizontal = Space.sm, vertical = Space.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        Artwork(
            url = artworkUrl,
            fallback = fallback,
            modifier = Modifier
                .size(44.dp)
                .clip(if (round) CircleShape else MaterialTheme.shapes.extraSmall),
        )
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Hint() {
    Column(
        modifier = Modifier.fillMaxSize().padding(40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Icon(
            Icons.Rounded.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(48.dp),
        )
        Text("Find anything on the server", style = MaterialTheme.typography.titleLarge)
        Text(
            "Type a song, album or artist. Results come straight from Navidrome.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
    }
}
