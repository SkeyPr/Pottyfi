package com.pottyfi.app.data

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.pottyfi.shared.data.MusicRepository
import com.pottyfi.shared.subsonic.Song

/**
 * Songs become playable items here: the stream URL carries auth params, so it is
 * resolved up front rather than inside the player.
 */
suspend fun MusicRepository.toMediaItems(songs: List<Song>): List<MediaItem> {
    // Once one stream URL can't be built the server is unreachable; asking again for
    // each of 200-odd songs just waits out the same timeout 200 times, which is why a
    // restore with the Pi down never finished.
    var offline = false
    return songs.mapNotNull { song ->
    // With the server unreachable there's no host to build a stream URL from - and
    // dropping the song here threw away the whole restored queue, even the songs
    // sitting in the play cache. The cache is keyed by song id (see below), so any
    // placeholder URL still plays a cached song; an uncached one fails cleanly and
    // the player skips it.
    val uri = (if (offline) null else streamUrl(song.id).getOrNull().also { if (it == null) offline = true })
        ?: "http://offline.invalid/stream/${song.id}"
    val artwork = coverArtUrl(song.coverArt ?: song.albumId)
    MediaItem.Builder()
        .setMediaId(song.id)
        .setUri(uri)
        // The stream URL changes every request (fresh auth salt), so the song id is
        // what the cache must key on.
        .setCustomCacheKey(song.id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(song.title)
                .setArtist(song.artist)
                .setAlbumTitle(song.album)
                .setArtworkUri(artwork?.let { android.net.Uri.parse(it) })
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .build()
        )
        .build()
}
}
