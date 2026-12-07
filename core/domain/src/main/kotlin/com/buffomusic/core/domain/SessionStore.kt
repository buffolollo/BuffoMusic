package com.buffomusic.core.domain

/**
 * One queue entry persisted for playback resumption. Only display metadata is kept;
 * the source is re-resolved from the media id when playback actually resumes.
 */
data class SavedSong(
    val mediaId: String,
    val title: String,
    val subtitle: String? = null,
    val artworkUri: String? = null,
    val durationMs: Long = 0L,
)

/** Last known queue and position, enough for the system to resume after a restart. */
data class SavedQueue(
    val songs: List<SavedSong>,
    val startIndex: Int = 0,
    val positionMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeatMode: Int = 0,
)

/**
 * Stores the current queue so the media service can become active again with the
 * previous track (persistent background notification) and so the system, Android
 * Auto or the assistant can resume playback after the service was killed.
 */
interface SessionStore {
    /** Passing null (or an empty queue) clears the saved session. */
    suspend fun save(queue: SavedQueue?)

    suspend fun load(): SavedQueue?
}
