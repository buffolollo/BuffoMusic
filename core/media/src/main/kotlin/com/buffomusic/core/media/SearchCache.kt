package com.buffomusic.core.media

import androidx.media3.common.MediaItem
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Keeps the last few voice/typed queries so MediaBrowser can page through results. */
@Singleton
class SearchCache @Inject constructor() {

    private val cache = object : LinkedHashMap<String, List<MediaItem>>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<MediaItem>>?): Boolean =
            size > MAX_ENTRIES
    }

    @Synchronized
    fun put(query: String, items: List<MediaItem>) {
        cache[normalize(query)] = items
    }

    @Synchronized
    fun get(query: String): List<MediaItem> = cache[normalize(query)].orEmpty()

    /**
     * The cached result list containing [mediaId], regardless of which query produced
     * it. Android Auto taps a search result with a legacy `playFromMediaId` call that
     * carries only the media id — no search query — so the queue for a tap must be
     * recoverable from the id alone.
     */
    @Synchronized
    fun findByMediaId(mediaId: String): List<MediaItem> =
        cache.values.firstOrNull { items -> items.any { it.mediaId == mediaId } }.orEmpty()

    private fun normalize(query: String): String = query.trim().lowercase(Locale.ROOT)

    private companion object {
        const val MAX_ENTRIES = 24
    }
}
