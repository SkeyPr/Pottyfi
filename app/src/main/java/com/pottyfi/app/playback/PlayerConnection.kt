package com.pottyfi.app.playback

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.pottyfi.app.data.toMediaItems
import com.pottyfi.shared.data.MusicPlayer
import com.pottyfi.shared.data.MusicRepository
import com.pottyfi.shared.data.NowPlaying
import com.pottyfi.app.data.settings.PlaybackStateStore
import com.pottyfi.shared.data.RecentPlaysStore
import com.pottyfi.shared.subsonic.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume

data class QueueEntry(
    val mediaId: String,
    val title: String,
    val artist: String?,
    val artworkUri: String?,
)

data class PlayerState(
    val isConnected: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val artworkUri: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val queue: List<QueueEntry> = emptyList(),
    val queueIndex: Int = -1,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val error: String? = null,
) {
    val currentMediaId: String? get() = queue.getOrNull(queueIndex)?.mediaId
    val hasQueue: Boolean get() = queue.isNotEmpty()
    val progress: Float
        get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/**
 * The app's single handle on the player. Everything — UI buttons and, later, the AI
 * agent's player_control tool — goes through here, so both drive the same session.
 */
class PlayerConnection(
    private val context: Context,
    private val repository: MusicRepository,
    private val playbackStateStore: PlaybackStateStore,
    private val offlineManager: OfflineManager,
    private val recentPlaysStore: RecentPlaysStore,
) : MusicPlayer {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val connectLock = Mutex()

    private var controller: MediaController? = null

    /** The running volume ramp, cancelled whenever a new one starts. */
    private var fadeJob: Job? = null
    private var tickerJob: Job? = null

    /** The songs behind the current queue, kept so the queue can be persisted and rebuilt. */
    private var currentSongs: List<Song> = emptyList()
    private var restored = false
    private var persistTicks = 0
    @Volatile
    private var failuresInARow = 0
    private var persistJob: kotlinx.coroutines.Job? = null
    private var lastPreloadedIndex = -1

    /** Play-counting state for the track on screen right now — see [countPlayTime]. */
    private var countedMediaId: String? = null
    private var countedMs = 0L
    private var counted = false

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    /**
     * The same state, narrowed to what the agent's shared tools need.
     *
     * PlayerState carries buffering, position, repeat mode and media ids that mean
     * nothing outside this app; MusicPlayer is the handful of fields that do.
     */
    override val nowPlaying: StateFlow<NowPlaying> = _state
        .map {
            NowPlaying(
                isPlaying = it.isPlaying,
                title = it.title,
                artist = it.artist,
                album = it.album,
                queueSize = it.queue.size,
                queueIndex = it.queueIndex,
            )
        }
        .stateIn(scope, SharingStarted.Eagerly, NowPlaying())

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) =
            syncFrom(player, queueChanged = events.contains(Player.EVENT_TIMELINE_CHANGED))

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            _state.update { it.copy(error = error.errorCodeName) }
            // A track that can't load (server down, file gone) moves on after a moment
            // instead of leaving the player stuck. Capped: four in a row means the
            // server is the problem, not the song.
            val player = controller ?: return
            if (failuresInARow >= MAX_SKIPS || !player.hasNextMediaItem()) return
            failuresInARow++
            scope.launch {
                delay(1_200)
                player.seekToNextMediaItem()
                player.prepare()
                player.play()
            }
        }
    }

    /** Binds to [PlaybackService], starting it if needed. Safe to call repeatedly. */
    suspend fun connect(): MediaController = connectLock.withLock {
        controller?.let { if (it.isConnected) return@withLock it }

        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        val newController = suspendCancellableCoroutine { continuation ->
            future.addListener(
                { continuation.resume(future.get()) },
                ContextCompat.getMainExecutor(context),
            )
        }
        newController.addListener(listener)
        controller = newController
        // A live session survived (music kept playing in the background) — adopt its
        // queue rather than overwriting it with the saved one.
        if (newController.mediaItemCount == 0 && !restored) {
            restoreSavedQueue(newController)
        }
        restored = true
        syncFrom(newController)
        newController
    }

    /**
     * Puts the last queue back, paused and seeked to where it left off. Nothing starts
     * playing on its own — reopening the app should not blast music.
     */
    private suspend fun restoreSavedQueue(player: MediaController) {
        val saved = playbackStateStore.load() ?: return
        val items = repository.toMediaItems(saved.songs)
        if (items.isEmpty()) return
        currentSongs = saved.songs
        player.setMediaItems(items, saved.index.coerceIn(items.indices), saved.positionMs)
        player.prepare()
        player.playWhenReady = false
    }

    private fun persist() {
        val player = controller ?: return
        if (currentSongs.isEmpty()) return
        // Adopting a session that outlived the process leaves the player holding items this
        // object never built, so the two lists are not the same queue and saving would
        // write a wrong one. Skip until something replaces the queue properly.
        if (currentSongs.size != player.mediaItemCount) return
        // Snapshot on the main thread (the controller lives there), encode and write
        // in the background, and let a burst of events collapse into one save.
        val songs = currentSongs
        val index = player.currentMediaItemIndex
        val position = player.currentPosition.coerceAtLeast(0L)
        persistJob?.cancel()
        persistJob = scope.launch(kotlinx.coroutines.Dispatchers.Default) {
            kotlinx.coroutines.delay(250)
            playbackStateStore.save(songs = songs, index = index, positionMs = position)
        }
    }

    fun release() {
        tickerJob?.cancel()
        controller?.removeListener(listener)
        controller?.release()
        controller = null
        _state.value = PlayerState()
    }

    /** Replace the queue and start playing at [startIndex]. */
    override fun play(songs: List<Song>, startIndex: Int) {
        if (songs.isEmpty()) return
        scope.launch {
            val player = connect()
            val items = repository.toMediaItems(songs)
            if (items.isEmpty()) {
                _state.update { it.copy(error = "Couldn't build a stream URL — is the server reachable?") }
                return@launch
            }
            currentSongs = songs
            player.setMediaItems(items, startIndex.coerceIn(items.indices), 0L)
            player.prepare()
            player.play()
            persist()
            preloadUpcoming(startIndex)
        }
    }

    /** Caches the next couple of tracks so skipping is instant. */
    private fun preloadUpcoming(fromIndex: Int) {
        offlineManager.preload(currentSongs.drop(fromIndex + 1))
    }

    /** Append to whatever is already queued. */
    override fun queue(songs: List<Song>) = insert(songs, atEnd = true)

    /**
     * Slot these in right after the track playing now, so they are what comes up next
     * instead of landing at the bottom of a 139-song queue.
     */
    override fun playNext(songs: List<Song>) = insert(songs, atEnd = false)

    private fun insert(songs: List<Song>, atEnd: Boolean) {
        if (songs.isEmpty()) return
        scope.launch {
            val player = connect()
            val items: List<MediaItem> = repository.toMediaItems(songs)
            if (items.isEmpty()) {
                _state.update { it.copy(error = "Couldn't build a stream URL — is the server reachable?") }
                return@launch
            }
            val wasEmpty = player.mediaItemCount == 0
            // currentSongs mirrors the player's items, so it has to be spliced at the same
            // place — appending regardless would misalign the saved queue on restore.
            val at = if (atEnd || wasEmpty) {
                player.mediaItemCount
            } else {
                (player.currentMediaItemIndex + 1).coerceIn(0, player.mediaItemCount)
            }
            currentSongs = currentSongs.take(at) + songs + currentSongs.drop(at)
            player.addMediaItems(at, items)
            if (wasEmpty) {
                player.prepare()
                player.play()
            }
            persist()
        }
    }

    /** Drop one entry from the queue. Removing what is playing advances to the next track. */
    fun removeFromQueue(index: Int) = withPlayer { player ->
        if (index !in 0 until player.mediaItemCount) return@withPlayer
        currentSongs = currentSongs.filterIndexed { i, _ -> i != index }
        player.removeMediaItem(index)
        persist()
    }

    fun togglePlayPause() {
        scope.launch { if (connect().isPlaying) pause() else resume() }
    }

    /**
     * Pause with a short fade rather than a hard cut.
     *
     * Volume is restored in a finally block, so an interrupted fade can never strand the
     * player half silent, and a resume that does not come through this class (the
     * notification, a headset button, Android Auto) never starts at zero.
     */
    override fun pause() {
        fadeJob?.cancel()
        fadeJob = scope.launch {
            val player = connect()
            try {
                fadeTo(player, 0f)
                player.pause()
            } finally {
                player.volume = 1f
            }
        }
    }

    override fun resume() {
        fadeJob?.cancel()
        fadeJob = scope.launch {
            val player = connect()
            try {
                player.volume = 0f
                player.play()
                fadeTo(player, 1f)
            } finally {
                player.volume = 1f
            }
        }
    }

    /**
     * Ramp the player's volume, in small steps on the main thread.
     *
     * Returns immediately when the session does not allow volume changes, which leaves
     * pause and resume behaving exactly as they did before rather than failing.
     */
    private suspend fun fadeTo(player: MediaController, target: Float) {
        if (!player.isCommandAvailable(Player.COMMAND_SET_VOLUME)) return
        val from = player.volume
        if (from == target) return
        repeat(FADE_STEPS) { step ->
            player.volume = from + (target - from) * ((step + 1f) / FADE_STEPS)
            delay(FADE_MS / FADE_STEPS)
        }
        player.volume = target
    }
    override fun next() = withPlayer { if (it.hasNextMediaItem()) it.seekToNextMediaItem() }
    override fun previous() = withPlayer {
        // Match every other player: restart the track first, skip back only if near the top.
        if (it.currentPosition > 3_000 || !it.hasPreviousMediaItem()) it.seekTo(0) else it.seekToPreviousMediaItem()
    }

    override fun stop() = withPlayer {
        it.stop()
        it.clearMediaItems()
        currentSongs = emptyList()
        playbackStateStore.clear()
    }

    fun seekTo(positionMs: Long) = withPlayer { it.seekTo(positionMs) }
    fun seekToIndex(index: Int) = withPlayer { it.seekTo(index, 0L) }
    override fun toggleShuffle() = withPlayer { it.shuffleModeEnabled = !it.shuffleModeEnabled }

    fun cycleRepeat() = withPlayer {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun clearError() = _state.update { it.copy(error = null) }

    private fun withPlayer(block: (MediaController) -> Unit) {
        scope.launch { block(connect()) }
    }

    /**
     * Runs on every player event - a track change fires several in a row - so it has
     * to be cheap: the queue is only re-read when it actually changed, and saving
     * happens off the main thread. Re-reading 223 entries and JSON-encoding them on
     * the main thread several times per track change was the hitch as songs changed.
     */
    private fun syncFrom(player: Player, queueChanged: Boolean = true) {
        val metadata = player.mediaMetadata
        _state.update { current ->
            current.copy(
                isConnected = true,
                isPlaying = player.isPlaying,
                isBuffering = player.playbackState == Player.STATE_BUFFERING,
                title = metadata.title?.toString(),
                artist = metadata.artist?.toString(),
                album = metadata.albumTitle?.toString(),
                artworkUri = metadata.artworkUri?.toString(),
                positionMs = player.currentPosition.coerceAtLeast(0L),
                durationMs = player.duration.takeIf { it > 0 } ?: 0L,
                queue = if (queueChanged || current.queue.isEmpty()) player.readQueue() else current.queue,
                queueIndex = player.currentMediaItemIndex,
                shuffle = player.shuffleModeEnabled,
                repeatMode = player.repeatMode,
            )
        }
        updateTicker(player.isPlaying)
        if (player.isPlaying) failuresInARow = 0
        persist()

        val mediaId = player.currentMediaItem?.mediaId
        if (mediaId != countedMediaId) {
            countedMediaId = mediaId
            countedMs = 0L
            counted = false
        }

        val index = player.currentMediaItemIndex
        if (index != lastPreloadedIndex && currentSongs.isNotEmpty()) {
            lastPreloadedIndex = index
            preloadUpcoming(index)
        }
    }

    /**
     * Counts a play once the track has actually been listened to, rather than on track
     * change — skipping through a queue should not fill the history with songs that got
     * two seconds each. The local store is what the app reads; the scrobble is what makes
     * Navidrome agree, since a Subsonic server only counts plays its clients report and
     * this app never reported any.
     */
    private fun countPlayTime(elapsedMs: Long, durationMs: Long) {
        if (counted) return
        val mediaId = countedMediaId ?: return
        countedMs += elapsedMs
        val target = if (durationMs > 0) {
            (durationMs / 2).coerceIn(MIN_PLAY_MS, FULL_PLAY_MS)
        } else {
            FULL_PLAY_MS
        }
        if (countedMs < target) return

        counted = true
        val song = currentSongs.firstOrNull { it.id == mediaId }
        if (song != null) recentPlaysStore.record(song)
        scope.launch { repository.scrobble(mediaId) }
    }

    /** The scrubber needs a position that moves; player events alone are too sparse. */
    private fun updateTicker(isPlaying: Boolean) {
        if (isPlaying) {
            if (tickerJob?.isActive == true) return
            tickerJob = scope.launch {
                while (true) {
                    controller?.let { player ->
                        val duration = player.duration.takeIf { d -> d > 0 } ?: 0L
                        _state.update {
                            it.copy(
                                positionMs = player.currentPosition.coerceAtLeast(0L),
                                durationMs = duration.takeIf { d -> d > 0 } ?: it.durationMs,
                            )
                        }
                        if (player.isPlaying) countPlayTime(TICK_MS, duration)
                    }
                    // The position only, every few seconds. This used to re-encode the
                    // whole queue as JSON and write it out twice a second, for the entire
                    // time anything played. Queue changes still save immediately.
                    if (++persistTicks % PERSIST_EVERY_TICKS == 0) persist()
                    delay(TICK_MS)
                }
            }
        } else {
            tickerJob?.cancel()
            tickerJob = null
            // Stopped or paused: save the exact spot now rather than up to 5s stale.
            persist()
        }
    }

    private companion object {
        /** Half a second, which reads as deliberate rather than laggy. */
        private const val FADE_MS = 500L
        /** 10 ticks of 500ms: the saved position is at most 5s stale. */
        private const val PERSIST_EVERY_TICKS = 10
        private const val MAX_SKIPS = 4
        private const val FADE_STEPS = 20

        const val TICK_MS = 500L
        /** Shortest listen that counts, so a skim through a queue leaves no trace. */
        const val MIN_PLAY_MS = 15_000L
        /** Past this, it counts however long the track is — the Last.fm convention. */
        const val FULL_PLAY_MS = 45_000L
    }

    private fun Player.readQueue(): List<QueueEntry> = buildList {
        for (index in 0 until mediaItemCount) {
            val item = getMediaItemAt(index)
            add(
                QueueEntry(
                    mediaId = item.mediaId,
                    title = item.mediaMetadata.title?.toString().orEmpty(),
                    artist = item.mediaMetadata.artist?.toString(),
                    artworkUri = item.mediaMetadata.artworkUri?.toString(),
                )
            )
        }
    }
}
