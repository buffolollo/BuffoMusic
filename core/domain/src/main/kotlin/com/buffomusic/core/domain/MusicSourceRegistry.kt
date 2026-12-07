package com.buffomusic.core.domain

import com.buffomusic.core.model.MediaId

/** Routes media ids back to the provider that owns them. */
interface MusicSourceRegistry {
    fun all(): List<MusicSourceProvider>
    fun byId(sourceId: String): MusicSourceProvider?
    fun forMediaId(id: MediaId): MusicSourceProvider
}

class DefaultMusicSourceRegistry(providers: List<MusicSourceProvider>) : MusicSourceRegistry {

    private val byId: Map<String, MusicSourceProvider> =
        providers.associateBy { it.sourceId }

    init {
        require(byId.size == providers.size) { "Duplicate source ids are not allowed" }
    }

    override fun all(): List<MusicSourceProvider> = byId.values.toList()

    override fun byId(sourceId: String): MusicSourceProvider? = byId[sourceId]

    override fun forMediaId(id: MediaId): MusicSourceProvider =
        byId[id.sourceId]
            ?: throw IllegalArgumentException("Unknown music source: '${id.sourceId}' in ${id.raw}")
}
