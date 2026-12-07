package com.buffomusic.core.model

/**
 * Media3 uses plain strings for media ids. This value class encodes everything the
 * app needs to route a browse/play request back to the source that owns it:
 *
 *     "<sourceId>|<type>|<sourceItemId>"
 *
 * Keeping the routing information in the id means the MediaLibraryService can stay
 * completely source-agnostic.
 */
@JvmInline
value class MediaId(val raw: String) {

    companion object {
        private const val SEP = '|'
        const val ROOT = "root"
        const val LOCAL = "local"

        fun of(sourceId: String, type: String, itemId: String): MediaId =
            MediaId("$sourceId$SEP$type$SEP$itemId")

        fun section(sourceId: String, key: String): MediaId =
            of(sourceId, MediaType.SECTION.name.lowercase(), key)
    }

    val sourceId: String get() = raw.substringBefore(SEP)
    val type: String get() = raw.split(SEP).getOrElse(1) { "" }
    val itemId: String get() = raw.substringAfterLast(SEP)

    override fun toString(): String = raw
}

enum class MediaType { SECTION, ARTIST, ALBUM, PLAYLIST, GENRE, SONG }

enum class SectionIcon { HOME, RECENT, FAVORITES, JELLYFIN, PLAYLISTS, YOUTUBE, SEARCH }

/** A resolved, playable stream. Headers are injected at request time by the queue resolver. */
data class StreamInfo(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val expiresAtMs: Long? = null,
    val mimeType: String? = null,
)

/** Content returned by a source. UI and browse tree both consume this sealed hierarchy. */
sealed interface MediaContent {
    val id: MediaId
    val title: String
    val subtitle: String?
    val artworkUri: String?

    data class Section(
        override val id: MediaId,
        override val title: String,
        override val subtitle: String? = null,
        override val artworkUri: String? = null,
        val icon: SectionIcon = SectionIcon.JELLYFIN,
    ) : MediaContent

    data class Song(
        override val id: MediaId,
        override val title: String,
        override val subtitle: String? = null,
        override val artworkUri: String? = null,
        val durationMs: Long = 0L,
        val album: String? = null,
        val trackNumber: Int = 0,
    ) : MediaContent

    data class Album(
        override val id: MediaId,
        override val title: String,
        override val subtitle: String? = null,
        override val artworkUri: String? = null,
    ) : MediaContent

    data class Artist(
        override val id: MediaId,
        override val title: String,
        override val subtitle: String? = null,
        override val artworkUri: String? = null,
    ) : MediaContent

    data class Playlist(
        override val id: MediaId,
        override val title: String,
        override val subtitle: String? = null,
        override val artworkUri: String? = null,
        val songCount: Int = 0,
    ) : MediaContent

    data class Genre(
        override val id: MediaId,
        override val title: String,
        override val subtitle: String? = null,
        override val artworkUri: String? = null,
    ) : MediaContent
}

data class SourceInfo(
    val id: String,
    val displayName: String,
    val signedIn: Boolean,
)
