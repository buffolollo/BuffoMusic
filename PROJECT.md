# BuffoMusic — project & codebase guide

A 100% Kotlin Android music player built with Jetpack Compose, AndroidX Media3 and a
clean/MVVM-style multi-module Gradle project. It plays audio from pluggable sources
(Jellyfin and YouTube today) through one `MediaLibraryService`, and exposes the same
library to the phone UI, the notification/media buttons and Android Auto.

---

## 1. At a glance

| Item | Value |
|---|---|
| Application id | `com.buffomusic.app` |
| Languages | Kotlin only (Compose UI, coroutines/Flow, serialization) |
| Architecture | MVVM + Clean-ish layering, one source interface, Hilt DI |
| Playback engine | Media3 `ExoPlayer` behind `Media3 MediaLibrarySession` |
| Car integration | Media3 `MediaLibraryService` (also registered as legacy `MediaBrowserService`) |
| minSdk / targetSdk / compileSdk | 30 / 36 / 35 |
| JVM target | 17 |
| Local persistence | Room + DataStore Preferences |
| Verification performed here | `assembleDebug` only — no device, emulator, ADB or Android Auto DHU |

---

## 2. Module map

```
:app                 Compose UI, navigation, theme, Hilt wiring (di/AppModule.kt)
:core:model          MediaId, MediaContent hierarchy, StreamInfo, SourceInfo, enums
:core:domain         Source SPI, repository interface, use cases, optional capabilities
:core:data           Room database, DataStore credentials, repository implementation
:core:media          PlaybackService, MediaLibrarySession callback, ExoPlayer, stream plumbing
:sources:jellyfin    Ktor-based Jellyfin provider + DTOs
:sources:youtube     YouTubeProvider + BuffoMusicAPI remote StreamResolver
```

Dependency direction is strictly inward: `app → sources/* → core/*`. Nothing in
`core` depends on a concrete source; sources are bound with a single `@Provides` in
`app/src/main/java/com/buffomusic/app/di/AppModule.kt`.

### Adding a source
1. Implement `MusicSourceProvider` in a new `:sources:<name>` module.
2. Add one `@Provides @Singleton` binding in `AppModule.kt` and include it in
   `provideRegistry(...)`.
3. Nothing in the player, browse tree or UI needs to change.

---

## 3. Domain model (`core:model`)

### `MediaId`
An inline value class carrying the routing information inside the opaque Media3 id:

```
<sourceId>|<type>|<itemId>
```

Examples: `jellyfin|song|abc123`, `youtube|song|dQw4w9WgXcQ`,
`local|playlist|<uuid>`, `local|section|recent`, `local|section|sources`.
`MediaId.ROOT = "root"` is the single tree root. Helpers: `of(...)` and `section(...)`;
accessors `sourceId`, `type`, `itemId`.

### `MediaContent` (sealed interface)
Common fields: `id`, `title`, `subtitle`, `artworkUri`.
Variants: `Song` (duration, album, track number), `Album`, `Artist`, `Playlist`
(song count), `Section` (icon). `SectionIcon` drives both the Compose tile fallback
icons and the car's category styling. `MediaType` enumerates SECTION / ARTIST /
ALBUM / PLAYLIST / SONG.

### `StreamInfo`
Resolved playable stream: `url`, request `headers`, optional `expiresAtMs`, `mimeType`.
Headers are needed because Media3 `DataSpec` has no per-request header field.

### `SourceInfo`
What Settings shows for a source: `id`, `displayName`, `signedIn`.

---

## 4. Domain contracts (`core:domain`)

- **`MusicSourceProvider`** — the single extension point: `sourceId`, `displayName`,
  `authState: StateFlow<AuthState>`, `setupHint`, `authenticate`, `restoreSession`,
  `signOut`, `rootSections`, `children`, `search`, `song`, `resolve`.
- **`AuthState`** — SignedOut / Authenticating / SignedIn / Error(message).
- **`Credentials`** — `Jellyfin(serverUrl, username, password)` or `Token(...)`.
- **`CredentialStore`** — small key/value abstraction so source modules don't depend on DataStore.
- **`MusicSourceRegistry`** / `DefaultMusicSourceRegistry` — routes a `MediaId`
  to its owning provider; rejects duplicate source ids.
- **`MusicRepository`** — the single entry point for both UI and session callback:
  browse/search/song/resolve, recents/favorites, local playlists CRUD, JSON backup/import,
  `playlistForSong(songId)` (playlist a song was browsed from / belongs to), and
  `recommendations(seed, limit)` (default: empty).
