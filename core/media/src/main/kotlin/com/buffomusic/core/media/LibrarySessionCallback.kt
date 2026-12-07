package com.buffomusic.core.media

import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.buffomusic.core.domain.MusicRepository
import com.buffomusic.core.domain.SavedSong
import com.buffomusic.core.domain.SessionStore
import com.buffomusic.core.model.MediaContent
import com.buffomusic.core.model.MediaId
import com.buffomusic.core.model.MediaType
import com.buffomusic.core.model.SectionIcon
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android Auto bridge. Everything the car sees goes through this callback.
 *
 * Search is advertised in the root extras, so the assistant can route "play X"
 * to onSearch/onGetSearchResult, and "play <query>" to onAddMediaItems via
 * MediaItem.RequestMetadata.searchQuery.
 */
@Singleton
@UnstableApi
class LibrarySessionCallback @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: MusicRepository,
    private val mapper: MediaItemMapper,
    private val searchCache: SearchCache,
    private val sessionStore: SessionStore,
) : MediaLibraryService.MediaLibrarySession.Callback {

    /** Fire-and-forget server preload; must never delay the Media3 callback. */
    private val preloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Resumption touches the player, so it runs on the app/main thread. */
    private val resumptionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * Expose the Android Auto extras commands to every controller. Media3 only renders
     * a custom-layout button if its SessionCommand is in the controller's available set.
     */
    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): MediaSession.ConnectionResult {
        val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
            .buildUpon()
            .add(PlaybackActions.TOGGLE_FAVORITE)
            .add(PlaybackActions.TOGGLE_SHUFFLE)
            .build()
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailableSessionCommands(commands)
            .build()
    }

    /**
     * Handles the heart and shuffle actions rendered by Android Auto from the session's
     * custom layout (Media3 converts them to legacy PlaybackStateCompat custom actions).
     */
    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> = when (customCommand.customAction) {
        PlaybackActions.ACTION_TOGGLE_FAVORITE -> {
            val item = session.player.currentMediaItem
            val song = item?.let { mapper.songFor(it.mediaId) ?: it.toSongOrNull() }
            if (song == null) {
                Futures.immediateFuture(
                    SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE),
                )
            } else {
                backgroundFuture {
                    repository.toggleFavorite(song)
                    SessionResult(SessionResult.RESULT_SUCCESS)
                }
            }
        }

        PlaybackActions.ACTION_TOGGLE_SHUFFLE -> {
            val player = session.player
            player.shuffleModeEnabled = !player.shuffleModeEnabled
            Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        else -> Futures.immediateFuture(
            SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED),
        )
    }

    /**
     * System/Auto/assistant resumption. Media3 calls this when a play command arrives
     * without a current item, for example after the service was destroyed or the phone
     * rebooted. The persisted queue is restored here; streams are only resolved when
     * the player actually prepares, so resumption itself stays offline-cheap.
     */
    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): ListenableFuture<MediaItemsWithStartPosition> = resumptionScope.future {
        val saved = withContext(Dispatchers.IO) { sessionStore.load() }
            ?: throw IllegalStateException("No saved session to resume")
        val items = saved.songs.map { mapper.toPlayable(it.toSong()) }
        if (items.isEmpty()) throw IllegalStateException("No saved session to resume")

        val player = mediaSession.player
        player.shuffleModeEnabled = saved.shuffle
        player.repeatMode = saved.repeatMode

        MediaItemsWithStartPosition(
            ImmutableList.copyOf(items),
            saved.startIndex.coerceIn(0, items.lastIndex),
            saved.positionMs.coerceAtLeast(0L),
        )
    }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val extras = Bundle().apply {
            putBoolean(SEARCH_SUPPORTED_KEY, true)
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_GRID_ITEM,
            )
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
            )
        }
        val rootParams = MediaLibraryService.LibraryParams.Builder().setExtras(extras).build()
        return Futures.immediateFuture(LibraryResult.ofItem(mapper.root(), rootParams))
    }

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = backgroundFuture {
        // Android Auto ignores page/pageSize (official "Create a media browser"
        // guidance), so return the whole level instead of hiding everything after
        // the first page from the car.
        val items = when (parentId) {
            MediaId.ROOT -> homeItems()
            else -> repository.browse(MediaId(parentId)).getOrDefault(emptyList())
                .map(mapper::toMediaItem)
        }
        LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
    }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> = backgroundFuture {
        val id = MediaId(mediaId)
        val item = when {
            mediaId == MediaId.ROOT -> mapper.root()

            id.type.equals(MediaType.SONG.name, ignoreCase = true) ->
                mapper.songFor(mediaId)?.let(mapper::toPlayable)
                    ?: runCatching {
                        mapper.toPlayable(repository.song(id).getOrThrow())
                    }.getOrNull()

            else -> mapper.contentFor(mediaId)?.let(mapper::toMediaItem)
                ?: findSection(mediaId)
        }
        if (item != null) LibraryResult.ofItem(item, null) else LibraryResult.ofError(SessionError.ERROR_UNKNOWN)
    }

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> = backgroundFuture {
        val results = repository.search(query).getOrDefault(emptyList())
        val items = results.map(mapper::toMediaItem)
        searchCache.put(query, items)
        session.notifySearchResultChanged(browser, query, items.size, params)
        LibraryResult.ofVoid(params)
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = backgroundFuture {
        val items = searchCache.get(query).ifEmpty {
            repository.search(query).getOrDefault(emptyList()).map(mapper::toMediaItem)
                .also { searchCache.put(query, it) }
        }
        // Cars don't page through search results either; hand back the full set.
        LibraryResult.ofItemList(ImmutableList.copyOf(items.map { it.withSearchQuery(query) }), params)
    }

    /**
     * Voice command "Play <query>" arrives here with RequestMetadata.searchQuery.
     * Resolve it into a real playable item so ExoPlayer gets a usable URI.
     */
    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
    ): ListenableFuture<List<MediaItem>> = backgroundFuture {
        val resolved = resolveMediaItems(mediaItems)
        resolved.firstOrNull {
            MediaId(it.mediaId).type.equals(MediaType.SONG.name, ignoreCase = true)
        }?.let { preload(MediaId(it.mediaId)) }
        resolved
    }

    /**
     * Search results and car playlist taps both arrive as a single item here. Expand
     * them into a real queue with the tapped track as the start index; the phone UI
     * supplies its own explicit queue and must never be overridden.
     */
    override fun onSetMediaItems(
        mediaSession: MediaSession,
        browser: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaItemsWithStartPosition> = backgroundFuture {
        val current = mediaItems.singleOrNull()
        val searchQuery = current?.requestMetadata?.searchQuery
        val isSong = current != null && current.mediaId.isNotBlank() &&
            MediaId(current.mediaId).type.equals(MediaType.SONG.name, ignoreCase = true)
        if (current != null && isSong) {
            // Warm the server while the queue/callback is being assembled.
            preload(MediaId(current.mediaId))
        }
        // The phone's MediaController has our package name; Android Auto/Assistant don't.
        val isExternalController = browser.packageName != context.packageName

        when {
            current != null && isSong && !searchQuery.isNullOrBlank() -> {
                // Search result tap: expand to full search results
                val clicked = current
                val displayed = searchCache.get(searchQuery).ifEmpty {
                    repository.search(searchQuery).getOrDefault(emptyList()).map(mapper::toMediaItem)
                }
                val playable = displayed.filter {
                    it.mediaId.isNotBlank() &&
                        MediaId(it.mediaId).type.equals(MediaType.SONG.name, ignoreCase = true)
                }.map { cached ->
                    if (cached.mediaId == clicked.mediaId) clicked else cached
                }
                val queue = playable.ifEmpty { listOf(clicked) }
                val index = queue.indexOfFirst { it.mediaId == clicked.mediaId }.takeIf { it >= 0 } ?: 0
                MediaItemsWithStartPosition(queue, index, startPositionMs)
            }

            current != null && isSong && isExternalController -> {
                // Car "play from media id": resolve the playlist the song was browsed
                // from and return it in order, starting at the clicked track. This
                // works for local and source-owned (Jellyfin) playlists alike.
                val songId = MediaId(current.mediaId)
                val playlistId = repository.playlistForSong(songId).getOrNull()
                val songs = playlistId
                    ?.let { repository.playlistSongs(it).getOrDefault(emptyList()) }
                    .orEmpty()
                if (songs.isNotEmpty()) {
                    val playable = songs.map(mapper::toPlayable)
                    val index = playable.indexOfFirst { it.mediaId == songId.raw }
                        .takeIf { it >= 0 } ?: 0
                    MediaItemsWithStartPosition(playable, index, startPositionMs)
                } else {
                    // Nothing resolvable: keep the single track instead of dropping
                    // the request; PlaybackService may top it up with recommendations.
                    MediaItemsWithStartPosition(
                        resolveMediaItems(mediaItems),
                        startIndex,
                        startPositionMs,
                    )
                }
            }

            else -> MediaItemsWithStartPosition(
                resolveMediaItems(mediaItems),
                startIndex,
                startPositionMs,
            )
        }
    }

    /**
     * Android Auto shows at most four root tabs, and only browsable items (official
     * root-hints guidance). Three local sections plus one "Music sources" node, with
     * the individual sources one level below, keeps every section reachable in the car.
     */
    private fun localSections(): List<MediaContent.Section> = listOf(
        MediaContent.Section(
            id = MediaId.section(MediaId.LOCAL, "recent"),
            title = "Recents",
            icon = SectionIcon.RECENT,
        ),
        MediaContent.Section(
            id = MediaId.section(MediaId.LOCAL, "favorites"),
            title = "Favorites",
            icon = SectionIcon.FAVORITES,
        ),
        MediaContent.Section(
            id = MediaId.section(MediaId.LOCAL, "playlists"),
            title = "Playlists",
            icon = SectionIcon.PLAYLISTS,
        ),
        MediaContent.Section(
            id = MediaId.section(MediaId.LOCAL, "sources"),
            title = "Music sources",
            subtitle = "Jellyfin and YouTube",
            icon = SectionIcon.JELLYFIN,
        ),
    )

    private suspend fun homeItems(): List<MediaItem> = localSections().map(mapper::toMediaItem)

    private suspend fun findSection(mediaId: String): MediaItem? =
        localSections().firstOrNull { it.id.raw == mediaId }?.let(mapper::toMediaItem)
            ?: repository.browse(MediaId(MediaId.ROOT)).getOrDefault(emptyList())
                .firstOrNull { it.id.raw == mediaId }
                ?.let(mapper::toMediaItem)

    /** An empty spoken query ("play some music") means "play something", not "nothing". */
    private suspend fun resolveSearchSongs(query: String): List<MediaContent.Song> =
        if (query.isBlank()) {
            repository.observeRecent().first()
        } else {
            repository.search(query).getOrDefault(emptyList())
                .filterIsInstance<MediaContent.Song>()
        }

    private suspend fun resolveMediaItems(mediaItems: List<MediaItem>): List<MediaItem> =
        mediaItems.flatMap { item ->
            val spokenQuery = item.requestMetadata.searchQuery
            when {
                !spokenQuery.isNullOrBlank() -> {
                    val songs = resolveSearchSongs(spokenQuery)
                    if (songs.isEmpty()) error("Nothing found for \"$spokenQuery\"")
                    // Voice "Play X" gets the whole search result set as its queue,
                    // so the car UI can skip to the next recommended track.
                    songs.map(mapper::toPlayable)
                }

                item.localConfiguration?.uri?.scheme == MediaItemMapper.PLAYBACK_URI
                    .substringBefore("://") -> listOf(item)

                item.mediaId.isNotBlank() -> {
                    val id = MediaId(item.mediaId)
                    when (id.type.lowercase()) {
                        MediaType.SONG.name.lowercase() -> listOf(
                            mapper.toPlayable(repository.song(id).getOrThrow()),
                        )

                        MediaType.PLAYLIST.name.lowercase() ->
                            repository.playlistSongs(id).getOrDefault(emptyList())
                                .map(mapper::toPlayable)

                        MediaType.ALBUM.name.lowercase(),
                        MediaType.GENRE.name.lowercase() ->
                            repository.browse(id).getOrDefault(emptyList())
                            .filterIsInstance<MediaContent.Song>()
                            .map(mapper::toPlayable)

                        MediaType.ARTIST.name.lowercase() -> artistSongs(id)

                        else -> emptyList()
                    }
                }

                else -> error("Unsupported media request")
            }
        }

    /** Expands an artist into all of their album tracks (or direct tracks as a fallback). */
    private suspend fun artistSongs(id: MediaId): List<MediaItem> {
        val children = repository.browse(id).getOrDefault(emptyList())
        val albums = children.filterIsInstance<MediaContent.Album>()
        val songs = if (albums.isEmpty()) {
            children.filterIsInstance<MediaContent.Song>()
        } else {
            albums.flatMap { album ->
                repository.browse(album.id).getOrDefault(emptyList())
                    .filterIsInstance<MediaContent.Song>()
            }
        }
        return songs.distinctBy { it.id.raw }.map(mapper::toPlayable)
    }

    private fun MediaItem.withSearchQuery(query: String): MediaItem {
        if (mediaId.isBlank() || MediaId(mediaId).type != MediaType.SONG.name.lowercase()) {
            return this
        }
        return buildUpon()
            .setRequestMetadata(
                requestMetadata.buildUpon().setSearchQuery(query).build(),
            )
            .build()
    }

    /**
     * Fallback for a car action when the mapper has no richer domain object (for
     * example after the service was recreated). Uses the metadata already on the item.
     */
    private fun MediaItem.toSongOrNull(): MediaContent.Song? {
        if (mediaId.isBlank()) return null
        val metadata = mediaMetadata
        return MediaContent.Song(
            id = MediaId(mediaId),
            title = metadata.title?.toString()?.takeIf { it.isNotBlank() } ?: "Unknown",
            subtitle = metadata.artist?.toString()?.takeIf { it.isNotBlank() },
            artworkUri = metadata.artworkUri?.toString(),
            durationMs = metadata.durationMs ?: 0L,
            album = metadata.albumTitle?.toString()?.takeIf { it.isNotBlank() },
        )
    }

    private fun SavedSong.toSong() = MediaContent.Song(
        id = MediaId(mediaId),
        title = title,
        subtitle = subtitle,
        artworkUri = artworkUri,
        durationMs = durationMs,
    )

    /** Media3 callbacks must return a ListenableFuture; run the suspending work off the main thread. */
    private fun <T> backgroundFuture(block: suspend () -> T): ListenableFuture<T> =
        CoroutineScope(SupervisorJob() + Dispatchers.IO).future { block() }

    private fun preload(id: MediaId) {
        preloadScope.launch { repository.preload(id) }
    }

    companion object {
        /** Legacy key Android Auto checks to enable voice search. */
        private const val SEARCH_SUPPORTED_KEY = "android.media.browse.SEARCH_SUPPORTED"
    }
}
