package com.buffomusic.core.media

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import com.buffomusic.core.model.MediaContent
import com.buffomusic.core.model.MediaId
import com.buffomusic.core.model.SectionIcon
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Pure mapping between domain content and Media3 items that Android Auto can render. */
@Singleton
@UnstableApi
class MediaItemMapper @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val songs = ConcurrentHashMap<String, MediaContent.Song>()
    private val contents = ConcurrentHashMap<String, MediaContent>()

    fun remember(song: MediaContent.Song) {
        songs[song.id.raw] = song
    }

    fun songFor(mediaId: String): MediaContent.Song? = songs[mediaId]

    fun contentFor(mediaId: String): MediaContent? = contents[mediaId]

    fun toMediaItem(content: MediaContent): MediaItem {
        if (content !is MediaContent.Song) {
            contents[content.id.raw] = content
        }
        return when (content) {
            is MediaContent.Song -> toPlayable(content)
            is MediaContent.Album -> container(
                content.id, content.title, content.subtitle,
                ArtworkUris.forRemoteArtwork(
                    context, content.id, content.artworkUri,
                    R.drawable.section_albums_tile,
                ),
                MediaMetadata.MEDIA_TYPE_ALBUM,
            )
            is MediaContent.Artist -> container(
                content.id, content.title, content.subtitle,
                ArtworkUris.forRemoteArtwork(
                    context, content.id, content.artworkUri,
                    R.drawable.section_artists_tile,
                ),
                MediaMetadata.MEDIA_TYPE_ARTIST,
            )
            is MediaContent.Playlist -> container(
                content.id, content.title, content.subtitle,
                ArtworkUris.forRemoteArtwork(
                    context, content.id, content.artworkUri,
                    R.drawable.section_playlists_tile,
                ),
                MediaMetadata.MEDIA_TYPE_PLAYLIST,
            )
            is MediaContent.Genre -> container(
                content.id, content.title, content.subtitle,
                ArtworkUris.forRemoteArtwork(
                    context, content.id, content.artworkUri,
                    R.drawable.section_genres_tile,
                ),
                MediaMetadata.MEDIA_TYPE_GENRE,
            )
            is MediaContent.Section -> container(
                content.id,
                content.title,
                content.subtitle,
                ArtworkUris.forRemoteArtwork(
                    context, content.id, content.artworkUri,
                    sectionArtworkRes(content),
                ),
                sectionMediaType(content),
            )
        }
    }

    fun root(): MediaItem = MediaItem.Builder()
        .setMediaId(MediaId.ROOT)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle("BuffoMusic")
                .setArtworkUri(ArtworkUris.resourceUri(context, R.drawable.section_music_tile))
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .setExtras(contentStyle(MediaId(MediaId.ROOT)))
                .build(),
        )
        .build()

    fun toPlayable(song: MediaContent.Song): MediaItem {
        remember(song)
        val artwork = ArtworkUris.forRemoteArtwork(
            context, song.id, song.artworkUri, R.drawable.section_songs_tile,
        )
        return MediaItem.Builder()
            .setMediaId(song.id.raw)
            .setUri(PLAYBACK_URI + Uri.encode(song.id.raw))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(song.title)
                    .setArtist(song.subtitle)
                    .setAlbumTitle(song.album)
                    .setArtworkUri(Uri.parse(artwork))
                    .setDurationMs(song.durationMs.takeIf { it > 0L })
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .build(),
            )
            .build()
    }

    private fun container(
        id: MediaId,
        title: String,
        subtitle: String?,
        artworkUri: String?,
        mediaType: Int,
    ): MediaItem {
        val parsedArtwork = artworkUri?.let(Uri::parse)
        Log.d(
            ARTWORK_TAG,
            "browse item id=${id.raw} artworkUri=$parsedArtwork " +
                "(becomes MediaDescriptionCompat.iconUri)",
        )
        return MediaItem.Builder()
            .setMediaId(id.raw)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setArtworkUri(parsedArtwork)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(mediaType)
                    .setExtras(contentStyle(id))
                    .build(),
            )
            .build()
    }

    /**
     * Android Auto only treats browsable containers as folders when they carry a
     * FOLDER_* media type; MEDIA_TYPE_MIXED made it ignore the category layout
     * hints on tabs such as Home. Match the working Tonearm browse tree.
     */
    private fun sectionMediaType(section: MediaContent.Section): Int {
        val itemId = section.id.itemId
        return when (section.id.sourceId) {
            MediaId.LOCAL -> when (itemId) {
                "playlists" -> MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS
                else -> MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
            }

            "jellyfin" -> when (itemId) {
                "albums" -> MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS
                "artists" -> MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS
                "genres" -> MediaMetadata.MEDIA_TYPE_FOLDER_GENRES
                "playlists" -> MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS
                else -> MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
            }

            else -> MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
        }
    }

    /**
     * Local root sections are rendered by Android Auto as tinted tab icons, so they
     * need transparent monochrome glyphs. Source sections (YouTube/Jellyfin) are
     * rendered as content tiles and get full-bleed, category-specific artwork.
     */
    private fun sectionArtworkRes(section: MediaContent.Section): Int {
        if (section.id.sourceId == MediaId.LOCAL) {
            return when (section.id.itemId) {
                "home" -> R.drawable.ic_auto_home
                "recent" -> R.drawable.section_recent_glyph
                "browse" -> R.drawable.ic_auto_browse
                "library" -> R.drawable.ic_auto_library
                "favorites" -> R.drawable.section_favorites_glyph
                "playlists" -> R.drawable.section_playlists_glyph
                "sources" -> R.drawable.section_sources_glyph
                else -> when (section.icon) {
                    SectionIcon.RECENT -> R.drawable.section_recent_glyph
                    SectionIcon.FAVORITES -> R.drawable.section_favorites_glyph
                    SectionIcon.PLAYLISTS -> R.drawable.section_playlists_glyph
                    SectionIcon.JELLYFIN, SectionIcon.YOUTUBE,
                    SectionIcon.HOME, SectionIcon.SEARCH ->
                        R.drawable.section_sources_glyph
                }
            }
        }

        return when {
            section.id.sourceId == "youtube" && section.icon == SectionIcon.YOUTUBE ->
                R.drawable.section_youtube_tile

            section.id.itemId == "recent" -> R.drawable.section_recent_tile
            section.id.itemId == "albums" -> R.drawable.section_albums_tile
            section.id.itemId == "artists" -> R.drawable.section_artists_tile
            section.id.itemId == "songs" -> R.drawable.section_songs_tile
            section.id.itemId == "genres" -> R.drawable.section_genres_tile
            section.id.itemId == "playlists" -> R.drawable.section_playlists_tile
            section.icon == SectionIcon.FAVORITES -> R.drawable.section_favorites_tile
            else -> R.drawable.section_music_tile
        }
    }

    /** Dedicated artwork for the synthetic Android Auto Shuffle row. */
    fun shuffleArtworkUri(): String =
        ArtworkUris.resourceUri(context, R.drawable.ic_shuffle_tile).toString()

    /**
     * Android Auto content styles. Content grids (albums, playlists, artists,
     * genres) must use GRID_ITEM, not CATEGORY_GRID_ITEM: category items are
     * rendered as small category icons, which made covers look like tiny
     * upscaled thumbnails. Albums, playlists, artists and genres also carry
     * their own single-item grid style.
     */
    private fun contentStyle(id: MediaId): Bundle {
        val type = id.type.lowercase()
        val browsableStyle = when {
            type == "section" -> sectionChildrenStyle(id)
            type == "artist" -> MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
            else -> MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
        }
        val playableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
        return Bundle().apply {
            // Do not set SINGLE_ITEM here: the same album/playlist can be rendered
            // as a wide card on Home, a square tile on Browse or a list row in
            // Library. The parent container's layout hint decides its appearance.
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, browsableStyle)
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, playableStyle)
        }
    }

    private fun sectionChildrenStyle(id: MediaId): Int {
        if (id.sourceId == MediaId.LOCAL) {
            return when (id.itemId) {
                "home" -> MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_GRID_ITEM
                "browse", "playlists" ->
                    MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
                "library", "sources" ->
                    MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_LIST_ITEM
                else -> MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
            }
        }
        if (id.sourceId == "youtube") {
            return MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
        }
        return when (id.itemId) {
            "albums", "playlists", "genres", "artists" ->
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
            else -> MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
        }
    }

    companion object {
        const val PLAYBACK_URI = "buffomusic://song/"
        private const val ARTWORK_TAG = "BuffoArtwork"
    }
}
