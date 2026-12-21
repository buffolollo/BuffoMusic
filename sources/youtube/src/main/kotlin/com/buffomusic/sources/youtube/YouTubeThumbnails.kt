package com.buffomusic.sources.youtube

import com.buffomusic.core.model.ArtworkThumbnail
import com.buffomusic.core.model.selectThumbnailUrl
import com.buffomusic.core.model.upgradeArtworkUri

/**
 * YouTube's `hqdefault.jpg` is only 480x360 (and letterboxed for 16:9 uploads),
 * which looks blurry when cropped into square tiles or scaled up for Now Playing.
 * Prefer the 1280x720 maxres thumbnail; the app's image loader and the artwork
 * provider fall back to `sddefault.jpg` / `hqdefault.jpg` when a video does not
 * have a maxres thumbnail.
 */
internal fun highResThumbnailUrl(videoId: String): String =
    "https://i.ytimg.com/vi/$videoId/maxresdefault.jpg"

internal fun highResThumbnailUrl(
    videoId: String,
    serverThumbnailUrl: String?,
    thumbnails: List<YouTubeThumbnailDto> = emptyList(),
): String? {
    val fromList = selectThumbnailUrl(
        thumbnails.map { ArtworkThumbnail(it.url, it.width, it.height) },
    )
    if (!fromList.isNullOrBlank()) return upgradeArtworkUri(fromList)
    videoId.takeIf { it.isNotBlank() }?.let(::highResThumbnailUrl)?.let { return it }
    return upgradeArtworkUri(serverThumbnailUrl)?.takeIf { it.isNotBlank() }
}