- **Use cases** — thin `invoke` wrappers (`BrowseLibraryUseCase`, `SearchMusicUseCase`,
  `ResolvePlaybackUseCase`, auth/session use cases, `Observe*` flows,
  `RecordPlaybackUseCase`, `ToggleFavoriteUseCase`, `PlaylistsUseCase`).
- **Optional capabilities** — `RecommendationProvider` (keeps queues non-empty),
  `SearchArtistResolver` (lazy artist enrichment) and `PlaylistMembershipProvider`
  (source-side fallback for locating a playlist after a process restart).

---

## 5. Data layer (`core:data`)

### Room — `LibraryDatabase`, version 4, `exportSchema = false`
| Table | Purpose |
|---|---|
| `recent_songs` | last 50 played tracks, ordered by `playedAt` |
| `favorite_songs` | favourited tracks, ordered by `addedAt` |
| `playlists` | locally created playlists (`name`, `createdAt`, `updatedAt`) |
| `playlist_songs` | tracks with full metadata so export/import works offline |

DAOs: `RecentSongDao`, `FavoriteSongDao`, `PlaylistDao`. `replaceSongs` is `@Transaction`.
The database uses `fallbackToDestructiveMigration()` — there are no hand-written migrations.

### `DataStoreCredentialStore`
`preferencesDataStore("buffomusic_credentials")`; supports get / put / remove /
`removeAll(prefix)`. Jellyfin credentials live here, never in plain files.

### `DefaultMusicRepository`
- **Browse**: root → source sections; `local|recent|favorites|playlists|sources` →
  local data (playlists merge Jellyfin playlists when signed in); other ids → provider.
  Browsing a playlist records a song → playlist mapping so a later car playback
  request can be expanded back into the full queue.
- **Search**: normalised-per-query cache (60 s TTL) plus `searchInflight` deduplication
  so debounce + IME submit + duplicate voice requests collapse into one fan-out.
  Results are sorted Songs → Albums → Artists → Playlists → Sections, then by title.
- **Recents**: `recordPlayed` enriches missing subtitle/artwork/duration/album from the
  owning source before upserting, then trims to 50.
- **Recommendations**: delegates to providers implementing `RecommendationProvider`.
- **Playlists**: create/rename/delete/add/remove/move, local-only editing;
  `exportPlaylists`/`importPlaylists` use the versioned `PlaylistBackup` JSON model.

`SettingsKeys` holds Jellyfin server/user-id/token/username keys plus the YouTube
server URL/API key used by the external BuffoMusicAPI service.

---

## 6. Playback engine (`core:media`)

### `PlayerProvider`
Singleton `ExoPlayer` with:
- `ResolvingDataSource.Factory` → `DefaultHttpDataSource.Factory` (custom User-Agent, 30 s connect / 60 s read timeout, cross-protocol redirects).
- `DefaultLoadControl` (1 s min / 10 s max / 500 ms buffer for playback / 1 s after rebuffer).
- `AudioAttributes` `USAGE_MEDIA` + music content type, audio focus enabled,
  handle-audio-becoming-noisy, `WAKE_MODE_NETWORK`.

### `QueueResolver` (`ResolvingDataSource.Resolver`)
Turns `buffomusic://song/<encoded mediaId>` into a real stream URL:
- resolves the owning source on `Dispatchers.IO` (URL construction only; no extraction);
- merges the source's headers into the `DataSpec`, so Jellyfin tokens and the
  BuffoMusicAPI `X-API-Key` are sent on the initial request and every `Range` seek;
- restores the seek position unchanged when the URI is rewritten.

### Stream headers
Streaming goes through `DefaultHttpDataSource`, which merges
`DataSpec.httpRequestHeaders` over its defaults. No URL-keyed header registry or
CDN-retry interceptor is needed: the BuffoMusicAPI stream URL is stable and supports
HTTP Range requests for seeking.

### `PlaybackService`
The one `MediaLibraryService`. Creates the `MediaLibrarySession`, sets the session
activity PendingIntent and a `DefaultMediaNotificationProvider` with the monochrome
notification icon. A `Player.Listener` records played songs and notifies children
changed for Recents. `topUpQueue()` appends source recommendations when the queue is
about to end, so skip controls stay available in the car, notification and phone.
All player mutations run on `Dispatchers.Main.immediate`; repository work dispatches IO.

### `PlaybackController`
Singleton async `MediaController` holder. Exposes `controller` and a small
`PlayerSnapshot` StateFlow (mediaId, title, artist, artwork, isPlaying, duration).
`awaitController(10_000)` prevents taps being dropped during cold start; it reconnects
if the service is recreated.

