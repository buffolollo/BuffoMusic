package com.buffomusic.sources.jellyfin

import com.buffomusic.core.data.SettingsKeys
import com.buffomusic.core.domain.AuthState
import com.buffomusic.core.domain.CredentialStore
import com.buffomusic.core.domain.Credentials
import com.buffomusic.core.domain.MusicSourceProvider
import com.buffomusic.core.domain.PlaylistMembershipProvider
import com.buffomusic.core.model.MediaContent
import com.buffomusic.core.model.MediaId
import com.buffomusic.core.model.SectionIcon
import com.buffomusic.core.model.StreamInfo
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * Jellyfin music provider. Everything is scoped to the user's Music library, so
 * Movies, TV, home videos, photos and other non-music libraries never leak into the
 * app. Playlists are additionally checked to ensure they contain audio only.
 */
@Singleton
class JellyfinProvider @Inject constructor(
    private val credentialStore: CredentialStore,
) : MusicSourceProvider, PlaylistMembershipProvider {

    override val sourceId: String = SOURCE_ID
    override val displayName: String = "Jellyfin"
    override val setupHint: String = "Sign in to your Jellyfin server in Settings."
    override val requiresSignIn: Boolean = true

    private val _authState = MutableStateFlow<AuthState>(AuthState.SignedOut)
    override val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = HttpClient(io.ktor.client.engine.okhttp.OkHttp) {
        install(ContentNegotiation) { json(json) }
    }

    private var serverUrl: String = ""
    private var token: String = ""
    private var userId: String = ""

    /** Whether the DataStore session has been loaded in this process. */
    @Volatile
    private var sessionLoaded = false

    /** Cached id of the Jellyfin view with CollectionType=music. */
    @Volatile
    private var musicLibraryId: String? = null

    /** Cached "this playlist contains only audio" decisions. */
    private val playlistMusicCache = ConcurrentHashMap<String, Boolean>()
    private val playlistArtworkCache = ConcurrentHashMap<String, String>()
    private val playlistProbeSemaphore = Semaphore(MAX_CONCURRENT_PLAYLIST_PROBES)

    override suspend fun restoreSession(): Result<Unit> = runCatching {
        serverUrl = credentialStore.get(SettingsKeys.JELLYFIN_SERVER).orEmpty().trimEnd('/')
        token = credentialStore.get(SettingsKeys.JELLYFIN_TOKEN).orEmpty()
        userId = credentialStore.get(SettingsKeys.JELLYFIN_USER_ID).orEmpty()
        resetLibraryCaches()
        _authState.value = if (serverUrl.isNotBlank() && token.isNotBlank() && userId.isNotBlank()) {
            AuthState.SignedIn
        } else {
            AuthState.SignedOut
        }
        sessionLoaded = true
    }

    override suspend fun authenticate(credentials: Credentials): Result<Unit> = runCatching {
        _authState.value = AuthState.Authenticating
        when (credentials) {
            is Credentials.Jellyfin -> {
                val url = credentials.serverUrl.trimEnd('/')
                val response = client.post("$url/Users/AuthenticateByName") {
                    // Jellyfin 12 disables legacy authorization: X-Emby-Authorization is
                    // ignored there, so send the same client info in Authorization too.
                    header(AUTH_HEADER, clientHeader())
                    header("Authorization", clientHeader())
                    header("Accept", ContentType.Application.Json.toString())
                    contentType(ContentType.Application.Json)
                    setBody(
                        JellyfinAuthRequest(
                            username = credentials.username,
                            pw = credentials.password,
                            password = credentials.password,
                        ),
                    )
                }
                val bodyText = response.bodyAsText()
                if (response.status != HttpStatusCode.OK) {
                    val detail = runCatching {
                        json.parseToJsonElement(bodyText).jsonObject["message"]?.toString()
                    }
                        .getOrNull()
                        ?.trim('"')
                        ?.take(120)
                        ?: bodyText.take(120)
                    throw IllegalStateException(
                        "Jellyfin sign-in failed (${response.status.value})" +
                            detail?.let { ": $it" }.orEmpty(),
                    )
                }
                val body: JellyfinAuthResponse = json.decodeFromString(bodyText)
                serverUrl = url
                token = body.token
                userId = body.userId
                if (token.isBlank() || userId.isBlank()) {
                    throw IllegalStateException("Jellyfin returned an empty session token")
                }
            }

            is Credentials.Token -> {
                serverUrl = credentials.serverUrl.trimEnd('/')
                token = credentials.token
                userId = credentialStore.get(SettingsKeys.JELLYFIN_USER_ID).orEmpty()
                if (userId.isBlank()) {
                    throw IllegalStateException("Missing Jellyfin user id; sign in with username first.")
                }
            }

            is Credentials.YouTube ->
                throw IllegalArgumentException("Jellyfin cannot use YouTube server credentials")
        }
        resetLibraryCaches()
        credentialStore.put(SettingsKeys.JELLYFIN_SERVER, serverUrl)
        credentialStore.put(SettingsKeys.JELLYFIN_TOKEN, token)
        credentialStore.put(SettingsKeys.JELLYFIN_USER_ID, userId)
        _authState.value = AuthState.SignedIn
        sessionLoaded = true
    }.onFailure { error ->
        _authState.value = AuthState.Error(error.message ?: "Jellyfin sign-in failed")
    }

    override suspend fun signOut() {
        credentialStore.removeAll("jellyfin.")
        serverUrl = ""
        token = ""
        userId = ""
        resetLibraryCaches()
        _authState.value = AuthState.SignedOut
        sessionLoaded = true
    }

    override suspend fun rootSections(): List<MediaContent.Section> {
        ensureSessionLoaded()
        if (_authState.value !is AuthState.SignedIn) return emptyList()
        return listOf(
            section("recent", "Recently Added", SectionIcon.RECENT),
            section("albums", "Albums", SectionIcon.JELLYFIN),
            section("artists", "Artists", SectionIcon.JELLYFIN),
            section("songs", "Songs", SectionIcon.JELLYFIN),
            section("genres", "Genres", SectionIcon.JELLYFIN),
            section("playlists", "Playlists", SectionIcon.PLAYLISTS),
        )
    }

    override suspend fun children(parentId: MediaId): Result<List<MediaContent>> = runCatching {
        ensureSessionLoaded()
        requireSignedIn()
        when (parentId.type.lowercase()) {
            "section" -> when (parentId.itemId) {
                "recent" -> musicItems(
                    "includeItemTypes=Audio",
                    "limit=40",
                    "sortBy=DateCreated",
                    "sortOrder=Descending",
                ).items.map(::toSong)

                "albums" -> musicItems(
                    "includeItemTypes=MusicAlbum",
                    "limit=500",
                    "sortBy=SortName",
                ).items.map(::toAlbum)

                "artists" -> artists().items.map(::toArtist)

                "songs" -> musicItems(
                    "includeItemTypes=Audio",
                    "limit=500",
                    "sortBy=SortName",
                ).items.map(::toSong)

                "genres" -> genres().items.map(::toGenre)

                "playlists" -> musicPlaylists()

                else -> emptyList()
            }

            "artist" -> artistChildren(parentId.itemId)

            "album" -> itemsUnder(
                parentId.itemId,
                "includeItemTypes=Audio",
                "limit=500",
                "sortBy=ParentIndexNumber,IndexNumber,SortName",
            ).items.map(::toSong)

            "playlist" -> playlistSongs(parentId.itemId)

            "genre" -> musicItems(
                "genreIds=${parentId.itemId}",
                "includeItemTypes=Audio",
                "limit=500",
                "sortBy=SortName",
            ).items.map(::toSong)

            "song" -> listOf(song(parentId).getOrThrow())

            else -> emptyList()
        }
    }

    /**
     * Jellyfin playlists can contain movies/videos. Only audio-only playlists are
     * exposed; mixed or video playlists are filtered out.
     */
    private suspend fun musicPlaylists(): List<MediaContent.Playlist> =
        musicPlaylistsFrom(allPlaylists())

    private suspend fun musicPlaylistsFrom(
        candidates: List<JellyfinItemDto>,
    ): List<MediaContent.Playlist> = supervisorScope {
        candidates.map { playlist ->
            async {
                if (isMusicPlaylist(playlist)) toPlaylist(playlist) else null
            }
        }.awaitAll().filterNotNull()
    }

    private suspend fun isMusicPlaylist(playlist: JellyfinItemDto): Boolean {
        playlistMusicCache[playlist.id]?.let { return it }

        val mediaType = playlist.mediaType.orEmpty()
        val result: Boolean? = when {
            mediaType.equals("Video", ignoreCase = true) -> false
            playlist.childCount == 0 -> false
            else -> playlistProbeSemaphore.withPermit {
                runCatching {
                    val sample = playlistItems(playlist.id, limit = PLAYLIST_PROBE_SIZE)
                    val audio = sample.filter { it.isAudio() }
                    val music = audio.isNotEmpty() && audio.size == sample.size
                    if (music) {
                        audio.firstOrNull()?.let { first ->
                            artworkForSong(first)?.let { url ->
                                playlistArtworkCache[playlist.id] = url
                            }
                        }
                    }
                    music
                }.getOrNull()
            }
        }
        return result?.also { playlistMusicCache[playlist.id] = it } ?: false
    }

    private suspend fun allPlaylists(): List<JellyfinItemDto> = queryItems(
        "recursive=true",
        "includeItemTypes=Playlist",
        "limit=200",
        "sortBy=SortName",
    ).items.filter { it.type.equals("Playlist", ignoreCase = true) }

    /**
     * An artist page opens its albums first, then falls back to individual tracks
     * for artists whose music is not grouped into albums.
     */
    private suspend fun artistChildren(artistId: String): List<MediaContent> {
        val albums = musicItems(
            "albumArtistIds=$artistId",
            "includeItemTypes=MusicAlbum",
            "limit=200",
            "sortBy=ProductionYear,SortName",
        ).items.map(::toAlbum)
        if (albums.isNotEmpty()) return albums

        return musicItems(
            "artistIds=$artistId",
            "includeItemTypes=Audio",
            "limit=500",
            "sortBy=SortName",
        ).items.map(::toSong)
    }

    private suspend fun playlistSongs(playlistId: String): List<MediaContent.Song> {
        val tracks = mutableListOf<JellyfinItemDto>()
        var startIndex = 0
        while (true) {
            val page = playlistItems(playlistId, PLAYLIST_PAGE_SIZE, startIndex)
            tracks += page.filter { it.isAudio() }
            if (page.size < PLAYLIST_PAGE_SIZE) break
            startIndex += PLAYLIST_PAGE_SIZE
        }
        return tracks.map(::toSong)
    }

    /**
     * Fallback for a car playback request that arrives after the browse-time mapping
     * was lost (process restart). Normally the repository already knows the playlist.
     */
    override suspend fun playlistForSong(songId: MediaId): Result<MediaId?> = runCatching {
        ensureSessionLoaded()
        requireSignedIn()

        // Fast path for car playback: one item lookup is enough to queue the song's
        // album. Do not scan every playlist here; that delay surfaced as Android
        // Auto's "Getting your selection..." before playback started.
        val dto = item(songId.itemId)
        val albumId = dto.albumId?.takeIf { it.isNotBlank() }
        if (albumId != null) {
            return@runCatching MediaId.of(SOURCE_ID, "album", albumId)
        }

        // No album (e.g. a single): fall back to playlist membership.
        musicPlaylists().firstOrNull { playlist ->
            playlistSongs(playlist.id.itemId).any { it.id.itemId == songId.itemId }
        }?.id
    }

    override suspend fun search(query: String): Result<List<MediaContent>> = runCatching {
        ensureSessionLoaded()
        // Jellyfin is optional; a signed-out library contributes no search results
        // instead of failing the whole search (YouTube is the primary source).
        if (_authState.value !is AuthState.SignedIn) return@runCatching emptyList()
        requireSignedIn()
        if (query.isBlank()) return@runCatching emptyList()

        val term = encode(query)
        val libraryItems = musicItems(
            "searchTerm=$term",
            "includeItemTypes=Audio,MusicAlbum,MusicArtist",
            "limit=50",
            "sortBy=SortName",
        ).items.mapNotNull(::toSearchContent)

        // Playlists live outside the music view, so search them separately and keep
        // only the ones that are audio-only.
        val playlistCandidates = queryItems(
            "recursive=true",
            "searchTerm=$term",
            "includeItemTypes=Playlist",
            "limit=15",
        ).items
        val playlistItems = musicPlaylistsFrom(playlistCandidates)

        (libraryItems + playlistItems).distinctBy { it.id.raw }
    }

    override suspend fun song(id: MediaId): Result<MediaContent.Song> = runCatching {
        ensureSessionLoaded()
        requireSignedIn()
        toSong(item(id.itemId))
    }

    override suspend fun resolve(songId: MediaId): Result<StreamInfo> = runCatching {
        ensureSessionLoaded()
        requireSignedIn()
        StreamInfo(
            url = "$serverUrl/Audio/${songId.itemId}/stream?Static=true&api_key=$token",
            headers = mapOf(
                "X-Emby-Token" to token,
                "Authorization" to clientHeader(token),
            ),
            mimeType = "audio/mpeg",
        )
    }

    private fun requireSignedIn() {
        check(_authState.value is AuthState.SignedIn) { "Jellyfin is not signed in" }
    }

    /**
     * Android Auto can start the playback service in a fresh process without opening
     * Settings. Load the stored Jellyfin token on first provider access so the Music
     * sources node is never empty just because restoreSession() was never called.
     */
    private suspend fun ensureSessionLoaded() {
        if (sessionLoaded) return
        restoreSession()
    }

    private fun resetLibraryCaches() {
        musicLibraryId = null
        playlistMusicCache.clear()
        playlistArtworkCache.clear()
    }

    /** The user's Music library view; every browse query is scoped to this id. */
    private suspend fun musicLibraryId(): String {
        musicLibraryId?.let { return it }
        val views = userViews()
        val music = views.firstOrNull {
            it.collectionType.equals("music", ignoreCase = true)
        } ?: views.firstOrNull {
            it.name.equals("Music", ignoreCase = true)
        } ?: throw IllegalStateException(
            "No Music library found on this Jellyfin server. " +
                "Create or expose a music library in Jellyfin first.",
        )
        if (music.id.isBlank()) {
            throw IllegalStateException("Jellyfin returned a Music library without an id")
        }
        musicLibraryId = music.id
        return music.id
    }

    private suspend fun userViews(): List<JellyfinItemDto> {
        val response = client.get("$serverUrl/UserViews?userId=$userId") {
            header("X-Emby-Token", token)
            header("Authorization", clientHeader(token))
        }
        if (response.status == HttpStatusCode.OK) {
            return response.body<JellyfinItemsResponse>().items
        }
        if (response.status == HttpStatusCode.NotFound) {
            // Compatibility with older Jellyfin versions.
            return client.get("$serverUrl/Users/$userId/Views") {
                header("X-Emby-Token", token)
                header("Authorization", clientHeader(token))
            }.body<JellyfinItemsResponse>().items
        }
        throw IllegalStateException(
            "Jellyfin could not load libraries (${response.status.value})",
        )
    }

    private suspend fun artists(): JellyfinItemsResponse = query(
        "/Artists",
        "userId=$userId",
        "parentId=${musicLibraryId()}",
        "limit=500",
        "sortBy=SortName",
    )

    private suspend fun genres(): JellyfinItemsResponse = query(
        "/Genres",
        "userId=$userId",
        "parentId=${musicLibraryId()}",
        "includeItemTypes=MusicAlbum",
        "limit=200",
        "sortBy=SortName",
    )

    /** Items inside the Music library. */
    private suspend fun musicItems(vararg params: String): JellyfinItemsResponse = queryItems(
        "parentId=${musicLibraryId()}",
        "recursive=true",
        *params,
    )

    /** Items inside an album or playlist. */
    private suspend fun itemsUnder(parentId: String, vararg params: String): JellyfinItemsResponse =
        queryItems(
            "parentId=$parentId",
            "recursive=true",
            *params,
        )

    private suspend fun playlistItems(
        playlistId: String,
        limit: Int,
        startIndex: Int = 0,
    ): List<JellyfinItemDto> = query(
        "/Playlists/$playlistId/Items",
        "userId=$userId",
        "startIndex=$startIndex",
        "limit=$limit",
    ).items

    private suspend fun queryItems(vararg params: String): JellyfinItemsResponse =
        query("/Items", "userId=$userId", *params)

    private suspend fun item(itemId: String): JellyfinItemDto =
        client.get("$serverUrl/Items/$itemId?userId=$userId&$ITEM_FIELDS") {
            header("X-Emby-Token", token)
            header("Authorization", clientHeader(token))
        }.body()

    private suspend fun query(path: String, vararg params: String): JellyfinItemsResponse {
        val suffix = "?" + (params.toList() + ITEM_FIELDS).joinToString("&")
        return client.get("$serverUrl$path$suffix") {
            header("X-Emby-Token", token)
            header("Authorization", clientHeader(token))
        }.body()
    }

    private fun section(key: String, title: String, icon: SectionIcon) = MediaContent.Section(
        id = MediaId.section(SOURCE_ID, key),
        title = title,
        icon = icon,
    )

    private fun imageUrl(itemId: String): String =
        "$serverUrl/Items/$itemId/Images/Primary?maxWidth=$IMAGE_MAX_SIZE" +
            "&format=Jpg&api_key=$token"

    /** Containers only use their own artwork; never a stray child album image. */
    private fun artworkForItem(dto: JellyfinItemDto): String? =
        if (dto.imageTags?.containsKey("Primary") == true) imageUrl(dto.id) else null

    /**
     * Tracks and playlists use their album cover. Per-track primary images are
     * often tiny embedded thumbnails, while the album's primary image is the
     * full-resolution cover every other music app shows.
     */
    private fun artworkForSong(dto: JellyfinItemDto): String? = when {
        !dto.albumId.isNullOrBlank() -> imageUrl(dto.albumId)
        dto.imageTags?.containsKey("Primary") == true -> imageUrl(dto.id)
        else -> null
    }

    private fun toSearchContent(dto: JellyfinItemDto): MediaContent? = when (dto.type.lowercase()) {
        "audio" -> toSong(dto)
        "musicalbum" -> toAlbum(dto)
        "musicartist" -> toArtist(dto)
        "playlist" -> toPlaylist(dto)
        else -> null
    }

    private fun toSong(dto: JellyfinItemDto) = MediaContent.Song(
        id = MediaId.of(SOURCE_ID, "song", dto.id),
        title = dto.name,
        subtitle = jellyfinArtist(dto),
        album = dto.album,
        artworkUri = artworkForSong(dto),
        durationMs = (dto.runTimeTicks ?: 0L) / 10_000L,
        trackNumber = dto.indexNumber ?: 0,
    )

    /**
     * Jellyfin and YouTube songs share queues/recents. Keep the source visible on
     * Jellyfin rows so "Toto" is unambiguous, while YouTube rows stay unchanged.
     */
    private fun jellyfinArtist(dto: JellyfinItemDto): String {
        val artist = listOfNotNull(
            dto.artists?.joinToString(", ")?.takeIf { it.isNotBlank() },
            dto.albumArtists
                ?.mapNotNull { pair -> pair.name?.takeIf { it.isNotBlank() } }
                ?.joinToString(", ")
                ?.takeIf { it.isNotBlank() },
            dto.albumArtist?.takeIf { it.isNotBlank() },
        ).firstOrNull()
        return if (artist.isNullOrBlank()) displayName else "$artist - $displayName"
    }

    private fun toAlbum(dto: JellyfinItemDto) = MediaContent.Album(
        id = MediaId.of(SOURCE_ID, "album", dto.id),
        title = dto.name,
        subtitle = listOfNotNull(
            dto.albumArtist?.takeIf { it.isNotBlank() },
            dto.albumArtists
                ?.mapNotNull { pair -> pair.name?.takeIf { it.isNotBlank() } }
                ?.joinToString(", ")
                ?.takeIf { it.isNotBlank() },
            dto.artists?.joinToString(", ")?.takeIf { it.isNotBlank() },
        ).firstOrNull(),
        artworkUri = artworkForItem(dto),
    )

    private fun toArtist(dto: JellyfinItemDto) = MediaContent.Artist(
        id = MediaId.of(SOURCE_ID, "artist", dto.id),
        title = dto.name,
        artworkUri = artworkForItem(dto),
    )

    private fun toPlaylist(dto: JellyfinItemDto) = MediaContent.Playlist(
        id = MediaId.of(SOURCE_ID, "playlist", dto.id),
        title = dto.name,
        subtitle = dto.childCount?.takeIf { it > 0 }?.let {
            if (it == 1) "1 track" else "$it tracks"
        },
        artworkUri = playlistArtworkCache[dto.id]?.takeIf { it.isNotBlank() },
        songCount = dto.childCount ?: 0,
    )

    private fun toGenre(dto: JellyfinItemDto) = MediaContent.Genre(
        id = MediaId.of(SOURCE_ID, "genre", dto.id),
        title = dto.name,
    )

    private fun JellyfinItemDto.isAudio(): Boolean =
        type.equals("Audio", ignoreCase = true) ||
            mediaType.equals("Audio", ignoreCase = true)

    private fun clientHeader(token: String = "") =
        "MediaBrowser Client=\"BuffoMusic\", Device=\"Android\", " +
            "DeviceId=\"buffomusic-android\", Version=\"1.0\", Token=\"$token\""

    private fun encode(value: String) =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private companion object {
        const val SOURCE_ID = "jellyfin"
        const val AUTH_HEADER = "X-Emby-Authorization"
        const val PLAYLIST_PAGE_SIZE = 200
        const val PLAYLIST_PROBE_SIZE = 50
        const val MAX_CONCURRENT_PLAYLIST_PROBES = 8
        const val IMAGE_MAX_SIZE = 512

        // List responses omit artists/album/artwork unless requested explicitly,
        // which is why some rows showed "Unknown artist" and no cover.
        const val ITEM_FIELDS =
            "Fields=Artists,AlbumArtists,AlbumArtist,Album,RunTimeTicks,IndexNumber," +
                "ImageTags,ChildCount,Genres"
    }
}
