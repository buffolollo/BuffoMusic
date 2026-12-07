package com.buffomusic.core.domain

/**
 * Optional enrichment for search rows whose source does not expose an artist on
 * the search result itself. Implementations resolve a video id to a display name
 * (for example the YouTube uploader) without blocking the search itself.
 */
interface SearchArtistResolver {
    suspend fun resolveArtist(videoId: String): String?
}