---

## 7. Android Auto integration

Verified against the official Android for Cars and Media3 documentation
(`training/cars/media`, `configure-manifest`, `voice-actions`, `create-media-browser`,
`MediaLibrarySession.Callback`, `MediaConstants`).

### Manifest
- `com.google.android.gms.car.application` → `@xml/automotive_app_desc` (`<uses name="media"/>`).
- `androidx.car.app.TintableAttributionIcon` → monochrome `@drawable/ic_stat_music_note`.
- Launcher icon set on `<application>`.
- Service exported, `foregroundServiceType="mediaPlayback"`, registered for both
  `androidx.media3.session.MediaLibraryService` and
  `android.media.browse.MediaBrowserService`; also `MEDIA_PLAY_FROM_SEARCH`.
- `MediaButtonReceiver` for media keys.

### Browse tree
Root exposes exactly four browsable tabs (official root-hints guidance: ≤4, browsable only):

```
root
├── Recents        (local|section|recent)
├── Favorites      (local|section|favorites)
├── Playlists      (local|section|playlists)
└── Music sources  (local|section|sources)
    ├── Jellyfin: Recently Added / Artists / Albums / Playlists
    └── YouTube: home (a "music" search)
```

`onGetChildren` deliberately ignores `page`/`pageSize` because cars do not paginate;
the whole level is returned so nothing is silently hidden. `onGetItem` resolves songs,
local sections and source sections. Content-style hints render browsable items as
category tiles and songs as a list.

### Voice & search
- Root extras include `android.media.browse.SEARCH_SUPPORTED = true`.
- `onSearch` caches results and calls `notifySearchResultChanged`;
  `onGetSearchResult` returns the full result set with the search query attached.
- Voice "Play <query>" arrives as `RequestMetadata.searchQuery` in
  `onAddMediaItems`/`onSetMediaItems`: it is expanded into the full result set, with
  the tapped track kept as the start index. An **empty** query falls back to recents.
- Selecting a playlist track from an **external controller** (Android Auto/Assistant)
  expands the ordered playlist queue and starts at the clicked track via
  `MediaItemsWithStartPosition`, for both local and Jellyfin playlists. Phone taps are
  detected by controller package name and keep their explicit queue. If neither the
  browse-time mapping, local DB nor source lookup can resolve a playlist, the single
  resolved track is returned rather than an empty queue.
- `ERROR_UNKNOWN` is used for unresolved items; empty lists are returned for empty
  results, as Media3 recommends.

---

## 8. Sources

### Jellyfin (`sources:jellyfin`)
Ktor + OkHttp engine, `ignoreUnknownKeys`/`isLenient` JSON.
- Auth via `POST /Users/AuthenticateByName` sending both `X-Emby-Authorization` and
  `Authorization` client headers (Jellyfin 12 ignores the legacy header), with both
  `Pw` and `Password` in the body. Token/userId are persisted through `CredentialStore`.
- Browse: `/Users/{id}/Items` with `SearchTerm`, `IncludeTypes`, `SortBy`, `Limit` and
  explicit `Fields` (Artists, AlbumArtists, Album, RunTimeTicks, IndexNumber, ImageTags).
- Stream: `/Audio/{itemId}/stream?Static=true&api_key=<token>` with `X-Emby-Token` +
  `Authorization` headers; artwork: `/Items/{id}/Images/Primary?api_key=...&maxWidth=512`.
- Search terms are fully URL-encoded.

### YouTube (`sources:youtube`)
`YouTubeProvider` implements the source SPI plus the two optional capabilities. No
per-user sign-in: it talks to the self-hosted BuffoMusicAPI server configured in
Settings (base URL + API key, stored in DataStore).
- `StreamResolver` is the seam; `YouTubeApiStreamResolver` delegates to
  `YouTubeApiClient`, which calls `/api/v1/search`, `/api/v1/track/{id}` and
  `/api/v1/stream/{id}` over Ktor/OkHttp on `Dispatchers.IO`.
- Search returns titles, oEmbed-enriched artists and thumbnails; `/track` supplies
  duration and full metadata. Playback always uses the stable stream endpoint, never
  the temporary googlevideo format URLs.
- The stream request carries `X-API-Key`; the server handles Range requests for
  seeking and caches prepared audio. No yt-dlp/ffmpeg/Python runs on the device.
- Recommendations fall back to a same-artist search, since the API exposes no
  related-tracks endpoint. Settings offers a connect/health check, not an update job.

