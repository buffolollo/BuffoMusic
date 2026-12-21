package com.buffomusic.core.media

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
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
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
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

    /** Shared scope for the ListenableFuture callbacks (one scope, not one per call). */
    private val callbackScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Resumption touches the player, so it runs on the app/main thread. */
    private val resumptionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * What Auto just browsed, so a tap can start playback without another network
     * round-trip. On a cold process the previous code waited for a Jellyfin/YouTube
     * playlist lookup before returning, which could exceed Auto's selection timeout.
     */
    private data class CachedChildren(val items: List<MediaItem>, val at: Long)
    private val childCache = ConcurrentHashMap<String, CachedChildren>()
    private val songParent = ConcurrentHashMap<String, String>()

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
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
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
        val children = when (parentId) {
            MediaId.ROOT -> homeItems()
            else -> repository.browse(MediaId(parentId)).getOrDefault(emptyList())
                .map(mapper::toMediaItem)
        }
        if (parentId != MediaId.ROOT) {
            cacheChildren(parentId, children)
        }
        // Every playlist / album / song-list gets an explicit Shuffle action as its
        // first row. Root tabs (Home, Recents, Browse, Library) keep their clean
        // Spotify-like grid/list layout without a synthetic row.
        val items = if (!isTopLevelTab(parentId) && children.any { it.isPlayableSong() }) {
            listOf(shuffleItem(parentId)) + children
        } else {
            children
        }
        val resultParams = tabStyleExtras(parentId)?.let { extras ->
            MediaLibraryService.LibraryParams.Builder().setExtras(extras).build()
        } ?: params
        LibraryResult.ofItemList(ImmutableList.copyOf(items), resultParams)
    }

    private fun isTopLevelTab(parentId: String): Boolean =
        parentId == MediaId.section(MediaId.LOCAL, "home").raw ||
            parentId == MediaId.section(MediaId.LOCAL, "recent").raw ||
            parentId == MediaId.section(MediaId.LOCAL, "browse").raw ||
            parentId == MediaId.section(MediaId.LOCAL, "library").raw

    /**
     * Result-params copy of each tab's layout hints. Some Android Auto versions
     * read the style from the parent item extras, others from the LibraryParams
     * returned with the children; sending both keeps Home as wide cards.
     */
    private fun tabStyleExtras(parentId: String): Bundle? = when (parentId) {
        MediaId.section(MediaId.LOCAL, "home").raw -> Bundle().apply {
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_GRID_ITEM,
            )
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
            )
        }

        MediaId.section(MediaId.LOCAL, "recent").raw -> Bundle().apply {
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
            )
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
            )
        }

        MediaId.section(MediaId.LOCAL, "browse").raw -> Bundle().apply {
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
            )
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
            )
        }

        MediaId.section(MediaId.LOCAL, "library").raw -> Bundle().apply {
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_LIST_ITEM,
            )
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
            )
        }

        else -> null
    }

    private fun MediaItem.isPlayableSong(): Boolean =
        mediaId.isNotBlank() &&
            MediaId(mediaId).type.equals(MediaType.SONG.name, ignoreCase = true) &&
            localConfiguration?.uri?.toString()?.startsWith(MediaItemMapper.PLAYBACK_URI) == true

    private fun shuffleItem(parentId: String): MediaItem =
        MediaItem.Builder()
            .setMediaId(SHUFFLE_PREFIX + parentId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle("Shuffle")
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .setArtworkUri(Uri.parse(mapper.shuffleArtworkUri()))
                    .build(),
            )
            .build()

    /** Expands a shuffle row into the parent's playable children in random order. */
    private suspend fun shuffledQueue(parentId: String): List<MediaItem> {
        val cached = childCache[parentId]?.items.orEmpty()
        val children = cached.ifEmpty {
            repository.browse(MediaId(parentId)).getOrDefault(emptyList())
                .map(mapper::toMediaItem)
        }
        return children.filter { it.isPlayableSong() }.shuffled()
    }

    /**
     * Remembers the children of queue containers the car has just browsed. Any parent
     * whose children are songs is a meaningful playback context (favorites, recents,
     * playlist, album, genre, a source's song list), so tapping one song can start the
     * whole list without another lookup.
     */
    private fun cacheChildren(parentId: String, items: List<MediaItem>) {
        if (!items.any { it.isPlayableSong() }) return

        childCache[parentId] = CachedChildren(items, System.currentTimeMillis())
        items.forEach { item ->
            if (item.mediaId.isNotBlank() &&
                MediaId(item.mediaId).type.equals(MediaType.SONG.name, ignoreCase = true)
            ) {
                songParent[item.mediaId] = parentId
            }
        }
        while (childCache.size > CHILD_CACHE_SIZE) {
            val eldest = childCache.entries.minByOrNull { it.value.at } ?: break
            childCache.remove(eldest.key)
            // Drop the evicted parent's song links too, or the map grows without bound
            // and keeps pointing at queues that no longer exist.
            songParent.filterValues { it == eldest.key }.keys.forEach { songParent.remove(it) }
        }
    }

    private fun cachedSongs(parentId: String?): List<MediaItem> =
        parentId?.let { childCache[it]?.items }
            .orEmpty()
            .filter {
                it.mediaId.isNotBlank() &&
                    MediaId(it.mediaId).type.equals(MediaType.SONG.name, ignoreCase = true) &&
                    it.localConfiguration?.uri?.toString()
                        ?.startsWith(MediaItemMapper.PLAYBACK_URI) == true
            }

    private fun MediaItem.hasPlaybackUri(): Boolean =
        localConfiguration?.uri?.toString()?.startsWith(MediaItemMapper.PLAYBACK_URI) == true

    /**
     * Android Auto/Assistant select items with legacy `playFromMediaId`, which Media3
     * converts into a MediaItem carrying ONLY the media id: no URI, no metadata, no
     * search query. Handing such an item to the player fails immediately and the car
     * reports "Couldn't get your selection" (voice "play X" worked because it arrives
     * as a search query and gets resolved, browse taps worked because the browsed
     * queue was cached). Every item returned to the player must therefore carry the
     * `buffomusic://song/<mediaId>` URI [QueueResolver] understands. Prefer a fully
     * mapped twin from this process; as a last resort attach the URI to the bare item
     * itself (the stream resolves from the media id alone).
     */
    private fun MediaItem.ensurePlayable(): MediaItem {
        // Our own items carry the buffomusic:// URI; any other explicit URI from a
        // controller is playable as-is and must not be rewritten.
        if (hasPlaybackUri() || localConfiguration?.uri != null || mediaId.isBlank()) return this
        mapper.songFor(mediaId)?.let { return mapper.toPlayable(it) }
        searchCache.findByMediaId(mediaId)
            .firstOrNull { it.mediaId == mediaId && it.hasPlaybackUri() }
            ?.let { return it }
        childCache.values
            .firstNotNullOfOrNull { cached ->
                cached.items.firstOrNull { it.mediaId == mediaId && it.hasPlaybackUri() }
            }
            ?.let { return it }
        return buildUpon()
            .setUri(MediaItemMapper.PLAYBACK_URI + Uri.encode(mediaId))
            .build()
    }

    /**
     * Guarantees the invariant "no bare legacy item reaches the player" for every
     * [onSetMediaItems] branch, and normalizes the legacy start position
     * (`C.TIME_UNSET` when Android Auto sends playFromMediaId) to a real index/base.
     */
    private fun MediaItemsWithStartPosition.sanitized(): MediaItemsWithStartPosition {
        val playable = mediaItems.map { it.ensurePlayable() }
        if (playable.isEmpty()) {
            return MediaItemsWithStartPosition(ImmutableList.of<MediaItem>(), 0, 0L)
        }
        return MediaItemsWithStartPosition(
            ImmutableList.copyOf(playable),
            startIndex.coerceIn(0, playable.lastIndex),
            if (startPositionMs == C.TIME_UNSET || startPositionMs < 0L) 0L else startPositionMs,
        )
    }

    /**
     * Rebuilds the most likely collection queue for a bare song selection when the car
     * did not browse its parent in this process (cold start, cache eviction, voice or
     * assistant selection). Favorites win when the song is favorited, so a hearted
     * track never continues with unrelated recommendations.
     */
    private suspend fun queueForSong(songId: MediaId): List<MediaItem> {
        val favorites = repository.observeFavorites().first().map(mapper::toPlayable)
        if (favorites.any { it.mediaId == songId.raw }) return favorites

        val recent = repository.observeRecent().first()
        if (recent.any { it.id == songId }) return recent.map(mapper::toPlayable)

        val container = repository.playlistForSong(songId).getOrNull()
        if (container != null) {
            val songs = repository.playlistSongs(container).getOrDefault(emptyList())
            val items = songs.map(mapper::toPlayable)
            if (items.any { it.mediaId == songId.raw }) return items
        }
        return emptyList()
    }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> = backgroundFuture {
        val id = MediaId(mediaId)
        val item = when {
            mediaId.startsWith(SHUFFLE_PREFIX) ->
                shuffleItem(mediaId.removePrefix(SHUFFLE_PREFIX))

            mediaId == MediaId.ROOT -> mapper.root()

            id.type.equals(MediaType.SONG.name, ignoreCase = true) ->
                // Auto calls getItem before/regardless of playFromMediaId and treats an
                // error result as "Couldn't get your selection", so a song id we once
                // handed out must never error here. Fall back through the local
                // collections (real stored titles, no network) to a synthesized item;
                // the stream still resolves from the media id alone.
                mapper.songFor(mediaId)?.let(mapper::toPlayable)
                    ?: runCatching { localSong(id) }.getOrNull()?.let(mapper::toPlayable)
                    ?: runCatching {
                        mapper.toPlayable(repository.song(id).getOrThrow())
                    }.getOrNull()
                    ?: mapper.toPlayable(
                        MediaContent.Song(id = id, title = "Unknown"),
                    )

            else -> mapper.contentFor(mediaId)?.let(mapper::toMediaItem)
                ?: findSection(mediaId)
                ?: containerItem(id)
        }
        if (item != null) LibraryResult.ofItem(item, null) else LibraryResult.ofError(SessionError.ERROR_UNKNOWN)
    }

    /**
     * Rebuilds a browsable container after a process restart, when the in-memory mapper
     * no longer knows it. Without this, Android Auto re-requesting a browsed playlist,
     * album, artist or genre by media id received an error and the entry would not open.
     */
    private suspend fun containerItem(id: MediaId): MediaItem? {
        val mediaType = when (id.type.lowercase()) {
            MediaType.PLAYLIST.name.lowercase() -> MediaMetadata.MEDIA_TYPE_PLAYLIST
            MediaType.ALBUM.name.lowercase() -> MediaMetadata.MEDIA_TYPE_ALBUM
            MediaType.ARTIST.name.lowercase() -> MediaMetadata.MEDIA_TYPE_ARTIST
            MediaType.GENRE.name.lowercase(),
            MediaType.SECTION.name.lowercase(),
            -> MediaMetadata.MEDIA_TYPE_MIXED
            else -> return null
        }
        // Do not verify by browsing: an empty/failed browse (signed-out source, empty
        // playlist, transient network) must not turn getItem into an error — Auto
        // shows "Couldn't get your selection" for ids it previously listed. Worst
        // case the car opens an empty list, which onGetChildren already handles.

        val localPlaylistTitle = if (
            id.sourceId == MediaId.LOCAL &&
            id.type.lowercase() == MediaType.PLAYLIST.name.lowercase()
        ) {
            repository.observePlaylists().first().firstOrNull { it.id == id }?.title
        } else {
            null
        }
        val title = localPlaylistTitle ?: if (
            id.type.equals(MediaType.SECTION.name, ignoreCase = true)
        ) {
            id.itemId.replaceFirstChar { it.uppercase() }
        } else {
            id.type.replaceFirstChar { it.uppercase() }
        }
        return MediaItem.Builder()
            .setMediaId(id.raw)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(mediaType)
                    .build(),
            )
            .build()
    }

    /** Stored title/artwork for a song from the local collections, without any network call. */
    private suspend fun localSong(id: MediaId): MediaContent.Song? {
        repository.observeFavorites().first().firstOrNull { it.id == id }?.let { return it }
        return repository.observeRecent().first().firstOrNull { it.id == id }
    }

    private fun searchParentId(query: String): String =
        SEARCH_PARENT_PREFIX + query.trim().lowercase(Locale.ROOT)

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> = backgroundFuture {
        val results = repository.search(query).getOrDefault(emptyList())
        val items = results.map(mapper::toMediaItem)
        searchCache.put(query, items)
        // Register the results as a browsable queue context, like onGetChildren does
        // for playlists. Without this a search-result tap could not be expanded into
        // its queue and fell back to the bare legacy item (no URI) — the player then
        // failed and Auto reported "Couldn't get your selection".
        cacheChildren(searchParentId(query), items)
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
        // Same queue registration as onSearch: whichever of the pair Auto calls, the
        // results must be expandable into a queue when a result is tapped.
        cacheChildren(searchParentId(query), items)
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
        val shuffleParent = current?.mediaId
            ?.takeIf { it.startsWith(SHUFFLE_PREFIX) }
            ?.removePrefix(SHUFFLE_PREFIX)
        val isSong = shuffleParent == null && current != null && current.mediaId.isNotBlank() &&
            MediaId(current.mediaId).type.equals(MediaType.SONG.name, ignoreCase = true)
        if (current != null && isSong) {
            // Warm the server while the queue/callback is being assembled.
            preload(MediaId(current.mediaId))
        }
        // The phone's MediaController has our package name; Android Auto/Assistant don't.
        val isExternalController = browser.packageName != context.packageName

        val resolved = when {
            current != null && shuffleParent != null -> {
                // The synthetic Shuffle row expands to the container's songs in random
                // order. Prefer the list Auto just browsed so it starts immediately.
                MediaItemsWithStartPosition(shuffledQueue(shuffleParent), 0, 0L)
            }

            current != null && isSong && !searchQuery.isNullOrBlank() -> {
                // Search result tap: use the results the car already received. If the
                // process was just recreated and the cache is gone, return the tapped
                // item immediately instead of re-running the search and timing out.
                val clicked = current
                // Keep the cached (playable) twin of the tapped song. Substituting the
                // tapped item itself reintroduced the bare legacy item (media id only,
                // no URI) at the start index whenever the tap carried a search query.
                val playable = searchCache.get(searchQuery).filter {
                    it.mediaId.isNotBlank() &&
                        MediaId(it.mediaId).type.equals(MediaType.SONG.name, ignoreCase = true)
                }
                val queue = playable.ifEmpty { listOf(clicked) }
                val index = queue.indexOfFirst { it.mediaId == clicked.mediaId }.takeIf { it >= 0 } ?: 0
                MediaItemsWithStartPosition(queue, index, startPositionMs)
            }

            current != null && isSong && isExternalController -> {
                // Car "play from media id": use the album/playlist the car just
                // browsed. Never block the selection on a cold playlist lookup; the
                // tapped item is made playable by sanitized() below if it arrived bare.
                val songId = MediaId(current.mediaId)
                // Queue contexts in order: the list Auto just browsed (playlists,
                // albums…) or searched, then the search cache by media id (legacy
                // search taps carry no query), then the slower collection lookup guarded
                // so a DB/network failure can never fail the whole selection — the
                // tapped item itself is always playable via ensurePlayable().
                val playable = cachedSongs(songParent[songId.raw])
                    .ifEmpty {
                        searchCache.findByMediaId(songId.raw).filter { it.isPlayableSong() }
                    }
                    .ifEmpty {
                        runCatching { queueForSong(songId) }.getOrDefault(emptyList())
                    }
                if (playable.isNotEmpty()) {
                    val index = playable.indexOfFirst { it.mediaId == songId.raw }
                        .takeIf { it >= 0 } ?: 0
                    MediaItemsWithStartPosition(playable, index, startPositionMs)
                } else {
                    MediaItemsWithStartPosition(listOf(current), 0, startPositionMs)
                }
            }

            current != null && isExternalController -> {
                // Container "play" from the car: reuse the list it just browsed.
                val cached = cachedSongs(current.mediaId)
                if (cached.isNotEmpty()) {
                    MediaItemsWithStartPosition(cached, 0, 0L)
                } else {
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
        // No branch may hand the player a bare legacy item (media id only): Auto's
        // playFromMediaId/search taps arrive that way, and an item without a URI
        // fails in the player with "Couldn't get your selection" on the car.
        resolved.sanitized()
    }

    /**
     * Android Auto's four root tabs: Home, Recents, Browse and Library. Each tab has
     * its own layout: Home uses wide category cards, Recents/Browse use square cover
     * grids and Library uses category list rows.
     */
    private fun localSections(): List<MediaContent.Section> = listOf(
        MediaContent.Section(
            id = MediaId.section(MediaId.LOCAL, "home"),
            title = "Home",
            icon = SectionIcon.HOME,
        ),
        MediaContent.Section(
            id = MediaId.section(MediaId.LOCAL, "recent"),
            title = "Recents",
            icon = SectionIcon.RECENT,
        ),
        MediaContent.Section(
            id = MediaId.section(MediaId.LOCAL, "browse"),
            title = "Browse",
            icon = SectionIcon.SEARCH,
        ),
        MediaContent.Section(
            id = MediaId.section(MediaId.LOCAL, "library"),
            title = "Library",
            icon = SectionIcon.PLAYLISTS,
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
                item.mediaId.startsWith(SHUFFLE_PREFIX) ->
                    shuffledQueue(item.mediaId.removePrefix(SHUFFLE_PREFIX))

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
        callbackScope.future { block() }

    private fun preload(id: MediaId) {
        preloadScope.launch { repository.preload(id) }
    }

    companion object {
        /** Legacy key Android Auto checks to enable voice search. */
        private const val SEARCH_SUPPORTED_KEY = "android.media.browse.SEARCH_SUPPORTED"

        private const val CHILD_CACHE_SIZE = 8

        /** Media id prefix for the synthetic "Shuffle" row at the top of a container. */
        private const val SHUFFLE_PREFIX = "buffomusic-shuffle:"

        /**
         * Internal-only parent id under which car search results are cached as a queue
         * context (see [cacheChildren]). Never exposed as a browsable item, so it is
         * never passed to the repository.
         */
        private const val SEARCH_PARENT_PREFIX = "buffomusic-search:"
    }
}
