# AGENTS.md - BuffoMusic

## Project Overview
100% Kotlin Android music player (Jetpack Compose + AndroidX Media3, MVVM/Clean Architecture, native Android Auto). Extensible audio sources behind a single `MusicSourceProvider` interface (Jellyfin, YouTube).

## Scope & File System Boundaries (STRICT)
- **Workspace Jail:** Stay strictly inside the project root directory.
- **No External Modifications:** NEVER read, write, modify, create, move, or delete files outside the project root directory.
- **No Unrequested Destructive Actions:** Never delete project files, reset git state, or run destructive commands unless explicitly instructed.

## Device & ADB Rules (ABSOLUTE - NEVER VIOLATE)
- **ADB is forbidden.** Do NOT run `adb` in any form: no `install`, `shell`, `logcat`, `dumpsys`, `push`, `pull`, `settings`, `am`, `pm`, `input`, `screencap`. Not even read-only commands.
- **Never touch the physical device or emulator.** Do not change any device or system setting (animation scales, developer options, global/secure/system settings, permissions, locale, etc.), do not install, uninstall, launch, or stop apps on it.
- **Android Auto DHU, emulators and device-based verification are forbidden** unless the user explicitly asks in the current message.
- **The user alone installs and tests the app on the device.** Your job ends at a successful build.
- If something seems to require a device to verify, reason about it from the code and say so in the summary. Do not try to verify it yourself.

## Workflow (STRICT ORDER)
1. **Understand:** Read the relevant code and the task fully before editing. Do not guess; search the codebase for the real call sites, types and usages.
2. **Fix precisely:** Write the complete fix in one pass, cleanly and concisely. Keep the change minimal and targeted. No drive-by refactors, no speculative changes, no unrelated cleanup.
3. **Review:** Re-read every modified file end to end. Check imports, nullability, threading (`Dispatchers.IO` / main), lifecycle, Media3 `@UnstableApi` opt-ins, Hilt wiring, and that all callers of any changed signature are updated.
4. **Build once:** Only after steps 1-3 are done, run `./gradlew assembleDebug` to confirm it compiles. If it fails, fix the cause and rebuild. Do not run any other verification.
5. **Report:** Summarize modified files and what changed, then stop.

## Execution & Tooling Rules
- **Local-First:** Perform all analysis and coding locally. Do not rely on external/remote cloud services unless required by the app's runtime features (e.g., Jellyfin/YouTube APIs/streams).
- **Allowed commands:** Only `./gradlew assembleDebug` (once, at the end of the work, per Workflow step 4) plus read-only file/search tools inside the project root.
- **No intermediate builds or tests.** Do not compile, build, or test while working. Do not loop build -> fix -> build to "probe" the code; review it by reading instead.
- **Requires explicit permission in the current message:** `./gradlew test`, any `:module:test*` task, `./gradlew lintDebug`, `connected*AndroidTest`, `clean`, and any other Gradle task not listed above.
- Keep all generated artifacts inside the project or standard build outputs (`build/`).
- **No Python:** Python is **strictly forbidden**. Do NOT write Python scripts, run `python` / `python3`, or suggest Python-based helpers or build/test steps. Use Kotlin, Gradle, shell/batch commands, or standard Android/JVM tooling instead.
- **Be efficient:** Avoid long exploratory command chains and repeated tool calls. If the task is ambiguous, ask one short question instead of experimenting.

## Build Reference
- **Setup:** JDK 17+, Android SDK 35 (installed automatically by AGP if missing), Gradle 8.11.1 wrapper via `./gradlew`. Point `local.properties` at your SDK (`sdk.dir=...`) or set `ANDROID_HOME`.
- `./gradlew assembleDebug` -> debug APK at `app/build/outputs/apk/debug/app-debug.apk` (the only command the agent runs by default).
- Reference only (needs explicit user permission): `./gradlew test`, `./gradlew :core:domain:testDebugUnitTest`, `./gradlew lintDebug`.
- Last known state: `assembleDebug`, `test` and `lintDebug` passed (4/4 unit tests, 0 lint errors; remaining lint output advisory only).

