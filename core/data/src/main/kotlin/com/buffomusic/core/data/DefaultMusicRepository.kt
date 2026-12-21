package com.buffomusic.core.data

import com.buffomusic.core.domain.AuthState
import com.buffomusic.core.domain.MusicRepository
import com.buffomusic.core.domain.MusicSourceRegistry
import com.buffomusic.core.domain.PlaylistMembershipProvider
import com.buffomusic.core.domain.RecommendationProvider
import com.buffomusic.core.model.MediaContent
import com.buffomusic.core.model.MediaId
import com.buffomusic.core.model.MediaType
import com.buffomusic.core.model.SectionIcon
import com.buffomusic.core.model.SourceInfo
import com.buffomusic.core.model.StreamInfo
import com.buffomusic.core.model.upgradeArtworkUri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DefaultMusicRepository @Inject constructor(
    private val registry: MusicSourceRegistry,
    private val database: LibraryDatabase,
) : MusicRepository {
    /** Song media id -> collection (playlist, album or genre) it was browsed from. */
    private val collectionBySong = ConcurrentHashMap<String, MediaId>()

    override fun observeSources(): Flow<List<SourceInfo>> {
        val flows = registry.all().map { provider ->
            provider.authState.map { state ->
                SourceInfo(
                    id = provider.sourceId,
                    displayName = provider.displayName,
                    signedIn = state is AuthState.SignedIn,
                )
            }
        }
        return if (flows.isEmpty()) {
            kotlinx.coroutines.flow.flowOf(emptyList())
        } else {
            combine(flows) { it.toList() }
        }
    }

    override suspend fun browse(parentId: MediaId): Result<List<MediaContent>> = runCatching {
        when {
            parentId.raw == MediaId.ROOT -> sourceSections()

            parentId.sourceId == MediaId.LOCAL -> when (parentId.itemId) {
                "home" -> homeFeed()
                "browse" -> browseCategories()
                "library" -> libraryCategories()
                "recent" -> observeRecent().first()
                "favorites" -> observeFavorites().first()
                "sources" -> sourceSections()

                "playlists" -> {
                    // Local playlists plus Jellyfin playlists when the source is signed in.
                    // Ask the source directly instead of checking its authState: a cold
                    // start may not have restored the stored session yet, which made
                    // Jellyfin playlists silently disappear until a later refresh.
                    val local = observePlaylists().first()
                    val jellyfin = runCatching {
                        registry.byId("jellyfin")
                            ?.children(MediaId.section("jellyfin", "playlists"))
                            ?.getOrDefault(emptyList())
                            .orEmpty()
                    }.getOrDefault(emptyList())
                    local + jellyfin
                }

                else -> if (parentId.type.equals(MediaType.PLAYLIST.name, ignoreCase = true)) {
                    browsePlaylist(parentId)
                } else {
                    emptyList()
                }
            }

            else -> {
                val children = registry.forMediaId(parentId).children(parentId).getOrThrow()
                val type = parentId.type.lowercase()
                if (type == MediaType.PLAYLIST.name.lowercase() ||
                    type == MediaType.ALBUM.name.lowercase() ||
                    type == MediaType.GENRE.name.lowercase()
                ) {
                    rememberCollectionSongs(parentId, children)
                }
                children
            }
        }
    }

    /**
     * Records which playlist a song came from while the car browses it. This is the
     * only reliable way to expand a later bare media-id playback request back into the
     * full playlist queue, including for sources whose playlists are not stored locally.
     */
    private suspend fun browsePlaylist(parentId: MediaId): List<MediaContent> {
        val songs = playlistSongs(parentId).getOrDefault(emptyList())
        rememberCollectionSongs(parentId, songs)
        return songs
    }

    private fun rememberCollectionSongs(parentId: MediaId, children: List<MediaContent>) {
        children.filterIsInstance<MediaContent.Song>().forEach { song ->
            collectionBySong[song.id.raw] = parentId
        }
    }

    private val ROOT_ORDER = listOf("local", "jellyfin", "youtube")

    /** Source sections shared by the library root and the car's "Music sources" node. */
    private suspend fun sourceSections(): List<MediaContent.Section> = registry.all()
        .flatMap { it.rootSections() }
        .sortedBy { ROOT_ORDER.indexOf(it.id.sourceId).let { i -> if (i < 0) 99 else i } }

    /**
     * Android Auto "Home" tab: a fast, personal shelf built from local room data and
     * the sources' root categories. No playlist probes here so the first car screen
     * appears immediately.
     */
    private suspend fun homeFeed(): List<MediaContent> {
        val favorites = observeFavorites().first()
        val recent = observeRecent().first()
        val localPlaylists = observePlaylists().first()
        val items = mutableListOf<MediaContent>()

        if (favorites.isNotEmpty()) {
            items += MediaContent.Section(
                id = MediaId.section(MediaId.LOCAL, "favorites"),
                title = "Liked songs",
                subtitle = trackCount(favorites.size),
                artworkUri = favorites.firstOrNull()?.artworkUri,
                icon = SectionIcon.FAVORITES,
            )
        }
        if (recent.isNotEmpty()) {
            items += MediaContent.Section(
                id = MediaId.section(MediaId.LOCAL, "recent"),
                title = "Recently played",
                subtitle = "Jump back in",
                artworkUri = recent.firstOrNull()?.artworkUri,
                icon = SectionIcon.RECENT,
            )
        }
        items += localPlaylists.take(5)
        items += sourceSections().filterNot {
            it.id.sourceId == "jellyfin" && it.id.itemId == "playlists"
        }
        return items.distinctBy { it.id.raw }.take(14)
    }

    /** Android Auto "Browse" tab: square category tiles for every source collection. */
    private suspend fun browseCategories(): List<MediaContent> {
        val favorites = observeFavorites().first()
        val localPlaylists = observePlaylists().first()
        val items = mutableListOf<MediaContent>()
        if (favorites.isNotEmpty()) {
            items += MediaContent.Section(
                id = MediaId.section(MediaId.LOCAL, "favorites"),
                title = "Favorites",
                subtitle = trackCount(favorites.size),
                artworkUri = favorites.firstOrNull()?.artworkUri,
                icon = SectionIcon.FAVORITES,
            )
        }
        if (localPlaylists.isNotEmpty()) {
            items += MediaContent.Section(
                id = MediaId.section(MediaId.LOCAL, "playlists"),
                title = "Playlists",
                subtitle = "Local and Jellyfin collections",
                artworkUri = localPlaylists.firstOrNull()?.artworkUri,
                icon = SectionIcon.PLAYLISTS,
            )
        }
        items += sourceSections().filterNot {
            localPlaylists.isNotEmpty() &&
                it.id.sourceId == "jellyfin" && it.id.itemId == "playlists"
        }
        return items.distinctBy { it.id.raw }
    }

    /** Android Auto "Library" tab: category list rows, in the order Spotify uses. */
    private suspend fun libraryCategories(): List<MediaContent> {
        val favorites = observeFavorites().first()
        val sourceByKey = sourceSections()
            .filter { it.id.sourceId == "jellyfin" }
            .associateBy { it.id.itemId }
        val rows = mutableListOf<MediaContent>()
        rows += MediaContent.Section(
            id = MediaId.section(MediaId.LOCAL, "playlists"),
            title = "Playlists",
            subtitle = "Local and Jellyfin collections",
            icon = SectionIcon.PLAYLISTS,
        )
        rows += MediaContent.Section(
            id = MediaId.section(MediaId.LOCAL, "favorites"),
            title = "Favorites",
            subtitle = if (favorites.isEmpty()) "No favorites yet" else trackCount(favorites.size),
            icon = SectionIcon.FAVORITES,
        )
        listOf("albums", "artists", "songs", "genres", "recent").forEach { key ->
            sourceByKey[key]?.let { rows += it }
        }
        rows += MediaContent.Section(
            id = MediaId.section(MediaId.LOCAL, "sources"),
            title = "Sources",
            subtitle = "Jellyfin and YouTube",
            icon = SectionIcon.JELLYFIN,
        )
        return rows
    }

    private fun trackCount(count: Int): String =
        if (count == 1) "1 track" else "$count tracks"

    /**
     * Search is the hottest path (typing, voice, Auto). Cache results per normalized
     * query and collapse concurrent identical searches into one fan-out — including
     * the debounce + IME submit pair and voice search arriving twice.
     */
    private data class CachedSearch(val results: List<MediaContent>, val at: Long)
    private val searchCache = ConcurrentHashMap<String, CachedSearch>()
    private val searchInflight = ConcurrentHashMap<String, Deferred<List<MediaContent>>>()
    private val searchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override suspend fun search(query: String): Result<List<MediaContent>> = runCatching {
        val key = query.trim().lowercase(Locale.ROOT)
        if (key.isEmpty()) return@runCatching emptyList()
        searchCache[key]?.let { cached ->
            if (System.currentTimeMillis() - cached.at < SEARCH_TTL_MS) return@runCatching cached.results
        }
        val deferred = searchInflight.computeIfAbsent(key) {
            searchScope.async { computeSearch(query.trim()) }
        }
        try {
            val results = deferred.await()
            searchCache[key] = CachedSearch(results, System.currentTimeMillis())
            results
        } finally {
            searchInflight.remove(key, deferred)
        }
    }

    private suspend fun computeSearch(query: String): List<MediaContent> = coroutineScope {
        // Every provider owns its own sign-in/session state and returns an empty list
        // when it is signed out. Filtering on authState here used to race the async
        // session restore after a cold start and silently drop YouTube from search.
        // Sort by search priority so the primary source's relevance order leads the
        // merged list; within a provider the API's order is untouched.
        val providers = registry.all()
            .sortedByDescending { it.searchPriority }
        val outcomes = providers
            .map { provider -> async { provider.search(query) } }
            .awaitAll()
        val results = outcomes
            .flatMap { it.getOrDefault(emptyList()) }
            // Stable type grouping only: songs first, then containers. Crucially, do
            // NOT sort by title here: that destroyed each provider's relevance order
            // and buried the API's top hit ("R U Mine?" by Arctic Monkeys) under every
            // other Arctic Monkeys track and every cover with a similar title.
            .sortedBy { content ->
                when (content) {
                    is MediaContent.Song -> 0
                    is MediaContent.Album -> 1
                    is MediaContent.Artist -> 2
                    is MediaContent.Playlist -> 3
                    is MediaContent.Genre -> 4
                    is MediaContent.Section -> 5
                }
            }
        // Surface a real failure (server unreachable, not configured) instead of
        // reporting "no results" when a queried source could not search. Prefer a
        // failure from the primary/no-sign-in source (YouTube) over optional ones.
        if (results.isEmpty()) {
            val failure = providers.zip(outcomes)
                .firstOrNull { (provider, outcome) ->
                    !provider.requiresSignIn && outcome.isFailure
                }
                ?.second
                ?.exceptionOrNull()
                ?: outcomes.firstNotNullOfOrNull { it.exceptionOrNull() }
            if (failure != null) throw failure
        }
        results
    }

    override suspend fun song(id: MediaId): Result<MediaContent.Song> =
        registry.forMediaId(id).song(id)

    override suspend fun resolve(id: MediaId): Result<StreamInfo> =
        registry.forMediaId(id).resolve(id)

    override suspend fun preload(id: MediaId) {
        runCatching { registry.forMediaId(id).preload(id) }
    }

    override suspend fun recommendations(
        seed: MediaContent.Song,
        limit: Int,
    ): Result<List<MediaContent.Song>> = runCatching {
        val provider = runCatching { registry.forMediaId(seed.id) }.getOrNull()
            ?: return@runCatching emptyList()
        (provider as? RecommendationProvider)?.recommendations(seed, limit).orEmpty()
            .filterNot { it.id == seed.id }
    }

    override fun observeRecent(): Flow<List<MediaContent.Song>> =
        database.recentSongs().observeRecent().map { rows -> rows.map { it.toSong() } }

    override fun observeFavorites(): Flow<List<MediaContent.Song>> =
        database.favoriteSongs().observeFavorites().map { rows -> rows.map { it.toSong() } }

    override suspend fun recordPlayed(song: MediaContent.Song) {
        // A song can be tapped before the UI has enriched its artist, and after a
        // process restart only the media id survives. Recover missing fields from
        // the owning source so recents never stay stuck on "Unknown artist".
        val needsTitle = song.title.isBlank() || song.title == UNKNOWN_TITLE
        val enriched = if (needsTitle || song.subtitle.isNullOrBlank() || song.artworkUri.isNullOrBlank()) {
            runCatching { song(song.id).getOrNull() }.getOrNull()
        } else {
            null
        }
        val stored = song.copy(
            // A synthesized fallback item (cold car selection) carries "Unknown";
            // never persist that placeholder over the real title.
            title = if (needsTitle) enriched?.title?.takeIf { it.isNotBlank() } ?: song.title else song.title,
            subtitle = song.subtitle?.takeIf { it.isNotBlank() } ?: enriched?.subtitle,
            artworkUri = upgradeArtworkUri(song.artworkUri ?: enriched?.artworkUri),
            durationMs = song.durationMs.takeIf { it > 0 } ?: enriched?.durationMs ?: 0L,
            album = song.album ?: enriched?.album,
            trackNumber = song.trackNumber.takeIf { it > 0 } ?: enriched?.trackNumber ?: 0,
        )
        database.recentSongs().upsert(
            RecentSongEntity(
                mediaId = stored.id.raw,
                title = stored.title,
                subtitle = stored.subtitle,
                artworkUri = stored.artworkUri,
                playedAt = System.currentTimeMillis(),
            ),
        )
        database.recentSongs().trim()
    }

    override suspend fun toggleFavorite(song: MediaContent.Song) {
        val dao = database.favoriteSongs()
        if (dao.exists(song.id.raw)) {
            dao.delete(song.id.raw)
        } else {
            dao.upsert(
                FavoriteSongEntity(
                    mediaId = song.id.raw,
                    title = song.title,
                    subtitle = song.subtitle,
                    artworkUri = upgradeArtworkUri(song.artworkUri),
                    addedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    override suspend fun isFavorite(id: MediaId): Boolean = database.favoriteSongs().exists(id.raw)

    override fun observePlaylists(): Flow<List<MediaContent.Playlist>> =
        database.playlists().observePlaylists().flatMapLatest { rows ->
            // Fetch artwork for each playlist from its first song
            val playlistsWithArtwork = rows.map { row ->
                val firstSongArtwork = database.playlists().songs(row.id)
                    .firstOrNull()
                    ?.artworkUri
                MediaContent.Playlist(
                    id = MediaId.of(MediaId.LOCAL, "playlist", row.id),
                    title = row.name,
                    subtitle = if (row.songCount == 1) "1 track" else "${row.songCount} tracks",
                    artworkUri = upgradeArtworkUri(firstSongArtwork),
                    songCount = row.songCount,
                )
            }
            flowOf(playlistsWithArtwork)
        }

    override suspend fun playlistSongs(id: MediaId): Result<List<MediaContent.Song>> = runCatching {
        if (id.sourceId == MediaId.LOCAL && id.type.lowercase() == "playlist") {
            database.playlists().songs(id.itemId).map { it.toSong() }
        } else {
            registry.forMediaId(id).children(id).getOrDefault(emptyList())
                .filterIsInstance<MediaContent.Song>()
        }
    }

    override suspend fun createPlaylist(
        name: String,
        songs: List<MediaContent.Song>,
    ): Result<MediaId> = runCatching {
        require(name.isNotBlank()) { "Playlist name is empty" }
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val dao = database.playlists()
        dao.upsertPlaylist(PlaylistEntity(id, name.trim(), now, now))
        if (songs.isNotEmpty()) dao.insertSongs(songs.mapIndexed { index, song -> song.toEntity(id, index) })
        MediaId.of(MediaId.LOCAL, "playlist", id)
    }

    override suspend fun renamePlaylist(id: MediaId, name: String): Result<Unit> = runCatching {
        requireLocalPlaylist(id)
        require(name.isNotBlank()) { "Playlist name is empty" }
        database.playlists().rename(id.itemId, name.trim(), System.currentTimeMillis())
    }

    override suspend fun deletePlaylist(id: MediaId): Result<Unit> = runCatching {
        requireLocalPlaylist(id)
        val dao = database.playlists()
        dao.clearSongs(id.itemId)
        dao.deletePlaylist(id.itemId)
    }

    override suspend fun addToPlaylist(id: MediaId, song: MediaContent.Song): Result<Unit> = runCatching {
        requireLocalPlaylist(id)
        val dao = database.playlists()
        val next = (dao.songs(id.itemId).maxOfOrNull { it.position } ?: -1) + 1
        dao.insertSongs(listOf(song.toEntity(id.itemId, next)))
        touch(id)
    }

    override suspend fun removeFromPlaylist(id: MediaId, position: Int): Result<Unit> = runCatching {
        requireLocalPlaylist(id)
        val dao = database.playlists()
        val updated = dao.songs(id.itemId).filterNot { it.position == position }
            .mapIndexed { index, row -> row.copy(position = index, rowId = 0) }
        dao.replaceSongs(id.itemId, updated)
        touch(id)
    }

    override suspend fun moveInPlaylist(id: MediaId, from: Int, to: Int): Result<Unit> = runCatching {
        requireLocalPlaylist(id)
        if (from == to) return@runCatching
        val dao = database.playlists()
        val rows = dao.songs(id.itemId).toMutableList()
        if (from !in rows.indices || to !in rows.indices) return@runCatching
        val moved = rows.removeAt(from)
        rows.add(to.coerceIn(0, rows.size), moved)
        dao.replaceSongs(id.itemId, rows.mapIndexed { index, row -> row.copy(position = index, rowId = 0) })
        touch(id)
    }

    override suspend fun playlistForSong(songId: MediaId): Result<MediaId?> = runCatching {
        collectionBySong[songId.raw]
            ?: if (songId.sourceId == MediaId.LOCAL) {
                database.playlists().findByMediaId(songId.raw)
                    ?.let { MediaId.of(MediaId.LOCAL, MediaType.PLAYLIST.name.lowercase(), it.playlistId) }
            } else {
                (registry.byId(songId.sourceId) as? PlaylistMembershipProvider)
                    ?.playlistForSong(songId)?.getOrNull()
            }
    }

    override suspend fun exportPlaylists(): Result<String> = runCatching {
        val dao = database.playlists()
        val backup = PlaylistBackup(
            playlists = dao.observePlaylists().first().map { summary ->
                BackupPlaylist(
                    id = summary.id,
                    name = summary.name,
                    songs = dao.songs(summary.id).map { it.toBackupSong() },
                )
            },
        )
        json.encodeToString(backup)
    }

    override suspend fun importPlaylists(jsonText: String): Result<Int> = runCatching {
        val backup = json.decodeFromString<PlaylistBackup>(jsonText)
        val dao = database.playlists()
        val now = System.currentTimeMillis()
        backup.playlists.forEach { playlist ->
            val id = playlist.id.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            dao.upsertPlaylist(PlaylistEntity(id, playlist.name, now, now))
            dao.replaceSongs(
                id,
                playlist.songs.mapIndexed { index, song -> song.toEntity(id, index) },
            )
        }
        backup.playlists.size
    }

    private fun requireLocalPlaylist(id: MediaId) {
        require(id.sourceId == MediaId.LOCAL && id.type.lowercase() == "playlist") {
            "Jellyfin playlists cannot be edited locally"
        }
    }

    private suspend fun currentName(id: MediaId): String =
        database.playlists().observePlaylists().first()
            .firstOrNull { it.id == id.itemId }?.name.orEmpty()

    private suspend fun touch(id: MediaId) {
        val name = currentName(id)
        database.playlists().rename(id.itemId, name, System.currentTimeMillis())
    }

    private fun MediaContent.Song.toEntity(playlistId: String, position: Int) = PlaylistSongEntity(
        playlistId = playlistId,
        position = position,
        mediaId = id.raw,
        title = title,
        subtitle = subtitle,
        artworkUri = upgradeArtworkUri(artworkUri),
        durationMs = durationMs,
    )

    private fun PlaylistSongEntity.toSong() = MediaContent.Song(
        id = MediaId(mediaId),
        title = title,
        subtitle = subtitle,
        artworkUri = upgradeArtworkUri(artworkUri),
        durationMs = durationMs,
    )

    private fun PlaylistSongEntity.toBackupSong() = BackupSong(
        mediaId = mediaId,
        title = title,
        subtitle = subtitle,
        artworkUri = upgradeArtworkUri(artworkUri),
        durationMs = durationMs,
    )

    private fun BackupSong.toEntity(playlistId: String, position: Int) = PlaylistSongEntity(
        playlistId = playlistId,
        position = position,
        mediaId = mediaId,
        title = title,
        subtitle = subtitle,
        artworkUri = upgradeArtworkUri(artworkUri),
        durationMs = durationMs,
    )

    private fun RecentSongEntity.toSong() = MediaContent.Song(
        id = MediaId(mediaId),
        title = title,
        subtitle = subtitle,
        artworkUri = upgradeArtworkUri(artworkUri),
    )

    private fun FavoriteSongEntity.toSong() = MediaContent.Song(
        id = MediaId(mediaId),
        title = title,
        subtitle = subtitle,
        artworkUri = upgradeArtworkUri(artworkUri),
    )

    companion object {
        private const val UNKNOWN_TITLE = "Unknown"
        private const val SEARCH_TTL_MS = 60_000L
        private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    }
}
