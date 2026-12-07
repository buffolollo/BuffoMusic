package com.buffomusic.core.domain

import com.buffomusic.core.model.MediaContent
import com.buffomusic.core.model.MediaId
import com.buffomusic.core.model.SourceInfo
import com.buffomusic.core.model.StreamInfo
import kotlinx.coroutines.flow.Flow

/** Single entry point used by both the UI and the MediaLibrarySession callback. */
interface MusicRepository {
    fun observeSources(): Flow<List<SourceInfo>>

    suspend fun browse(parentId: MediaId): Result<List<MediaContent>>
    suspend fun search(query: String): Result<List<MediaContent>>
    suspend fun song(id: MediaId): Result<MediaContent.Song>
    suspend fun resolve(id: MediaId): Result<StreamInfo>

    /** Starts server-side preparation early; safe no-op for sources that do not need it. */
    suspend fun preload(id: MediaId) = Unit

    /**
     * Tracks to play after [seed]. Sources without a recommendation engine return an
     * empty list; callers use this to keep the playback queue non-empty so skip
     * controls stay available on the phone, in the notification and on Android Auto.
     */
    suspend fun recommendations(seed: MediaContent.Song, limit: Int = 10): Result<List<MediaContent.Song>> =
        Result.success(emptyList())

    fun observeRecent(): Flow<List<MediaContent.Song>>
    fun observeFavorites(): Flow<List<MediaContent.Song>>
    suspend fun recordPlayed(song: MediaContent.Song)
    suspend fun toggleFavorite(song: MediaContent.Song)
    suspend fun isFavorite(id: MediaId): Boolean

    /** Locally saved playlists (Jellyfin playlists come from the source, not this list). */
    fun observePlaylists(): Flow<List<MediaContent.Playlist>>

    /** Tracks of a playlist, local or Jellyfin. */
    suspend fun playlistSongs(id: MediaId): Result<List<MediaContent.Song>>

    /**
     * Collection a song was browsed from (playlist, album, or genre), if known. Used by
     * the media session to expand a car "play from media id" into the same ordered queue
     * the phone UI builds, for local and source-owned collections alike.
     */
    suspend fun playlistForSong(songId: MediaId): Result<MediaId?>

    suspend fun createPlaylist(name: String, songs: List<MediaContent.Song> = emptyList()): Result<MediaId>
    suspend fun renamePlaylist(id: MediaId, name: String): Result<Unit>
    suspend fun deletePlaylist(id: MediaId): Result<Unit>
    suspend fun addToPlaylist(id: MediaId, song: MediaContent.Song): Result<Unit>
    suspend fun removeFromPlaylist(id: MediaId, position: Int): Result<Unit>
    suspend fun moveInPlaylist(id: MediaId, from: Int, to: Int): Result<Unit>

    /** JSON backup of all local playlists and their tracks. */
    suspend fun exportPlaylists(): Result<String>
    suspend fun importPlaylists(json: String): Result<Int>
}
