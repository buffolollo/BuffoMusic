package com.buffomusic.core.domain

import com.buffomusic.core.model.MediaContent
import com.buffomusic.core.model.MediaId
import com.buffomusic.core.model.SourceInfo
import com.buffomusic.core.model.StreamInfo
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class BrowseLibraryUseCase @Inject constructor(private val repository: MusicRepository) {
    suspend operator fun invoke(parentId: MediaId): Result<List<MediaContent>> = repository.browse(parentId)
}

class SearchMusicUseCase @Inject constructor(private val repository: MusicRepository) {
    suspend operator fun invoke(query: String): Result<List<MediaContent>> = repository.search(query)
}

class ResolvePlaybackUseCase @Inject constructor(private val repository: MusicRepository) {
    suspend operator fun invoke(id: MediaId): Result<StreamInfo> = repository.resolve(id)
}

class AuthenticateSourceUseCase @Inject constructor(private val registry: MusicSourceRegistry) {
    suspend operator fun invoke(sourceId: String, credentials: Credentials): Result<Unit> {
        val provider = registry.byId(sourceId)
            ?: return Result.failure(IllegalArgumentException("Unknown source: $sourceId"))
        return provider.authenticate(credentials)
    }
}

class RestoreSessionsUseCase @Inject constructor(private val registry: MusicSourceRegistry) {
    suspend operator fun invoke() {
        registry.all().forEach { it.restoreSession() }
    }
}

class SignOutSourceUseCase @Inject constructor(private val registry: MusicSourceRegistry) {
    suspend operator fun invoke(sourceId: String) {
        registry.byId(sourceId)?.signOut()
    }
}

class ObserveSourcesUseCase @Inject constructor(private val repository: MusicRepository) {
    operator fun invoke(): Flow<List<SourceInfo>> = repository.observeSources()
}

class ObserveRecentUseCase @Inject constructor(private val repository: MusicRepository) {
    operator fun invoke(): Flow<List<MediaContent.Song>> = repository.observeRecent()
}

class ObserveFavoritesUseCase @Inject constructor(private val repository: MusicRepository) {
    operator fun invoke(): Flow<List<MediaContent.Song>> = repository.observeFavorites()
}

class RecordPlaybackUseCase @Inject constructor(private val repository: MusicRepository) {
    suspend operator fun invoke(song: MediaContent.Song) = repository.recordPlayed(song)
}

class ToggleFavoriteUseCase @Inject constructor(private val repository: MusicRepository) {
    suspend operator fun invoke(song: MediaContent.Song) = repository.toggleFavorite(song)
}

/** Local playlist management. Jellyfin playlists are read-only here and come from the source. */
class PlaylistsUseCase @Inject constructor(private val repository: MusicRepository) {
    operator fun invoke(): Flow<List<MediaContent.Playlist>> = repository.observePlaylists()

    suspend fun songs(id: MediaId) = repository.playlistSongs(id)
    suspend fun create(name: String, songs: List<MediaContent.Song> = emptyList()) =
        repository.createPlaylist(name, songs)
    suspend fun rename(id: MediaId, name: String) = repository.renamePlaylist(id, name)
    suspend fun delete(id: MediaId) = repository.deletePlaylist(id)
    suspend fun addSong(id: MediaId, song: MediaContent.Song) = repository.addToPlaylist(id, song)
    suspend fun removeAt(id: MediaId, position: Int) = repository.removeFromPlaylist(id, position)
    suspend fun move(id: MediaId, from: Int, to: Int) = repository.moveInPlaylist(id, from, to)
    suspend fun export() = repository.exportPlaylists()
    suspend fun import(json: String) = repository.importPlaylists(json)
}
