package com.buffomusic.sources.youtube

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Remote [StreamResolver]: all YouTube work happens on the BuffoMusicAPI server.
 * Network calls are already suspending; IO context keeps the seam safe for callers
 * that invoke it from a main-thread scope.
 */
@Singleton
class YouTubeApiStreamResolver @Inject constructor(
    private val api: YouTubeApiClient,
) : StreamResolver {

    override suspend fun configure(serverUrl: String, apiKey: String): Result<Unit> =
        withContext(Dispatchers.IO) { api.configure(serverUrl, apiKey) }

    override suspend fun clearConfiguration() = withContext(Dispatchers.IO) {
        api.clearConfiguration()
    }

    override suspend fun isConfigured(): Boolean = withContext(Dispatchers.IO) {
        api.isConfigured()
    }

    override suspend fun search(query: String, limit: Int): Result<List<ResolvedTrack>> =
        withContext(Dispatchers.IO) {
            api.search(query, limit).map { tracks -> tracks.map { it.toResolvedTrack() } }
        }

    override suspend fun track(videoId: String): Result<ResolvedTrack> =
        withContext(Dispatchers.IO) {
            api.track(videoId).map { it.toResolvedTrack() }
        }

    override suspend fun resolve(track: ResolvedTrack): Result<ResolvedStream> =
        withContext(Dispatchers.IO) {
            api.streamInfo(track.videoId).map { info ->
                ResolvedStream(
                    url = info.url,
                    title = track.title,
                    headers = info.headers,
                    durationMs = track.durationMs,
                )
            }
        }

    override suspend fun resolveArtist(videoId: String): String? =
        track(videoId).getOrNull()?.artist
}

private fun YouTubeTrackDto.toResolvedTrack(): ResolvedTrack {
    val artist = artist.trim()
        .removeSuffix(" - Topic")
        .takeIf { it.isNotBlank() }
        ?: uploader.trim().removeSuffix(" - Topic").takeIf { it.isNotBlank() }
    return ResolvedTrack(
        videoId = id,
        title = title.ifBlank { id },
        durationMs = durationSeconds.coerceAtLeast(0L) * 1_000L,
        artworkUri = thumbnailUrl.takeIf { it.isNotBlank() }
            ?: id.takeIf { it.isNotBlank() }?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" },
        artist = artist,
    )
}
