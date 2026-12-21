package com.buffomusic.sources.youtube

import com.buffomusic.core.data.SettingsKeys
import com.buffomusic.core.domain.CredentialStore
import com.buffomusic.core.model.StreamInfo
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLException

/**
 * Client for the external BuffoMusicAPI (Go) service described in endpoint.md.
 *
 * The app no longer ships yt-dlp, ffmpeg or a Python runtime. Search, metadata and
 * audio streaming all go through this server. The API base URL and key are entered
 * in Settings and stored in DataStore.
 */
@Singleton
class YouTubeApiClient @Inject constructor(
    private val credentialStore: CredentialStore,
) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val http = HttpClient(io.ktor.client.engine.okhttp.OkHttp) {
        expectSuccess = false
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) {
            requestTimeoutMillis = REQUEST_TIMEOUT_MS
            connectTimeoutMillis = CONNECT_TIMEOUT_MS
            socketTimeoutMillis = REQUEST_TIMEOUT_MS
        }
    }

    internal suspend fun isConfigured(): Boolean = currentConfig() != null

    /** Validates the server and key, then persists them. */
    internal suspend fun configure(serverUrl: String, apiKey: String): Result<Unit> = request {
        val config = YouTubeConfig(
            baseUrl = normalizeServerUrl(serverUrl),
            apiKey = apiKey.trim(),
        )
        if (config.apiKey.isBlank()) {
            throw YouTubeApiException("Enter the API key for your BuffoMusic server.")
        }

        // /health is unauthenticated and confirms the address without triggering a
        // YouTube extraction. A bad key still surfaces as a 401 on the first search.
        val response = http.get("${config.baseUrl}/health") {
            header(API_KEY_HEADER, config.apiKey)
        }
        ensureSuccess(response)
        val health = response.body<YouTubeHealthDto>()
        if (!health.status.equals("ok", ignoreCase = true)) {
            throw YouTubeApiException("The BuffoMusic server reported: ${health.status}")
        }

        credentialStore.put(SettingsKeys.YOUTUBE_SERVER, config.baseUrl)
        credentialStore.put(SettingsKeys.YOUTUBE_API_KEY, config.apiKey)
        Unit
    }

    internal suspend fun clearConfiguration() {
        credentialStore.remove(SettingsKeys.YOUTUBE_SERVER)
        credentialStore.remove(SettingsKeys.YOUTUBE_API_KEY)
    }

    internal suspend fun search(query: String, limit: Int = DEFAULT_LIMIT): Result<List<YouTubeTrackDto>> {
        if (query.isBlank()) return Result.success(emptyList())
        return withConfig { config ->
            val response = http.get("${config.baseUrl}/api/v1/search") {
                header(API_KEY_HEADER, config.apiKey)
                parameter("q", query.trim())
                parameter("limit", limit.coerceIn(1, MAX_LIMIT))
            }
            ensureSuccess(response)
            response.body<List<YouTubeTrackDto>>()
        }
    }

    internal suspend fun track(videoId: String): Result<YouTubeTrackDto> = withConfig { config ->
        val response = http.get("${config.baseUrl}/api/v1/track/$videoId") {
            header(API_KEY_HEADER, config.apiKey)
        }
        ensureSuccess(response)
        response.body<YouTubeTrackDto>()
    }

    /**
     * Playback always uses the server-side stream endpoint, never the temporary
     * googlevideo URLs returned in `formats`, because those expire and return 403.
     */
    internal suspend fun streamInfo(videoId: String): Result<StreamInfo> = withConfig { config ->
        StreamInfo(
            url = "${config.baseUrl}/api/v1/stream/$videoId",
            headers = mapOf(API_KEY_HEADER to config.apiKey),
        )
    }

    private suspend fun currentConfig(): YouTubeConfig? {
        val baseUrl = credentialStore.get(SettingsKeys.YOUTUBE_SERVER)
            ?.trim()
            ?.trimEnd('/')
            ?.takeIf { it.isNotBlank() }
            ?: return null
        val apiKey = credentialStore.get(SettingsKeys.YOUTUBE_API_KEY)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: return null
        return YouTubeConfig(baseUrl, apiKey)
    }

    private suspend fun <T> withConfig(block: suspend (YouTubeConfig) -> T): Result<T> = request {
        val config = currentConfig()
            ?: throw YouTubeApiException(
                "Add your BuffoMusic server address and API key in Settings.",
            )
        block(config)
    }

    private suspend fun ensureSuccess(response: HttpResponse) {
        if (response.status.isSuccess()) return
        val detail = runCatching { response.bodyAsText() }
            .getOrDefault("")
            .take(160)
        val message = when (response.status.value) {
            HttpStatusCode.Unauthorized.value,
            HttpStatusCode.Forbidden.value -> "The BuffoMusic API key was rejected. Check the key in Settings."


            HttpStatusCode.NotFound.value -> "The server could not find that track."
            HttpStatusCode.RequestedRangeNotSatisfiable.value ->
                "The server rejected that seek position."

            in 500..599 ->
                "The BuffoMusic server could not prepare this track " +
                    "(${response.status.value}). Try again in a moment."

            else -> "BuffoMusic server error (${response.status.value})."
        }.let { base -> if (detail.isNotBlank() && response.status.value >= 500) "$base $detail" else base }
        throw YouTubeApiException(message)
    }

    private fun normalizeServerUrl(input: String): String {
        val trimmed = input.trim().trimEnd('/')
        if (trimmed.isBlank()) {
            throw YouTubeApiException("Enter the address of your BuffoMusic server.")
        }
        val withScheme = if (
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "http://$trimmed"
        }
        val host = runCatching { URI(withScheme).host }.getOrNull()
        if (host.isNullOrBlank()) {
            throw YouTubeApiException(
                "That server address is not valid. Use e.g. http://192.168.1.10:2347",
            )
        }
        return withScheme
    }

    private suspend fun <T> request(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        Result.failure(
            if (error is YouTubeApiException) {
                error
            } else {
                YouTubeApiException(friendlyNetworkMessage(error), error)
            },
        )
    }

    private fun friendlyNetworkMessage(error: Throwable): String = when (error) {
        is HttpRequestTimeoutException, is SocketTimeoutException ->
            "The BuffoMusic server took too long to respond. Try again."

        is UnknownHostException, is ConnectException ->
            "Can't reach the BuffoMusic server at the configured address. " +
                "Check the server address and your network."

        is SSLException ->
            "Could not establish a secure connection to the BuffoMusic server."

        is SerializationException ->
            "The BuffoMusic server returned an unexpected response."

        is IOException -> "Network error while contacting the BuffoMusic server."

        else -> "Could not contact the BuffoMusic server. Check the address and try again."
    }

    private data class YouTubeConfig(val baseUrl: String, val apiKey: String)

    private companion object {
        const val API_KEY_HEADER = "X-API-Key"
        const val DEFAULT_LIMIT = 20
        const val MAX_LIMIT = 50
        const val CONNECT_TIMEOUT_MS = 15_000L
        const val REQUEST_TIMEOUT_MS = 30_000L
    }
}

/** Raised for server/network problems; its message is safe to show in the UI. */
class YouTubeApiException(message: String, cause: Throwable? = null) : Exception(message, cause)

@Serializable
internal data class YouTubeHealthDto(
    val status: String = "",
    val timestamp: Long = 0L,
    @SerialName("yt_dlp_version") val ytDlpVersion: String = "",
    @SerialName("ffmpeg_available") val ffmpegAvailable: Boolean = false,
)

/**
 * Search results and full track metadata share the fields the app needs. Search
 * responses do not include duration (0), while /track returns the real value.
 */
@Serializable
internal data class YouTubeTrackDto(
    val id: String = "",
    val title: String = "",
    val artist: String = "",
    val uploader: String = "",
    @SerialName("duration_seconds") val durationSeconds: Long = 0L,
    @SerialName("thumbnail_url") val thumbnailUrl: String = "",
    val thumbnails: List<YouTubeThumbnailDto> = emptyList(),
    @SerialName("webpage_url") val webpageUrl: String = "",
    @SerialName("direct_audio_url") val directAudioUrl: String = "",
)

@Serializable
internal data class YouTubeThumbnailDto(
    val url: String = "",
    val width: Int? = null,
    val height: Int? = null,
)