---

## 9. UI layer (`app`)

### Navigation
`AppNavHost` uses type-safe Compose Navigation routes in `Routes.kt`:
`HomeRoute`, `SearchRoute`, `LibraryRoute(parentId)`, `PlaylistRoute(playlistId)`,
`SettingsRoute`, `PlayerRoute`. Adaptive chrome: bottom `NavigationBar` + `MiniPlayer`
below 600 dp, `NavigationRail` above. `Scaffold` uses zero window insets because each
screen owns its own insets. System back / predictive back is enabled.

### Screens & ViewModels
| Screen | ViewModel | Notes |
|---|---|---|
| Home | `HomeViewModel` | Hero from most recent song, library tiles, favourites row, connect card; retryable error state. |
| Search | `SearchViewModel` | 350 ms debounce, recent queries (6), typed + system speech recognizer (`VoiceSearchBar`), states Idle/Loading/Success/Empty/Error. |
| Library | `LibraryViewModel` | Browse result combined live with favourites; root adds Favorites/Playlists sections; import/export JSON; create playlist. |
| Playlist detail | `PlaylistDetailViewModel` | Play all, rename/delete (local only), reorder rows. |
| Player | `PlayerViewModel` | Queue rebuilt from the `MediaController` timeline, 500 ms progress ticker, skip/next with recommendation top-up, repeat modes, favourite toggle, queue sheet. |
| Settings | `SettingsViewModel` | Restore sessions, Jellyfin sign-in/out, BuffoMusicAPI server/key connect, Android Auto help card. |

### Shared components
`MediaRows.kt` (SectionHeader, ContentTile, SongRow with swipe-to-enqueue + overflow
menu, `formatDuration`), `MiniPlayer`, `StateViews` (loading/empty/error),
`VoiceSearchBar`.

### Design system
`ui/theme/` defines `BuffoTheme` colours (including hero glow / success tokens),
`BuffoType`, `HeroShape`, and `BuffoMotion.spatial()` springs. Layout is edge-to-edge;
the visual direction follows the vendored Material 3 Expressive / mobile-design skills
in `skills/`.

---

## 10. Build & toolchain

```
./gradlew assembleDebug          # Unix
.\gradlew.bat assembleDebug      # Windows
```

Output: `app/build/outputs/apk/debug/app-debug.apk`.

Versions: Gradle 8.11.1, AGP 8.7.3, Kotlin 2.1.0, KSP 2.1.0-1.0.29, Media3 1.5.1,
Compose BOM 2024.12.01, Hilt 2.53, Room 2.7.0. Repositories: google(), mavenCentral(),
gradlePluginPortal(), jitpack.

**JDK caveat:** use JDK 17 (or 21). JDK 25 fails before configuration with
`IllegalArgumentException: 25.0.5` in Kotlin 2.1.0's JavaVersion parser. On this
machine the working invocation was:

```
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'; .\gradlew.bat assembleDebug
```

Consider pinning `org.gradle.java.home` in `gradle.properties`.

The app ships no native extraction libraries; the only `.so` files left in the APK are
small AndroidX runtime libraries. YouTube work is remote, so there are no yt-dlp,
ffmpeg, Python assets, `jniLibs`, or `libs/*.aar` dependencies to manage.

---

## 11. Tests & verification

- JUnit 5 with Truth / MockK / Turbine / coroutines-test; every test task uses
  `useJUnitPlatform()`.
- Unit tests exist in `:core:domain` (MediaId, registry), `:core:data` (search cache)
  and `:sources:jellyfin` (auth response). No instrumented or UI tests.
- `./gradlew test`, `lintDebug` and any connected test require explicit user permission
  and are not run routinely.
- Device/emulator/Android Auto DHU verification is intentionally **not** performed by
  the agent. Car rendering, Assistant routing and live stream refresh must be checked
  by the user with a real device.

---

## 12. Known limitations & deliberate decisions

- Room uses destructive migration fallback; no schema export/migrations yet.
- The media browser service accepts connections without package validation (safe for
  development, but a production hardening item).
- `SearchArtistResolver` remains as an extension seam even though only YouTube uses it.
- YouTube depends on the external BuffoMusicAPI server for search, metadata and
  streaming; the server must be reachable and configured in Settings.
- Some Compose `Icons.Filled.PlaylistAdd/PlaylistPlay` usages emit deprecation warnings
  in favour of `AutoMirrored` variants (non-blocking).
- `AGENTS.md` describes the original setup; where it differs from code (e.g. Room
  version), the code is authoritative.
