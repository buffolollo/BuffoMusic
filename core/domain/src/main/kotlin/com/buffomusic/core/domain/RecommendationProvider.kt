package com.buffomusic.core.domain

import com.buffomusic.core.model.MediaContent

/**
 * Optional capability: a source that can suggest tracks to keep playing after the
 * current one. Used to guarantee a non-empty queue, which is what makes Media3 (and
 * therefore Android Auto, the notification and the car screen) show skip controls.
 *
 * Implementations must never return the seed track itself.
 */
interface RecommendationProvider {
    suspend fun recommendations(seed: MediaContent.Song, limit: Int = 10): List<MediaContent.Song>
}
