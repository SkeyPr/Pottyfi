package com.pottyfi.app.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pottyfi.app.core.ServiceLocator
import com.pottyfi.shared.subsonic.Song
import com.pottyfi.app.ui.chat.ChatScreen
import com.pottyfi.app.ui.detail.CollectionScreen
import com.pottyfi.app.ui.detail.CollectionTarget
import com.pottyfi.app.ui.library.LibraryScreen
import com.pottyfi.app.ui.player.MiniPlayer
import com.pottyfi.app.ui.player.NowPlayingScreen
import com.pottyfi.app.ui.playlist.AddOutcome
import com.pottyfi.app.ui.playlist.DuplicateConfirmDialog
import com.pottyfi.app.ui.playlist.PendingAdd
import com.pottyfi.app.ui.playlist.PlaylistActions
import com.pottyfi.app.ui.playlist.toPending
import com.pottyfi.app.ui.playlist.PlaylistPickerSheet
import com.pottyfi.app.ui.search.SearchScreen
import com.pottyfi.app.ui.settings.SettingsScreen
import com.pottyfi.app.playback.AutoRadioEffect
import com.pottyfi.app.ui.library.LibraryTab
import com.pottyfi.app.ui.theme.AmbientThemeEffect
import com.pottyfi.app.ui.theme.PottyFiTheme
import com.pottyfi.app.ui.welcome.WelcomeScreen
import kotlinx.coroutines.launch

private enum class Destination(val label: String, val icon: ImageVector) {
    Library("Library", Icons.Rounded.LibraryMusic),
    Search("Search", Icons.Rounded.Search),
    Chat("Ask", Icons.Rounded.AutoAwesome),
    Settings("Settings", Icons.Rounded.Settings),
}

private enum class Stage { Welcome, Setup, Main }

@Composable
fun PottyFiRoot() {
    PottyFiTheme {
        val configured = remember { ServiceLocator.settingsStore.settings.value.isConfigured }
        var stage by remember { mutableStateOf(if (configured) Stage.Main else Stage.Welcome) }

        AnimatedContent(
            targetState = stage,
            transitionSpec = { (fadeIn() + slideInVertically { it / 12 }) togetherWith fadeOut() },
            label = "rootStage",
        ) { current ->
            when (current) {
                Stage.Welcome -> WelcomeScreen(onGetStarted = { stage = Stage.Setup })
                Stage.Setup -> SettingsScreen(onConnected = { stage = Stage.Main })
                Stage.Main -> MainShell()
            }
        }
    }
}

