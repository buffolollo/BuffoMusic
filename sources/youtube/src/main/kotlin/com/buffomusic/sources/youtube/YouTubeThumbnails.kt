package com.buffomusic.sources.youtube

import com.buffomusic.core.model.upgradeArtworkUri

/**
 * YouTube's `hqdefault.jpg` is only 480x360 (and letterboxed for 16:9 uploads),
 * which looks blurry when cropped into square tiles or scaled up for Now Playing.
 * Prefer the 1280x720 maxres thumbnail; the app's image loader falls back to
 * `hqdefault.jpg` when a video does not have a maxres thumbnail.
 */
internal fun highResThumbnailUrl(videoId: String): String =
    "https://i.ytimg.com/vi/$videoId/maxresdefault.jpg"

internal fun highResThumbnailUrl(videoId: String, serverThumbnailUrl: String?): String? =
    videoId.takeIf { it.isNotBlank() }?.let(::highResThumbnailUrl)
        ?: upgradeArtworkUri(serverThumbnailUrl)?.takeIf { it.isNotBlank() }
