package com.pottyfi.desktop.playback

import com.pottyfi.shared.data.MusicPlayer
import com.pottyfi.shared.data.MusicRepository
import com.pottyfi.shared.data.NowPlaying
import com.pottyfi.shared.data.PlaybackSession
import com.pottyfi.shared.data.PlaybackSessionStore
import kotlinx.coroutines.delay
import com.pottyfi.shared.data.RecentPlaysStore
import com.pottyfi.shared.subsonic.SharedLog
import com.pottyfi.shared.subsonic.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class QueueState(
    val queue: List<Song> = emptyList(),
    val index: Int = -1,
) {
    val current: Song? get() = queue.getOrNull(index)
    val hasNext: Boolean get() = index in 0 until queue.lastIndex
    val hasPrevious: Boolean get() = index > 0
}

/**
 * A queue on top of [Playback], which only knows how to play one URL.
 *
 * The phone's equivalent is PlayerConnection over a media3 session. This is smaller by
 * design: media3 gives Android a queue, notifications and audio focus for free, none of
 * which exists here, but none of which the desktop needs either.
 *
 * Stream URLs are resolved one track at a time rather than up front, because each
 * carries a single-use auth salt - a URL resolved for track twelve when the queue was
 * built may be stale by the time it plays.
 */
class PlayerController(
    private val scope: CoroutineScope,
    private val engine: Playback,
    private val repository: MusicRepository,
    private val recentPlays: RecentPlaysStore,
    private val downloads: Downloads,
    private val cache: AudioCache,
    private val session: PlaybackSessionStore,
) : MusicPlayer {

    private val restored = session.load()

    private val _queue = MutableStateFlow(
        restored?.let { QueueState(it.queue, it.index) } ?: QueueState()
    )
    val queue: StateFlow<QueueState> = _queue.asStateFlow()

    val playback: StateFlow<PlaybackState> = engine.state

    init {
        engine.onFinished = { advance() }
        engine.onError = { onLoadFailed() }
        // Anything actually playing clears the failure streak.
        scope.launch { engine.state.collect { if (it.isPlaying) failuresInARow = 0 } }

        // Last session's track, loaded paused where it was left. Not recorded or
        // scrobbled - reopening the app is not listening to something again.
        if (restored != null) startCurrent(startAtMs = restored.positionMs, autoplay = false)

        // The queue is saved whenever it changes; the position every few seconds
        // while playing, and once more on exit (see saveSession).
        scope.launch { _queue.collect { saveSession() } }
        scope.launch {
            while (true) {
                delay(5_000)
                if (engine.state.value.isPlaying) saveSession()
            }
        }
    }

    /** Called on window close too, so the position is exact rather than ≤5s stale. */
    fun saveSession() {
        val q = _queue.value
        // Nothing loaded (launch, or a restore that couldn't reach the server): keep
        // the saved position rather than overwrite it with the engine's empty 0.
        val position = if (engine.hasMedia) engine.state.value.positionMs else restored?.positionMs ?: 0L
        session.save(PlaybackSession(q.queue, q.index, position))
    }

    override fun play(songs: List<Song>, startIndex: Int) {
        if (songs.isEmpty()) return
        _queue.value = QueueState(queue = songs, index = startIndex.coerceIn(songs.indices))
        startCurrent()
    }

    override fun playNext(songs: List<Song>) {
        if (songs.isEmpty()) return
        _queue.update { state ->
            if (state.queue.isEmpty()) return@update QueueState(songs, 0)
            val at = state.index + 1
            state.copy(queue = state.queue.toMutableList().apply { addAll(at, songs) })
        }
        if (_queue.value.index < 0) startCurrent()
    }

    override fun queue(songs: List<Song>) {
        if (songs.isEmpty()) return
        val wasEmpty = _queue.value.queue.isEmpty()
        _queue.update { it.copy(queue = it.queue + songs) }
        if (wasEmpty) {
            _queue.update { it.copy(index = 0) }
            startCurrent()
        }
    }

    fun skipTo(index: Int) {
        val state = _queue.value
        if (index !in state.queue.indices) return
        _queue.value = state.copy(index = index)
        startCurrent()
    }

    /**
     * Move a queued track, keeping the playhead on the same song.
     *
     * The index of what is playing shifts when something is moved across it, so it is
     * recomputed rather than carried - otherwise dragging an upcoming track above the
     * current one would silently change what is "now playing".
     */
    fun move(from: Int, to: Int) {
        _queue.update { state ->
            if (from !in state.queue.indices) return@update state
            val target = to.coerceIn(0, state.queue.lastIndex)
            if (from == target) return@update state
            val playing = state.queue.getOrNull(state.index)
            val reordered = state.queue.toMutableList().apply { add(target, removeAt(from)) }
            state.copy(
                queue = reordered,
                index = playing?.let { reordered.indexOf(it) } ?: state.index,
            )
        }
    }

    /** Drop one track. Removing what is playing starts whatever took its place. */
    fun removeAt(index: Int) {
        val before = _queue.value
        if (index !in before.queue.indices) return
        val wasCurrent = index == before.index
        _queue.update { state ->
            val remaining = state.queue.toMutableList().apply { removeAt(index) }
            state.copy(
                queue = remaining,
                index = when {
                    remaining.isEmpty() -> -1
                    index < state.index -> state.index - 1
                    else -> state.index.coerceAtMost(remaining.lastIndex)
                },
            )
        }
        if (wasCurrent) {
            if (_queue.value.queue.isEmpty()) engine.stop() else startCurrent()
        }
    }

    /**
     * Whether the listener wants sound. Skipping while paused loads the next track
     * paused, not playing - the skip buttons move through the queue, they are not a
     * second play button. Only an explicit play (a row, Play, a resume) sets this.
     */
    @Volatile
    private var wantsPlay = false

    override fun next() = advance(autoplay = wantsPlay)

    override fun previous() {
        val state = _queue.value
        if (!state.hasPrevious) {
            // Restart rather than stop, which is what every player does.
            engine.seekTo(0)
            return
        }
        _queue.value = state.copy(index = state.index - 1)
        startCurrent(autoplay = wantsPlay)
    }

    fun togglePlayPause() {
        if (engine.state.value.isPlaying) pause() else resume()
    }

    fun seekTo(ms: Long) = engine.seekTo(ms)

    fun setVolume(level: Float) = engine.setVolume(level)

    fun clearQueue() {
        engine.stop()
        _queue.value = QueueState()
    }

    override fun pause() {
        wantsPlay = false
        engine.pause()
    }

    override fun resume() {
        wantsPlay = true
        // A restore that couldn't load (server down at launch) leaves nothing in the
        // engine; Play then has to start the track rather than resume nothing.
        if (!engine.hasMedia && _queue.value.current != null) {
            startCurrent(startAtMs = engine.state.value.positionMs.takeIf { it > 0 }
                ?: restored?.positionMs ?: 0L)
        } else {
            engine.resume()
        }
    }

    override fun stop() {
        engine.stop()
        _queue.update { it.copy(index = -1) }
    }

    /**
     * Shuffles what is still to come, leaving the current track playing.
     *
     * The phone toggles media3's own shuffle mode, which reorders playback without
     * touching the list. There is no such mode here, so the upcoming tracks are
     * actually reordered - the audible result is the same and the queue panel then
     * shows the truth rather than a lie about what plays next.
     */
    override fun toggleShuffle() {
        _queue.update { state ->
            if (state.index < 0 || state.index >= state.queue.lastIndex) return@update state
            val played = state.queue.take(state.index + 1)
            val upcoming = state.queue.drop(state.index + 1).shuffled()
            state.copy(queue = played + upcoming)
        }
    }

    /** The queue and the engine, narrowed to what the agent's shared tools read. */
    override val nowPlaying: StateFlow<NowPlaying> =
        combine(_queue, engine.state) { q, playback ->
            NowPlaying(
                isPlaying = playback.isPlaying,
                title = q.current?.title,
                artist = q.current?.artist,
                album = q.current?.album,
                queueSize = q.queue.size,
                queueIndex = q.index,
            )
        }.stateIn(scope, SharingStarted.Eagerly, NowPlaying())

    /** [autoplay] is true for a track ending on its own, [wantsPlay] for a skip. */
    private fun advance(autoplay: Boolean = true) {
        val state = _queue.value
        if (!state.hasNext) {
            engine.stop()
            return
        }
        _queue.value = state.copy(index = state.index + 1)
        startCurrent(autoplay = autoplay)
    }

    private fun startCurrent(startAtMs: Long = 0L, autoplay: Boolean = true) {
        val song = _queue.value.current ?: return
        if (autoplay) wantsPlay = true
        scope.launch {
            // A pinned copy wins, then the play cache, then the network: that order is
            // why this keeps working with the Pi switched off or its drive gone.
            val local = downloads.fileFor(song.id) ?: cache.fileFor(song.id)
            val url = local?.toURI()?.toString()
                ?: repository.streamUrl(song.id).getOrElse { error ->
                    SharedLog.w(TAG, "No stream URL for ${song.title}: ${error.message}")
                    // Do not strand the queue on one bad track - but a restore that
                    // fails just waits for Play, it doesn't skip through the queue.
                    if (autoplay) onLoadFailed()
                    return@launch
                }
            engine.play(url, startAtMs, autoplay)

            // Fill the cache: this track if it streamed, and the next one ahead of time.
            if (local == null) cacheInBackground(song)
            _queue.value.queue.getOrNull(_queue.value.index + 1)?.let { cacheInBackground(it) }

            if (!autoplay) return@launch
            // Local history first: it is what the library reads, it is instant, and it
            // works when the Pi does not. The scrobble is what makes the server agree,
            // and is allowed to fail when playing offline.
            recentPlays.record(song)
            runCatching { repository.scrobble(song.id) }
        }
    }

    /**
     * A track that can't load - the server down, a file gone - moves on to the next
     * after a moment instead of leaving playback stuck. Capped: four failures in a
     * row means the server is the problem, and racing through the whole queue
     * looking for something cached helps nobody.
     */
    @Volatile
    private var failuresInARow = 0

    private fun onLoadFailed() {
        if (failuresInARow >= MAX_SKIPS || !_queue.value.hasNext) return
        failuresInARow++
        scope.launch {
            delay(1_200)
            advance(autoplay = true)
        }
    }

    private fun cacheInBackground(song: Song) {
        if (downloads.isPinned(song.id)) return
        scope.launch {
            cache.fetch(song) { repository.streamUrl(song.id).getOrNull() }
        }
    }

    private companion object {
        const val TAG = "PlayerController"
        const val MAX_SKIPS = 4
    }
}
