package com.buffomusic.sources.youtube

/**
 * Everything that knows about YouTube lives behind this interface. The current
 * implementation talks to the external BuffoMusicAPI server; the player, repository
 * and UI only ever see resolved URLs and metadata.
 */
interface StreamResolver {
    /** Validates and stores the BuffoMusic server address + API key. */
    suspend fun configure(serverUrl: String, apiKey: String): Result<Unit>

    suspend fun clearConfiguration()

    suspend fun isConfigured(): Boolean

    suspend fun search(query: String, limit: Int = 20): Result<List<ResolvedTrack>>

    /** Full metadata for one video, including duration and a stable thumbnail. */
    suspend fun track(videoId: String): Result<ResolvedTrack>

    suspend fun resolve(track: ResolvedTrack): Result<ResolvedStream>

    /** Cheap lookup for a video's uploader/artist, used to fill in missing subtitles. */
    suspend fun resolveArtist(videoId: String): String? = null
}

data class ResolvedTrack(
    val videoId: String,
    val title: String,
    val durationMs: Long = 0L,
    val artworkUri: String? = null,
    val artist: String? = null,
)

data class ResolvedStream(
    val url: String,
    val title: String,
    val headers: Map<String, String> = emptyMap(),
    val durationMs: Long = 0L,
)
