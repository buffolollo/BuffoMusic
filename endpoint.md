# BuffoMusicAPI - Android Integration Guide

**Base URL:** `http://YOUR_SERVER:2347`  
**Authentication:** Required for all endpoints except `/health`  
**Content-Type:** `application/json` (except `/api/v1/stream/{videoId}`, which returns `audio/mp4` or `audio/webm`)

---

## Authentication

All endpoints (except `/health`) require one of:

| Method | Header |
|--------|--------|
| Bearer Token | `Authorization: Bearer YOUR_API_KEY` |
| API Key Header | `X-API-Key: YOUR_API_KEY` |

**Example:**
```http
Authorization: Bearer test
```
or
```http
X-API-Key: test
```

---

## Endpoints

### 1. Health Check (No Auth Required)

**GET** `/health`

Returns server status, yt-dlp version, ffmpeg availability, and cache statistics.

**Response:**
```json
{
  "status": "ok",
  "timestamp": 1796295705,
  "yt_dlp_version": "2026.11.23",
  "ffmpeg_available": true,
  "memory_cache": {
    "hits": 0,
    "misses": 0,
    "size": 0
  },
  "disk_cache": {
    "total_files": 1,
    "total_size_mb": 3,
    "hits": 3,
    "misses": 1,
    "max_size_mb": 5000
  },
  "last_update_check": {
    "old_version": "2026.11.23",
    "new_version": "2026.11.23",
    "updated": false,
    "error": "already up to date"
  }
}
```

---

### 2. Search Music

**GET** `/api/v1/search`

Searches **YouTube Music** (songs section) using yt-dlp's `youtube:music:search_url` extractor, enriched with YouTube oEmbed API for artist/thumbnails.

**Implementation:** 
1. `https://music.youtube.com/search?q={query}#songs` + `--flat-playlist --playlist-end N` → fast IDs/titles (~1.5s)
2. **Parallel oEmbed enrichment** → `https://www.youtube.com/oembed?url=https://www.youtube.com/watch?v={id}&format=json` (~200ms parallel)

**Query Parameters:**

| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `q` | string | Yes | - | Search query |
| `limit` | integer | No | 20 | Results to return (1-50) |

**Example Request:**
```http
GET /api/v1/search?q=beatles&limit=5
Authorization: Bearer test
```

**Response (Array of TrackMetadata):**
```json
[
  {
    "id": "VWO3nEuWo4k",
    "title": "Something (Remastered 2009)",
    "artist": "The Beatles - Topic",
    "uploader": "The Beatles - Topic",
    "duration_seconds": 0,
    "thumbnail_url": "https://i.ytimg.com/vi/VWO3nEuWo4k/hqdefault.jpg",
    "webpage_url": "https://music.youtube.com/watch?v=VWO3nEuWo4k"
  }
]
```

**Fields included in search results (enriched via oEmbed):**
- `id` — YouTube video ID (use for `/track` and `/stream`)
- `title` — Track title
- `artist` / `uploader` — **From oEmbed** `author_name` (e.g., "The Beatles - Topic")
- `thumbnail_url` — **From oEmbed** (hqdefault.jpg)
- `webpage_url` — music.youtube.com watch URL
- **NOT available:** `duration_seconds` (requires full metadata fetch)

**Full metadata (duration, formats):** Call `GET /api/v1/track/{videoId}`

**Performance:** ~2s total (1.5s yt-dlp + 200ms parallel oEmbed)

**Recommended Client Flow:**
1. Call `/api/v1/search?q=...` → get list with `id`, `title`, `artist`, `thumbnail_url` (fast ~2s)
2. Display results immediately with artist and thumbnails
3. When user selects a track, optionally call `/api/v1/track/{id}` for duration and formats
4. Use `direct_audio_url` from track metadata or `/api/v1/stream/{id}` for playback

---

### 3. Get Track Metadata

**GET** `/api/v1/track/{videoId}`

Returns full metadata including all available audio/video formats and the best audio format selected for streaming.

**Path Parameter:**
| Parameter | Type | Description |
|-----------|------|-------------|
| `videoId` | string | YouTube video ID from search |

**Example Request:**
```http
GET /api/v1/track/NCtzkaL2t_Y
Authorization: Bearer test
```

