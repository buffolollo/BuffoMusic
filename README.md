<p align="center">
  <img src="appicon.jpeg" width="112" alt="BuffoMusic app icon" />
</p>

<h1 align="center">BuffoMusic</h1>

<p align="center">
  A personal, Kotlin-only Android music player with native Android Auto support,
  built with Jetpack Compose and AndroidX Media3.
</p>

---

> [!IMPORTANT]
> **Private, personal project.**
> BuffoMusic is a personal, non-commercial project shared for reference and learning.
> It is **not affiliated with, endorsed by, sponsored by or associated with** YouTube,
> Google, Jellyfin, the yt-dlp project, ffmpeg or any music service.
>
> The app contains **no music, video or album artwork** and does not include any DRM
> or paywall circumvention. It is **not a piracy tool** and is not intended to facilitate
> copyright infringement or any other illegal activity. Use it only with content you are
> legally entitled to access and in compliance with the terms of service of the services
> you connect. You are responsible for how you use it.
>
> **This repository is private and not accepting contributions.** Issues and pull
> requests are not monitored.

> [!NOTE]
> **About YouTube and yt-dlp.**
> The Android app does **not** bundle or embed yt-dlp, ffmpeg, a Python runtime or any
> YouTube extraction code. YouTube search, metadata and audio are provided by a separate,
> self-hosted **BuffoMusicAPI** server. The intended server-side setup **uses yt-dlp and
> ffmpeg** to prepare YouTube audio; the Android app is only an HTTP client for that
> server, using the server URL and API key you configure yourself.
> **No server address or API key is committed to this repository.**

## Highlights

- **100% Kotlin**, Jetpack Compose, MVVM, multi-module Clean-ish architecture, Hilt.
- **One `MediaLibraryService`** for background playback, media buttons, the media
  notification and Android Auto (registered as both Media3 `MediaLibraryService` and the
  legacy `MediaBrowserService`; no second, competing service).
- **Android Auto**: browse tree, voice search, "Play <song>" requests, custom heart/shuffle
  actions in the extras area, reserved skip slots, playback resumption.
- **Persistent playback**: the foreground media service and ongoing notification stay
  active while a queue exists, and the last queue is persisted for system/Auto resumption.
- **Extensible sources** behind a single `MusicSourceProvider` contract:
  - **Jellyfin** (`:sources:jellyfin`)
  - **YouTube** via a self-hosted **BuffoMusicAPI** server (`:sources:youtube`)
- **Local library**: playlists (export/import as JSON), favorites, recently played.
- **Search**: live typed search with debounce plus system voice recognition.
- **Design**: "Midnight vinyl" warm near-black palette, amber/teal accents, serif display
  type, spring motion, adaptive phone/tablet layouts and an adaptive app icon.

## Tech stack

| Area | Choice |
|---|---|
| Language | Kotlin 2.5 |
| UI | Jetpack Compose (BOM 2026.12.00), Material 3 |
| Playback | AndroidX Media3 / ExoPlayer 1.11.1 |
| DI | Hilt 2.61 |
| Local data | Room 2.8, DataStore Preferences 1.3 |
| Networking | Ktor client 3.6, OkHttp 5.5 |
| Images | Coil 3.7 |
| Build | Gradle 9.9.4, AGP 9.5.3, JDK 17, compileSdk 37.1, minSdk 30 |

## Project layout

```
:app                 Compose UI, navigation, theme, Hilt wiring (di/AppModule.kt)
:core:model          MediaId, MediaContent, StreamInfo, SourceInfo, enums
:core:domain         MusicSourceProvider SPI, repository interface, use cases
:core:data           Room database, DataStore credentials/session, repository implementation
:core:media          PlaybackService, library session callback, ExoPlayer, stream plumbing
:sources:jellyfin    Ktor-based Jellyfin provider
:sources:youtube     YouTubeProvider + BuffoMusicAPI stream resolver
```

Dependency direction is inward: `app -> sources/* -> core/*`. A new source only needs a
`MusicSourceProvider` implementation and one `@Provides` binding in
`app/src/main/java/com/buffomusic/app/di/AppModule.kt`.

## Getting started

### Requirements

