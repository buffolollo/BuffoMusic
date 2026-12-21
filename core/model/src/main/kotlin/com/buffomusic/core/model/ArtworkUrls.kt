package com.buffomusic.core.model

/**
 * Size of the JPEG covers cached for Android Auto / browse artwork. Covers are
 * scaled to fit this square and re-encoded as JPEG before they are served.
 */
const val ARTWORK_TARGET_SIZE = 512

/** googleusercontent requests a slightly larger square so its size suffix is a no-op crop. */
private const val GOOGLE_USER_CONTENT_SIZE = 544

/** A thumbnail entry as returned by an artwork API. */
data class ArtworkThumbnail(
    val url: String,
    val width: Int? = null,
    val height: Int? = null,
)

/**
 * Rewrites artwork URLs that older app versions stored with low-resolution
 * parameters. New URLs already request high-quality images; upgrading on read
 * keeps persisted favorites, recents, local playlists and restored queues sharp
 * without a database migration or clearing app data.
 */
fun upgradeArtworkUri(uri: String?): String? {
    if (uri.isNullOrBlank()) return uri
    return upgradeYouTubeThumbnail(uri)
        ?: resizeGoogleUserContent(uri, GOOGLE_USER_CONTENT_SIZE)
        ?: resizeJellyfinImage(uri, ARTWORK_TARGET_SIZE)
        ?: uri
}

/**
 * Picks the smallest thumbnail that is at least [minSize] px on both sides, so it
 * survives a square crop, otherwise falls back to the largest available one.
 */
fun selectThumbnailUrl(
    thumbnails: List<ArtworkThumbnail>,
    minSize: Int = 512,
): String? {
    val valid = thumbnails.filter { it.url.isNotBlank() }
    if (valid.isEmpty()) return null

    fun side(thumbnail: ArtworkThumbnail): Int? = when {
        thumbnail.width != null && thumbnail.height != null ->
            minOf(thumbnail.width, thumbnail.height)
        thumbnail.width != null -> thumbnail.width
        thumbnail.height != null -> thumbnail.height
        else -> null
    }

    val sized = valid.map { it to side(it) }
    val largeEnough = sized.filter { (_, side) -> side != null && side >= minSize }
    if (largeEnough.isNotEmpty()) {
        return largeEnough.minByOrNull { (_, side) -> side ?: Int.MAX_VALUE }!!.first.url
    }
    return sized.maxByOrNull { (_, side) -> side ?: 0 }!!.first.url
}

/**
 * Ordered download candidates for a cover URL. YouTube's maxres thumbnail does
 * not exist for every upload, and googleusercontent thumbnails carry their size
 * in the URL, so both need a fallback list.
 */
fun artworkRequestCandidates(
    url: String,
    targetSize: Int = ARTWORK_TARGET_SIZE,
): List<String> {
    if (url.isBlank()) return emptyList()
    youtubeThumbnailCandidates(url)?.let { return it }

    val resizedGoogle = resizeGoogleUserContent(url, GOOGLE_USER_CONTENT_SIZE)
    if (resizedGoogle != null) return listOf(resizedGoogle, url).distinct()

    val resizedJellyfin = resizeJellyfinImage(url, targetSize)
    if (resizedJellyfin != null) return listOf(resizedJellyfin, url).distinct()

    return listOf(url)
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

private fun youtubeThumbnailCandidates(uri: String): List<String>? {
    val videoId = YOUTUBE_THUMBNAIL.matchEntire(uri)?.groupValues?.getOrNull(1) ?: return null
    return listOf("maxresdefault.jpg", "sddefault.jpg", "hqdefault.jpg")
        .map { "https://i.ytimg.com/vi/$videoId/$it" }
        .distinct()
}

private val GOOGLE_USER_CONTENT_HOST_SUFFIX = "googleusercontent.com"
private val WIDTH_HEIGHT_SIZE = Regex("=w\\d+-h\\d+", RegexOption.IGNORE_CASE)
private val SINGLE_SIZE = Regex("=s\\d+(?=[^0-9]|$)", RegexOption.IGNORE_CASE)

private fun resizeGoogleUserContent(url: String, size: Int): String? {
    val host = runCatching { java.net.URI(url).host.orEmpty().lowercase() }.getOrDefault("")
    val isGoogleUserContent = host.endsWith(GOOGLE_USER_CONTENT_HOST_SUFFIX) ||
        host == "yt3.ggpht.com"
    if (!isGoogleUserContent) return null
    return when {
        WIDTH_HEIGHT_SIZE.containsMatchIn(url) ->
            WIDTH_HEIGHT_SIZE.replace(url, "=w${size}-h${size}")
        SINGLE_SIZE.containsMatchIn(url) ->
            SINGLE_SIZE.replace(url, "=w${size}-h${size}")
        else -> null
    }
}

private fun resizeJellyfinImage(url: String, size: Int): String? {
    if (!url.contains("/Images/", ignoreCase = true)) return null
    val queryStart = url.indexOf('?')
    val base = if (queryStart >= 0) url.substring(0, queryStart) else url
    val query = if (queryStart >= 0) url.substring(queryStart + 1) else ""
    val params = query.split('&')
        .filter { it.isNotBlank() }
        .filterNot { param ->
            val key = param.substringBefore('=').lowercase()
            key == "maxwidth" || key == "maxheight" || key == "quality" || key == "format"
        }
        .toMutableList()
    params.add("maxWidth=$size")
    params.add("format=Jpg")
    return "$base?${params.joinToString("&")}"
}