**Response (FullTrackMetadata):**
```json
{
  "id": "NCtzkaL2t_Y",
  "title": "The Beatles - Don't Let Me Down (Live Performance) [Mono / 2009 Remaster]",
  "artist": "The Beatles",
  "uploader": "The Beatles",
  "duration_seconds": 211,
  "thumbnail_url": "https://i.ytimg.com/vi/NCtzkaL2t_Y/hqdefault.jpg",
  "webpage_url": "https://www.youtube.com/watch?v=NCtzkaL2t_Y",
  "formats": [
    {
      "format_id": "140",
      "ext": "m4a",
      "vcodec": "none",
      "acodec": "mp4a.40.2",
      "abr": 129,
      "asr": 44100,
      "filesize": 3420156,
      "url": "https://rr1---sn-...googlevideo.com/...",
      "protocol": "https",
      "http_headers": { ... }
    },
    {
      "format_id": "251",
      "ext": "webm",
      "vcodec": "none",
      "acodec": "opus",
      "abr": 119,
      "asr": 48000,
      "filesize": 3157654,
      "url": "https://rr1---sn-...googlevideo.com/...",
      "protocol": "https",
      "http_headers": { ... }
    }
  ],
  "direct_audio_url": "/api/v1/stream/NCtzkaL2t_Y",
  "best_audio_format": {
    "format_id": "140",
    "ext": "m4a",
    "vcodec": "none",
    "acodec": "mp4a.40.2",
    "abr": 129,
    "asr": 44100,
    "filesize": 3420156,
    "url": "https://rr1---sn-...googlevideo.com/...",
    "protocol": "https",
    "http_headers": { ... }
  }
}
```

**Important Fields for Android:**
- `direct_audio_url` — **Use this for streaming**. It is a relative path (e.g. `/api/v1/stream/NCtzkaL2t_Y`); prefix it with the base URL and send the auth header.
- `best_audio_format` — Highest quality audio-only format (AAC/M4A preferred)
- `formats` — All available formats if you need custom selection

**Do not stream `formats[].url` or `best_audio_format.url` directly.** Those are temporary YouTube URLs that expire and may return `403`. Always play through `direct_audio_url` / `/api/v1/stream/{videoId}`.

**Preload behavior:** calling this endpoint also starts preparing the audio in the background when it is not already cached. If the app calls `/track` before `/stream` (the recommended flow), the audio download has a head start and playback starts sooner.

---

### 4. Stream Audio (Primary Playback Endpoint)

**GET** `/api/v1/stream/{videoId}`

Streams high-quality audio (M4A/AAC, WebM/Opus fallback).

- The first request for a `videoId` begins streaming as soon as audio data is available (typically ~2-5s); playback does not wait for the whole file.
- Once the track has been prepared and cached, later requests and seeks are served immediately with **full HTTP Range support**.
- Concurrent requests for the same `videoId` share one preparation and can all read the same stream.
- During the very first (in-progress) response the server uses chunked transfer (`Accept-Ranges: none`, no `Content-Length`). After preparation completes, responses use `Accept-Ranges: bytes` and normal `Content-Length` / `Content-Range`.

**Path Parameter:**
| Parameter | Type | Description |
|-----------|------|-------------|
| `videoId` | string | YouTube video ID |

**Headers (for seeking):**
| Header | Example | Description |
|--------|---------|-------------|
| `Range` | `bytes=0-1023` | Request partial content |

**Response Headers:**
| Header | Value | Description |
|--------|-------|-------------|
| `Content-Type` | `audio/mp4` or `audio/webm` | Container of the cached file |
| `Accept-Ranges` | `none` or `bytes` | `bytes` once the track is cached; `none` during first-time streaming |
| `Content-Length` | `3417740` | Full or partial size (absent during first-time streaming) |
| `Content-Range` | `bytes 0-1023/3417740` | On partial responses |
| `Cache-Control` | `public, max-age=31536000` | Long-term cacheable |

**Response Codes:**
| Code | Meaning |
|------|---------|
| `200 OK` | Full file (no Range header) |
| `206 Partial Content` | Range request fulfilled |
| `416 Range Not Satisfiable` | Invalid range |
| `500 Internal Server Error` | Track preparation failed |

**Example - Full Stream:**
```http
GET /api/v1/stream/NCtzkaL2t_Y
Authorization: Bearer test
```

**Example - Seek to 30 seconds (byte range):**
```http
GET /api/v1/stream/NCtzkaL2t_Y
Authorization: Bearer test
Range: bytes=500000-1000000
```

---

### 5. Manual yt-dlp Update

**POST** `/api/v1/system/update-ytdlp`

Triggers immediate yt-dlp update check.

**Response:**
```json
{
  "old_version": "2026.11.23",
  "new_version": "2026.11.23",
  "updated": false,
  "error": "already up to date"
}
```

---

### 6. Clear Cache

**DELETE** `/api/v1/system/cache`

Clears both memory and disk caches.

**Response:**
```json
{
  "status": "ok",
  "message": "cache cleared"
}
```

---

## Android/ExoPlayer Integration Guide

### Basic Playback

```kotlin
val mediaItem = MediaItem.fromUri("http://YOUR_SERVER:2347/api/v1/stream/VIDEO_ID")
    .setHttpHeaders(
        mapOf("Authorization" to "Bearer YOUR_API_KEY")
    )

val mediaSource = ProgressiveMediaSource.Factory(
    DefaultHttpDataSource.Factory()
        .setDefaultRequestHeaders(mapOf("Authorization" to "Bearer YOUR_API_KEY"))
).createMediaSource(mediaItem)

exoPlayer.setMediaSource(mediaSource)
exoPlayer.prepare()
exoPlayer.playWhenReady = true
```

