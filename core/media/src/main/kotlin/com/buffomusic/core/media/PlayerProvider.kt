package com.buffomusic.core.media

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@UnstableApi
class PlayerProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    queueResolver: QueueResolver,
) {

    /**
     * Stream requests carry their own headers (X-API-Key for the BuffoMusicAPI
     * stream endpoint, Jellyfin tokens for Jellyfin). QueueResolver attaches them to
     * the DataSpec, which DefaultHttpDataSource sends on every request - including
     * the HTTP Range requests ExoPlayer issues when seeking.
     */
    private val upstream: DataSource.Factory = DefaultHttpDataSource.Factory()
        .setUserAgent("BuffoMusic/1.0 (Android)")
        .setConnectTimeoutMs(CONNECT_TIMEOUT_MS)
        .setReadTimeoutMs(READ_TIMEOUT_MS)
        .setAllowCrossProtocolRedirects(true)

    private val resolvingFactory = ResolvingDataSource.Factory(upstream, queueResolver)

    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(resolvingFactory)
                // The first request for a remote track may return a transient 5xx
                // while the server prepares it. Retry longer than the default three
                // times instead of surfacing the delay as a playback error.
                .setLoadErrorHandlingPolicy(
                    DefaultLoadErrorHandlingPolicy(LOAD_RETRY_COUNT),
                ),
        )
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 15_000,
                    /* maxBufferMs = */ 50_000,
                    /* bufferForPlaybackMs = */ 500,
                    /* bufferForPlaybackAfterRebufferMs = */ 500,
                )
                .build(),
        )
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            /* handleAudioFocus= */ true,
        )
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build()

    fun release() = player.release()

    private companion object {
        // The first request for a video may take a while on the server while it
        // prepares and caches the track.
        const val CONNECT_TIMEOUT_MS = 30_000
        const val READ_TIMEOUT_MS = 60_000
        const val LOAD_RETRY_COUNT = 5
    }
}