- JDK 17+
- Android SDK 37.1 (installed automatically by AGP when missing)
- Android Studio or the Gradle wrapper (`./gradlew`)

Point the build at your SDK by creating `local.properties` (gitignored):

```properties
sdk.dir=/path/to/Android/Sdk
```

or by setting `ANDROID_HOME`.

### Build

```bash
./gradlew assembleDebug
# -> app/build/outputs/apk/debug/app-debug.apk
```

On Windows:

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-17'
.\gradlew.bat assembleDebug
```

Optional checks:

```bash
./gradlew test        # unit tests (currently :core:domain)
./gradlew lintDebug
```

This repository snapshot was verified with `assembleDebug`. Device, emulator and Android
Auto behaviour must be verified by the person running the app.

### Install

Use Android Studio, or:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Configuration

All credentials are entered at runtime in **Settings** and stored locally in AndroidX
DataStore. Nothing is hardcoded in the repository.

### Jellyfin (optional)

- Server URL, username and password.
- The provider discovers the user's music library and requests audio streams with the
  session token attached to the Media3 `DataSpec` (including seek/range requests).

### YouTube / BuffoMusicAPI

YouTube is the primary source. The app does not call YouTube directly; it calls a
self-hosted **BuffoMusicAPI** server (see [`endpoint.md`](endpoint.md) for the HTTP
contract). Configure in Settings:

- **Server URL**, e.g. `http://192.168.1.10:2347`
- **API key** (sent as `X-API-Key`)

The server performs search, metadata and audio preparation. It uses yt-dlp and ffmpeg;
those tools are **not** part of this Android project and are not shipped in the APK.

## Android Auto

`core:media/PlaybackService.kt` is the single `MediaLibraryService`.
`core:media/LibrarySessionCallback.kt` implements the Auto bridge (browse tree, search,
voice "play" requests, custom commands, resumption). Auto-specific assets live in
`core/media/src/main/res/drawable-nodpi/`.

The app intentionally does **not** implement distraction protections or a Car App Library
UI: it is a media app, and the car platform applies its own driving restrictions.

### Desktop Head Unit

`run.sh` / `run.bat` forward the DHU port and launch the **720p** configuration from your
SDK:

```bash
./run.sh      # Git Bash / macOS / Linux
run.bat       # Windows cmd
```

They require `adb` on `PATH` and `ANDROID_HOME` (or the default SDK location).

## Security and private files

Never commit any of the following (all covered by `.gitignore`):

- `keystore.properties`, `*.jks`, `*.keystore`, `*.p12`, `*.pem`
- `local.properties`
- `.env`, `secrets.properties`
- logs or dumps that may contain tokens, URLs or personal data

Release signing is local only. Copy `keystore.properties.example` to
`keystore.properties` and use your own keystore; the real keystore and passwords are
intentionally absent. Debug builds do not require them. See [`SECURITY.md`](SECURITY.md).

## Design notes

The phone UI applies the design guidance vendored under [`skills/`](skills/README.md):

- Brand palette (`Midnight vinyl`) is the default; wallpaper dynamic colour remains
  available in `BuffoTheme` but is off by default.
- Serif display voice for heroes and editorial headings, sans for UI copy.
- One hero per screen, tonal containment instead of dividers, spring motion only
  (`BuffoMotion`), 48dp targets and adaptive bar/rail layouts.
- Adaptive launcher icon (API 26+ adaptive, API 33+ monochrome), generated from
  `appicon.jpeg`.

The vendored skills are third-party material under their own licenses; see
`skills/README.md` and the license files in each collection.

## Status and limitations

- The project is a personal, evolving app, not a production or Play Store release.
- YouTube playback depends entirely on a BuffoMusicAPI server you host yourself.
- Jellyfin behaviour depends on your server version and library layout.
- No media, API keys or keystores are committed to this repository.
- Android Auto results depend on the head unit/DHU and the phone's Auto configuration.

## License

**All rights reserved.** This is a private, personal project; see [`LICENSE`](LICENSE).
Third-party libraries and the vendored design skills keep their respective licenses.

Do not use this project to access, download, redistribute or stream content you do not
have the legal right to use.