### With Custom DataSource for Headers

```kotlin
val dataSourceFactory = DefaultHttpDataSource.Factory()
    .setDefaultRequestHeaders(mapOf("Authorization" to "Bearer YOUR_API_KEY"))
    .setAllowCrossProtocolRedirects(true)
    .setConnectTimeoutMs(30_000)
    .setReadTimeoutMs(30_000)

val mediaSource = ProgressiveMediaSource.Factory(dataSourceFactory)
    .createMediaSource(MediaItem.fromUri(streamUrl))

exoPlayer.setMediaSource(mediaSource)
```

### Low-Latency Start (Recommended)

The first play is streamed progressively (chunked). To avoid ExoPlayer buffering more than necessary before starting playback, configure a shorter playback buffer:

```kotlin
val loadControl = DefaultLoadControl.Builder()
    .setBufferDurationsMs(
        15_000, // minBufferMs
        50_000, // maxBufferMs
        500,    // bufferForPlaybackMs: start after ~0.5s of media
        500     // bufferForPlaybackAfterRebufferMs
    )
    .build()

val exoPlayer = ExoPlayer.Builder(context)
    .setLoadControl(loadControl)
    .build()
```

Also use a `DefaultHttpDataSource.Factory` with the auth header, and do not require `Content-Length` for the first response - it is sent with chunked transfer encoding while the track is being prepared.

### Seeking Support

The endpoint supports **HTTP Range requests** — ExoPlayer's built-in seeking works automatically when `Accept-Ranges: bytes` is present (which it is).

### Recommended Flow

1. **Search:** `GET /api/v1/search?q={query}&limit=20`
   - Returns: `id`, `title`, `artist`, `thumbnail_url`, `webpage_url` (~2s, YouTube Music + oEmbed)
   - **Does NOT include:** `duration_seconds` (requires full metadata)
2. **Show Results:** Display `title`, `artist`, `thumbnail_url`
3. **Get Metadata (optional):** `GET /api/v1/track/{videoId}` — returns `duration_seconds`, `artist`, `uploader`, `thumbnail_url`, all `formats`, `best_audio_format`, `direct_audio_url`
4. **Play:** Use `direct_audio_url` from track metadata (points to `/api/v1/stream/{videoId}`)
5. **Cache:** Files cached server-side after first play — subsequent plays instant

### Thumbnail URLs

If `thumbnail_url` is empty, construct:
```kotlin
val thumbnailUrl = "https://i.ytimg.com/vi/${videoId}/hqdefault.jpg"
// or higher quality:
val thumbnailUrl = "https://i.ytimg.com/vi/${videoId}/maxresdefault.jpg"
```

### Error Handling

| HTTP Code | Action |
|-----------|--------|
| `401 Unauthorized` | Invalid/missing API key |
| `404 Not Found` | Requested resource not found |
| `500 Internal Server Error` | Track preparation failed (retry may work) |
| `416 Range Not Satisfiable` | Invalid seek position |

---

## Audio Format Details

| Format | Codec | Container | Bitrate | Sample Rate | Notes |
|--------|-------|-----------|---------|-------------|-------|
| **140 (default)** | AAC (mp4a.40.2) | M4A | ~128-129 kbps | 44.1 kHz | Best compatibility |
| 251 | Opus | WebM | ~119-160 kbps | 48 kHz | Higher quality, less compatible |
| 139 | AAC (mp4a.40.5) | M4A | ~48 kbps | 22.05 kHz | Low quality fallback |

The server prefers **format 140 (AAC/M4A)** for maximum Android compatibility.

---

## Caching Behavior

- **First play:** ~2-5 seconds to first audio, streaming while the rest downloads
- **Concurrent first plays:** all requests for the same `videoId` wait for one preparation
- **Subsequent plays/seeks:** <100ms (served from cache)
- **Cache TTL:** 12 hours
- **Max cache size:** 5 GB (LRU eviction)
- **Auto-cleanup:** Every 30 minutes

---

## Rate Limits & Timeouts

| Operation | Timeout |
|-----------|---------|
| Search | 30 seconds |
| Metadata | 30 seconds |
| Stream preparation | 120 seconds |
| Server read timeout | 30 seconds |
| Server write timeout | 300 seconds (for large audio) |

---

## Production Deployment Notes

- Run behind reverse proxy (nginx) with TLS for Android Auto
- Set `API_KEY` to a strong random string in `.env`
- Ensure `ffmpeg` is installed on host
- yt-dlp auto-updates every 24h (configurable via `UPDATE_INTERVAL_HOURS`)
- Monitor `/health` for cache stats and updater status