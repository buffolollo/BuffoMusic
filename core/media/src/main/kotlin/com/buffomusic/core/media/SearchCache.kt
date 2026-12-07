package com.buffomusic.core.media

import androidx.media3.common.MediaItem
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
        cache[query] = items
    }

    @Synchronized
    fun get(query: String): List<MediaItem> = cache[query].orEmpty()

    private companion object {
        const val MAX_ENTRIES = 24
    }
}
