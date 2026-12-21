package com.buffomusic.sources.youtube

import com.buffomusic.core.domain.AuthState
import com.buffomusic.core.domain.Credentials
import com.buffomusic.core.domain.MusicSourceProvider
import com.buffomusic.core.domain.RecommendationProvider
import com.buffomusic.core.domain.SearchArtistResolver
import com.buffomusic.core.model.MediaContent
import com.buffomusic.core.model.MediaId
import com.buffomusic.core.model.SectionIcon
import com.buffomusic.core.model.StreamInfo
import com.buffomusic.core.model.upgradeArtworkUri
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * YouTube needs no per-user sign-in: it is backed by the self-hosted BuffoMusicAPI
 * server, configured once in Settings. Searching is the primary entry point - by
 * voice or tap on the phone, and on Android Auto through the MediaLibrarySession
 * search callbacks.
 */
@Singleton
class YouTubeProvider @Inject constructor(
    private val resolver: StreamResolver,
) : MusicSourceProvider, SearchArtistResolver, RecommendationProvider {

    override val sourceId: String = SOURCE_ID
    override val displayName: String = "YouTube"
    override val setupHint: String = "Add your BuffoMusic server address and API key in Settings."
    override val searchPriority: Int = 10

    private val _authState = MutableStateFlow<AuthState>(AuthState.SignedOut)
    override val authState: StateFlow<AuthState> = _authState.asStateFlow()

    /** Small in-memory cache so a search result can later be resolved by media id. */
    private val tracks = ConcurrentHashMap<String, ResolvedTrack>()

    /** Whether the stored server configuration has been loaded in this process. */
    @Volatile
    private var sessionLoaded = false
    private val sessionLock = Mutex()

    /** Search results are cheap to reuse for a short while (typing, paging, Auto browse). */
    private data class CachedSearch(val results: List<MediaContent>, val at: Long)
    private val searchCache = ConcurrentHashMap<String, CachedSearch>()
    private val searchInflight = ConcurrentHashMap<String, CompletableDeferred<List<MediaContent>>>()

    /** De-duplicates early `/track` calls so a tap only warms the server once. */
    private val preloadInflight = ConcurrentHashMap.newKeySet<String>()

    override suspend fun authenticate(credentials: Credentials): Result<Unit> = runCatching {
        val youtube = credentials as? Credentials.YouTube
            ?: throw IllegalArgumentException("Unsupported credentials for YouTube")
        _authState.value = AuthState.Authenticating
        resolver.configure(youtube.serverUrl, youtube.apiKey).getOrThrow()
        clearCaches()
        sessionLoaded = true
        _authState.value = AuthState.SignedIn
    }.onFailure { error ->
        _authState.value = AuthState.Error(
            error.message ?: "Could not connect to the BuffoMusic server",
        )
    }

    override suspend fun restoreSession(): Result<Unit> = runCatching {
        _authState.value = if (resolver.isConfigured()) {
            AuthState.SignedIn
        } else {
            AuthState.SignedOut
        }
        sessionLoaded = true
    }

    /**
     * Loads the stored server configuration on first use. Android Auto can start this
     * process and immediately search/browse, so relying on the service's async startup
     * restore left the provider "signed out" and search results empty on a cold start.
     */
    private suspend fun ensureSessionLoaded() {
        if (sessionLoaded) return
        sessionLock.withLock {
            if (!sessionLoaded) restoreSession()
        }
    }

    override suspend fun signOut() {
        runCatching { resolver.clearConfiguration() }
        clearCaches()
        sessionLoaded = true
        _authState.value = AuthState.SignedOut
    }

    override suspend fun rootSections(): List<MediaContent.Section> {
        ensureSessionLoaded()
        if (_authState.value !is AuthState.SignedIn) return emptyList()
        return listOf(
            MediaContent.Section(
                id = MediaId.section(SOURCE_ID, "home"),
                title = "YouTube",
                subtitle = "Voice search or tap",
                icon = SectionIcon.YOUTUBE,
            ),
        )
    }

    override suspend fun children(parentId: MediaId): Result<List<MediaContent>> = runCatching {
        ensureSessionLoaded()
        if (parentId.type.lowercase() == "section" && parentId.itemId == "home") {
            search("music").getOrThrow()
        } else {
            emptyList()
        }
    }

    override suspend fun search(query: String): Result<List<MediaContent>> = runCatching {
        ensureSessionLoaded()
        val key = query.trim().lowercase(Locale.ROOT)
        if (key.isEmpty()) return@runCatching emptyList()
        searchCache[key]?.let { cached ->
            if (fresh(cached)) return@runCatching cached.results
        }
        searchInflight[key]?.let { return@runCatching it.await() }
        val deferred = CompletableDeferred<List<MediaContent>>()
        searchInflight[key] = deferred
        val results = try {
            // The server enriches search results with the artist/uploader and
            // thumbnail through oEmbed, so no lazy per-row lookups are needed.
            resolver.search(query).getOrThrow()
                .map { track ->
                    tracks[track.videoId] = track
                    track.toSong()
                }
        } catch (error: Throwable) {
            searchInflight.remove(key, deferred)
            deferred.completeExceptionally(error)
            throw error
        }
        searchCache[key] = CachedSearch(results, System.currentTimeMillis())
        deferred.complete(results)
        searchInflight.remove(key, deferred)
        results
    }

    override suspend fun song(id: MediaId): Result<MediaContent.Song> = runCatching {
        ensureSessionLoaded()
        tracks[id.itemId]?.let { return@runCatching it.toSong(id) }

        // After a process restart the in-memory track is gone. Fetch full metadata
        // from the server (duration, artist, artwork) instead of showing placeholders.
        val resolved = resolver.track(id.itemId).getOrNull()
        if (resolved != null) {
            tracks[id.itemId] = resolved
            return@runCatching resolved.toSong(id)
        }
        MediaContent.Song(
            id = id,
            title = "YouTube track",
            artworkUri = highResThumbnailUrl(id.itemId),
        )
    }

    override suspend fun resolve(songId: MediaId): Result<StreamInfo> = runCatching {
        ensureSessionLoaded()
        // The stream URL only needs the video id, so playback starts immediately
        // even after a process restart (metadata is fetched separately when needed).
        val track = tracks[songId.itemId]
            ?: ResolvedTrack(videoId = songId.itemId, title = "YouTube track")
        val stream = resolver.resolve(track).getOrThrow()
        StreamInfo(
            url = stream.url,
            headers = stream.headers,
        )
    }

    /**
     * Calls `/api/v1/track/{id}` ahead of `/stream`. The server starts preparing and
     * caching the audio as a side effect, so the first stream request can begin
     * several seconds sooner.
     */
    override suspend fun preload(songId: MediaId) {
        val videoId = songId.itemId
        if (videoId.isBlank() || !preloadInflight.add(videoId)) return
        try {
            resolver.track(videoId).getOrNull()?.let { track ->
                tracks[videoId] = track
            }
        } finally {
            preloadInflight.remove(videoId)
        }
    }

    private fun fresh(cached: CachedSearch): Boolean =
        System.currentTimeMillis() - cached.at < SEARCH_TTL_MS

    override suspend fun resolveArtist(videoId: String): String? =
        resolver.resolveArtist(videoId)

    /**
     * Keeps playback going. The API has no "related" endpoint, so this searches by
     * the seed's artist (or title) and drops the seed itself.
     */
    override suspend fun recommendations(
        seed: MediaContent.Song,
        limit: Int,
    ): List<MediaContent.Song> = runCatching {
        val query = seed.subtitle?.takeIf { it.isNotBlank() }
            ?: seed.title.takeIf { it.isNotBlank() }
            ?: return@runCatching emptyList()
        resolver.search(query, limit.coerceIn(1, 50)).getOrDefault(emptyList())
            .filterNot { it.videoId == seed.id.itemId }
            .distinctBy { it.videoId }
            .map { track ->
                tracks[track.videoId] = track
                track.toSong()
            }
    }.getOrDefault(emptyList())

    private fun clearCaches() {
        searchCache.clear()
        searchInflight.clear()
        tracks.clear()
    }

    private fun ResolvedTrack.toSong(id: MediaId) =
        MediaContent.Song(
            id = id,
            title = title,
            subtitle = artist?.takeIf { it.isNotBlank() },
            artworkUri = artworkUri?.takeIf { it.isNotBlank() }?.let(::upgradeArtworkUri)
                ?: highResThumbnailUrl(videoId),
            durationMs = durationMs,
        )

    private fun ResolvedTrack.toSong(): MediaContent.Song =
        toSong(MediaId.of(SOURCE_ID, "song", videoId))

    companion object {
        const val SOURCE_ID = "youtube"
        private const val SEARCH_TTL_MS = 60_000L
    }
}
