package com.buffomusic.core.model

/**
 * Rewrites artwork URLs that older app versions stored with low-resolution
 * parameters. New URLs already request high-quality images; upgrading on read
 * keeps persisted favorites, recents, local playlists and restored queues sharp
 * without a database migration or clearing app data.
 */
fun upgradeArtworkUri(uri: String?): String? {
    if (uri.isNullOrBlank()) return uri
    return upgradeYouTubeThumbnail(uri) ?: upgradeJellyfinImage(uri) ?: uri
}

private val YOUTUBE_THUMBNAIL = Regex(
    "^https?://(?:i\\.ytimg\\.com|img\\.youtube\\.com)/vi/([A-Za-z0-9_-]+)/" +
        "(?:default|mqdefault|hqdefault|sddefault|maxresdefault)\\.(?:jpg|webp)$",
    RegexOption.IGNORE_CASE,
)

private fun upgradeYouTubeThumbnail(uri: String): String? {
    val videoId = YOUTUBE_THUMBNAIL.matchEntire(uri)?.groupValues?.getOrNull(1) ?: return null
    return "https://i.ytimg.com/vi/$videoId/maxresdefault.jpg"
}

private fun upgradeJellyfinImage(uri: String): String? {
    if (!uri.contains("/Images/Primary")) return null
    if (!uri.contains("maxWidth=512") && !uri.contains("maxHeight=512")) return null
    return uri
        .replace("maxWidth=512", "maxWidth=1200")
        .replace("maxHeight=512", "maxHeight=1200")
        .replace("quality=90", "quality=95")
}