## Architecture & Module Map
Multi-module Gradle project (`settings.gradle.kts`, type-safe project accessors enabled):
- `:app` - Compose UI, Hilt wiring (`di/AppModule.kt`), navigation, theme. Consumes all other modules via `projects.*` accessors.
- `:core:model` - `MediaId` (raw = `"sourceId|type|itemId"`), `MediaContent` sealed hierarchy, `StreamInfo`.
- `:core:domain` - `MusicSourceProvider`, source registry, repository interface, use cases.
- `:core:data` - Room DB (recents/favorites, DB version 1, `exportSchema = false`, no migrations yet), DataStore credentials, repository impl.
- `:core:media` - `PlaybackService` (Media3 `MediaLibraryService`), `LibrarySessionCallback`, `SearchCache`, `PlayerProvider`, `PlaybackController`, `QueueResolver`, `MediaItemMapper`.
- `:sources:jellyfin` - Ktor-based provider (`JellyfinProvider`).
- `:sources:youtube` - `YouTubeProvider` + `StreamResolver` seam; `YouTubeApiStreamResolver` delegates search/metadata/streaming to the external BuffoMusicAPI server (Ktor, all work on `Dispatchers.IO`). No yt-dlp/ffmpeg/Python ships in the app.

Wiring essentials:
- One `MediaLibraryService` in `:core:media` covers background playback, notifications, media buttons and Android Auto (extends Media3 `MediaSessionService`; no second service). Registered in `app/src/main/AndroidManifest.xml` (`MediaLibraryService` + `MediaBrowserService` actions, `MediaButtonReceiver`).
- Android Auto browse/voice goes through `LibrarySessionCallback` (a Media3 `MediaLibrarySession.Callback`). Media3 callbacks must return a `ListenableFuture`: work runs via `CoroutineScope(SupervisorJob() + Dispatchers.IO).future { }`. Voice search advertised via `android.media.browse.SEARCH_SUPPORTED` extra; "Play <song>" handled in `onAddMediaItems` via `MediaItem.RequestMetadata.searchQuery`.
- Playback: UI ViewModels -> domain repository -> source; playback via `PlayerProvider`/`PlaybackController` + ExoPlayer; custom `buffomusic://song/<mediaId>` URI resolved through `QueueResolver` (`ResolvingDataSource.Resolver`, `runBlocking(Dispatchers.IO)`).
- Media3 marks its session/datasource surface `@UnstableApi`; opt-in configured project-wide via `app/lint.xml` and annotated on Media3-touching classes (`PlaybackService`, callback, resolver).
- Stream headers (Jellyfin tokens, `X-API-Key` for the BuffoMusic stream endpoint) are attached to the Media3 `DataSpec` by `QueueResolver`, so they are present on the initial request and on every `Range` request used for seeking.

Adding a source: implement `MusicSourceProvider` in a new `:sources:<name>` module, then add one `@Provides` binding in `app/di/AppModule.kt`. Nothing in the player or UI changes.

## Toolchain & Quirks
- Versions (Gradle 8.11.1, AGP 8.7.3, Kotlin 2.1.0, KSP 2.1.0-1.0.29, Media3 1.5.1, Compose BOM 2024.12.01, Hilt 2.53, Room 2.7.0, JDK 17 / JVM target 17 / compileSdk 35 / minSdk 30).
- Dependency repos: google(), mavenCentral(), gradlePluginPortal(), jitpack.
- YouTube: all search, metadata and audio streaming go through the external BuffoMusicAPI server (`endpoint.md`). The base URL + API key are entered in Settings and stored in DataStore; stream requests use `X-API-Key`. The app ships no yt-dlp, ffmpeg, Python runtime or native extraction libraries.
- Jellyfin: Ktor client; stream URL pattern `<serverUrl>/Audio/<songId>/stream?Static=true&api_key=<token>` with `X-Emby-Token` + `Authorization` headers. Jellyfin 12 ignores `X-Emby-Authorization`, so send the same client info via `Authorization` too. JSON config uses `ignoreUnknownKeys`/`isLenient`.

## Testing
- JUnit 5 (Jupiter) with Truth, MockK, Turbine, coroutines-test; all test tasks use `useJUnitPlatform()`.
- Only `:core:domain` contains unit tests today (`MediaIdTest`, `DefaultMusicSourceRegistryTest` - 4 tests). Other modules report `NO-SOURCE`; no instrumented or UI tests exist yet.
- **The agent does not run tests.** Run them only when the user explicitly asks. Device testing is done by the user personally.

## Design Guidance
- UI/design direction is captured in the vendored skill set under `skills/` (Material 3 Expressive, mobile design, Android design, unslop-anything). Consult before making UI/design changes.

## Engineering Guidelines
- Keep changes targeted to the task and summarize modified files clearly when finished.
- Quality over speed: a correct, reviewed fix in one pass beats several quick attempts verified by running things.

## Notes
- Android Auto verification checklist: see README ("Verify Android Auto"). This is performed by the user, never by the agent.
- Runtime notes: Jellyfin tokens and the BuffoMusicAPI base URL/API key live in DataStore; stream headers are attached to the Media3 `DataSpec`; YouTube work is isolated behind `StreamResolver` and delegated to the external server.