@Composable
private fun MainShell() {
    var selected by remember { mutableStateOf(Destination.Library) }
    var openCollection by remember { mutableStateOf<CollectionTarget?>(null) }
    // Lives here, not in LibraryScreen, so opening a playlist does not lose your place.
    val libraryListState = rememberLazyListState()
    // Hoisted for the same reason as the scroll position: LibraryScreen leaves
    // composition entirely while an album or artist is open, so a remember inside it
    // would snap back to Playlists on every back press.
    var libraryTab by remember { mutableStateOf(LibraryTab.Playlists) }
    var showNowPlaying by remember { mutableStateOf(false) }

    val player = remember { ServiceLocator.playerConnection }
    val playerState by player.state.collectAsStateWithLifecycle()

    var pickingPlaylistForCurrent by remember { mutableStateOf(false) }
    var pendingAdd by remember { mutableStateOf<PendingAdd?>(null) }
    val snackbarHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    /** Shared by the first attempt and by "add anyway", so the two cannot drift. */
    fun addToPlaylist(name: String, songs: List<Song>, allowDuplicates: Boolean) {
        scope.launch {
            val result = PlaylistActions.addSongs(name, songs, allowDuplicates)
            val outcome = result.getOrElse { error ->
                snackbarHost.showSnackbar(error.message ?: "Couldn't add to playlist")
                return@launch
            }
            when (outcome) {
                is AddOutcome.NeedsConfirm -> pendingAdd = outcome.toPending(songs)
                is AddOutcome.Added -> snackbarHost.showSnackbar(outcome.message)
            }
        }
    }

    if (pickingPlaylistForCurrent) {
        // PlayerState carries only what the notification needs, so rebuild the minimum
        // Song the playlist API wants: the id it was queued with, plus title and artist,
        // which are what the duplicate check compares when ids differ.
        val currentId = playerState.currentMediaId
        val currentTitle = playerState.title.orEmpty()
        val currentArtist = playerState.artist
        val current = currentId?.let {
            Song(id = it, title = currentTitle, artist = currentArtist)
        }
        PlaylistPickerSheet(
            onDismiss = { pickingPlaylistForCurrent = false },
            onPicked = { name ->
                pickingPlaylistForCurrent = false
                if (current != null) {
                    addToPlaylist(name, listOf(current), allowDuplicates = false)
                }
            },
            song = current,
        )
    }

    pendingAdd?.let { pending ->
        DuplicateConfirmDialog(
            pending = pending,
            onDismiss = { pendingAdd = null },
            onAddAnyway = {
                pendingAdd = null
                addToPlaylist(pending.playlistName, pending.songs, allowDuplicates = true)
            },
            onAddOnlyNew = {
                pendingAdd = null
                if (pending.fresh.isNotEmpty()) {
                    addToPlaylist(pending.playlistName, pending.fresh, allowDuplicates = true)
                }
            },
        )
    }

    // Android 13+ won't show the playback notification without this, and the
    // notification is what keeps the foreground service legal.
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(Unit) {
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        player.connect()
    }

    // In ambient mode the whole app takes its colour from the cover that is playing.
    // A no-op in every other mode, so it costs one skipped effect per track change.
    AmbientThemeEffect(
        trackId = playerState.currentMediaId,
        artworkUri = playerState.artworkUri,
    )

    // Turns a single song into a station: when the queue is nearly out, append similar
    // songs the library already holds. Nothing is downloaded.
    AutoRadioEffect(playerState)

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            bottomBar = {
                Column {
                    MiniPlayer(
                        state = playerState,
                        onPlayPause = player::togglePlayPause,
                        onNext = player::next,
                        onPrevious = player::previous,
                        onExpand = { showNowPlaying = true },
                        onAddToPlaylist = { pickingPlaylistForCurrent = true },
                    )
                    NavigationBar {
                        Destination.entries.forEach { destination ->
                            NavigationBarItem(
                                selected = selected == destination,
                                onClick = {
                                    selected = destination
                                    openCollection = null
                                },
                                icon = { Icon(destination.icon, contentDescription = destination.label) },
                                label = { Text(destination.label) },
                            )
                        }
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbarHost) },
        ) { padding ->
            // consumeWindowInsets tells children the bottom bar's height is already
            // accounted for, so a child's imePadding() adds only the leftover keyboard
            // height instead of stacking on top of it and leaving a gap.
            Box(
                Modifier
                    .padding(padding)
                    .consumeWindowInsets(padding)
            ) {
                val target = openCollection
                if (target != null) {
                    CollectionScreen(target = target, onBack = { openCollection = null })
                } else {
                    when (selected) {
                        Destination.Library -> LibraryScreen(
                            listState = libraryListState,
                            selectedTab = libraryTab,
                            onSelectTab = { libraryTab = it },
                            onOpenPlaylist = { playlist ->
                                openCollection = CollectionTarget.PlaylistTarget(playlist.id, playlist.name)
                            },
                            onOpenArtist = { artist ->
                                openCollection = CollectionTarget.ArtistTarget(artist.id, artist.name)
                            },
                            onOpenAlbum = { album ->
                                openCollection = CollectionTarget.AlbumTarget(
                                    id = album.id,
                                    title = album.name,
                                    artist = album.artist,
                                    coverArt = album.coverArt,
                                )
                            },
                        )

                        Destination.Search -> SearchScreen(
                            onOpenAlbum = { album ->
                                openCollection = CollectionTarget.AlbumTarget(
                                    id = album.id,
                                    title = album.name,
                                    artist = album.artist,
                                    coverArt = album.coverArt,
                                )
                            },
                        )

                        Destination.Chat -> ChatScreen()

                        Destination.Settings -> SettingsScreen()
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showNowPlaying,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            NowPlayingScreen(
                state = playerState,
                onDismiss = { showNowPlaying = false },
                onPlayPause = player::togglePlayPause,
                onNext = player::next,
                onPrevious = player::previous,
                onSeek = player::seekTo,
                onSeekToIndex = player::seekToIndex,
                onRemoveFromQueue = player::removeFromQueue,
                onToggleShuffle = player::toggleShuffle,
                onCycleRepeat = player::cycleRepeat,
                onAddToPlaylist = { pickingPlaylistForCurrent = true },
            )
        }
    }
}

@Composable
private fun ComingSoon(icon: ImageVector, title: String, body: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(52.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
