package com.buffomusic.core.media

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.buffomusic.core.model.MediaContent
import com.buffomusic.core.model.upgradeArtworkUri
import com.google.common.util.concurrent.MoreExecutors
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class PlayerSnapshot(
    val mediaId: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val artworkUri: String? = null,
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = false,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0L,
    val errorMessage: String? = null,
)

/** Async MediaController holder + a small snapshot the Compose UI can collect. */
@Singleton
@UnstableApi
class PlaybackController @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val connecting = AtomicBoolean(false)
    private var reconnectJob: Job? = null

    /**
     * Media id the UI is currently showing optimistically. While this is set, the
     * controller may still report the previous item; the snapshot must not fall back
     * to that old metadata.
     */
    @Volatile
    private var pendingMediaId: String? = null

    @Volatile
    private var pendingSong: MediaContent.Song? = null

    private val _controller = MutableStateFlow<MediaController?>(null)
    val controller: StateFlow<MediaController?> = _controller.asStateFlow()

    private val _snapshot = MutableStateFlow(PlayerSnapshot())
    val snapshot: StateFlow<PlayerSnapshot> = _snapshot.asStateFlow()

    init {
        connect()
    }

    /**
     * Playback commands used to be dropped when the controller had not finished
     * connecting yet (cold start, service restart), which left the previous track
     * playing. Callers now wait briefly for a live controller instead.
     */
    suspend fun awaitController(timeoutMs: Long = CONNECT_TIMEOUT_MS): MediaController? {
        controller.value?.let { return it }
        connect()
        return withTimeoutOrNull(timeoutMs) { controller.filterNotNull().first() }
    }

    /**
     * Shows the selected track immediately, before the service has received the new
     * MediaItem. This keeps the Player screen and mini player from displaying the
     * previous track while the stream is being prepared.
     */
    fun beginPending(song: MediaContent.Song) {
        pendingMediaId = song.id.raw
        pendingSong = song
        _snapshot.value = PlayerSnapshot(
            mediaId = song.id.raw,
            title = song.title,
            artist = song.subtitle,
            artworkUri = upgradeArtworkUri(song.artworkUri),
            isPlaying = false,
            playWhenReady = true,
            isBuffering = true,
            durationMs = song.durationMs,
        )
    }

    fun failPending(message: String) {
        _snapshot.value = _snapshot.value.copy(
            isPlaying = false,
            playWhenReady = false,
            isBuffering = false,
            errorMessage = message,
        )
    }

    /** The track the UI is showing optimistically; null once the controller caught up. */
    fun pendingSong(): MediaContent.Song? = pendingSong

    private fun connect() {
        if (_controller.value != null) return
        if (!connecting.compareAndSet(false, true)) return

        val future = MediaController.Builder(context, token)
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(controller: MediaController) {
                    if (_controller.value !== controller) return
                    _controller.value = null
                    if (pendingMediaId == null) {
                        pendingSong = null
                        _snapshot.value = PlayerSnapshot()
                    }
                    // The service can be recreated after being killed; without this
                    // the controller stays dead and every later tap is ignored.
                    scheduleReconnect()
                }
            })
            .buildAsync()

        future.addListener(
            {
                scope.launch {
                    connecting.set(false)
                    val controller = runCatching { future.get() }.getOrNull()
                    if (controller == null) {
                        scheduleReconnect()
                        return@launch
                    }
                    if (_controller.value != null) {
                        controller.release()
                        return@launch
                    }
                    reconnectJob?.cancel()
                    reconnectJob = null
                    _controller.value = controller
                    attachListener(controller)
                }
            },
            MoreExecutors.directExecutor(),
        )
    }

    private fun scheduleReconnect() {
        if (_controller.value != null) return
        if (reconnectJob?.isActive == true) return
        reconnectJob = scope.launch {
            delay(RECONNECT_DELAY_MS)
            connect()
        }
    }

    private fun attachListener(controller: MediaController) {
        controller.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) = publish(controller)
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) =
                publish(controller, mediaItem, clearError = true)

            override fun onPlaybackStateChanged(playbackState: Int) =
                publish(controller, clearError = playbackState == Player.STATE_READY)

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) =
                publish(controller)

            override fun onPlayerError(error: PlaybackException) {
                if (pendingMediaId == controller.currentMediaItem?.mediaId) {
                    pendingMediaId = null
                    pendingSong = null
                }
                _snapshot.value = _snapshot.value.copy(
                    isPlaying = false,
                    playWhenReady = false,
                    isBuffering = false,
                    errorMessage = playbackErrorMessage(error),
                )
            }
        })
        publish(controller)
    }

    /**
     * Publishing the transition item (rather than re-reading currentMediaItem) keeps
     * artwork/title in sync with the audio the moment the track changes.
     */
    private fun publish(
        controller: MediaController,
        transitionItem: MediaItem? = null,
        clearError: Boolean = false,
    ) {
        val item = transitionItem ?: controller.currentMediaItem
        val pending = pendingMediaId

        // The controller is still on the previous item while the new one is being
        // handed to the service. Keep the selected track's metadata on screen.
        if (pending != null && item?.mediaId != pending) {
            _snapshot.value = _snapshot.value.copy(
                isPlaying = false,
                playWhenReady = true,
                isBuffering = true,
                errorMessage = if (clearError) null else _snapshot.value.errorMessage,
            )
            return
        }
        if (pending != null) {
            pendingMediaId = null
            pendingSong = null
        }

        val metadata = item?.mediaMetadata
        _snapshot.value = PlayerSnapshot(
            mediaId = item?.mediaId,
            title = metadata?.title?.toString(),
            artist = metadata?.artist?.toString(),
            artworkUri = upgradeArtworkUri(metadata?.artworkUri?.toString()),
            isPlaying = controller.isPlaying,
            playWhenReady = controller.playWhenReady,
            isBuffering = controller.playbackState == Player.STATE_BUFFERING,
            durationMs = controller.duration.takeIf { it > 0 } ?: metadata?.durationMs ?: 0L,
            errorMessage = if (clearError) null else _snapshot.value.errorMessage,
        )
    }

    /** Turns ExoPlayer's technical errors into something a listener can act on. */
    private fun playbackErrorMessage(error: PlaybackException): String = when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
            "Can't reach the music server. Check your connection and try again."

        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
            "The server could not prepare this track. Try again in a moment."

        PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE ->
            "This track is not in a playable format."

        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ->
            "The audio stream could not be read."

        else -> error.cause?.message?.takeIf { it.isNotBlank() }
            ?: "Playback failed. Try again."
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000L
        const val RECONNECT_DELAY_MS = 750L
    }
}
