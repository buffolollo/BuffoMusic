package com.buffomusic.core.media

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Bundle
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import com.buffomusic.core.domain.MusicRepository
import com.buffomusic.core.domain.MusicSourceRegistry
import com.buffomusic.core.domain.SavedQueue
import com.buffomusic.core.domain.SavedSong
import com.buffomusic.core.domain.SessionStore
import com.buffomusic.core.model.MediaContent
import com.buffomusic.core.model.MediaId
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Single service for background playback, media buttons, notifications and Android Auto.
 *
 * While a queue exists the service keeps itself in the foreground with an ongoing media
 * notification (instead of letting Media3 drop back to a background service shortly
 * after a pause). This is what makes BuffoMusic show up under "Active apps" and keeps
 * the media session immediately reachable from Android Auto, the assistant and the
 * system media controls. The last queue is also persisted so the service can come back
 * with the previous track and so playback can be resumed after a process restart.
 */
@AndroidEntryPoint
@UnstableApi
class PlaybackService : MediaLibraryService() {

    @Inject lateinit var playerProvider: PlayerProvider
    @Inject lateinit var sessionCallback: LibrarySessionCallback
    @Inject lateinit var repository: MusicRepository
    @Inject lateinit var registry: MusicSourceRegistry
    @Inject lateinit var sessionStore: SessionStore
    @Inject lateinit var mapper: MediaItemMapper

    private var session: MediaLibrarySession? = null

    /** Current favorites, kept live so the car heart reflects phone/other-source changes. */
    @Volatile
    private var favoriteIds: Set<String> = emptySet()

    /** Guards the startup restore so it doesn't pollute recents or trigger recommendations. */
    private var restoringQueue = false

    /** True once a foreground start was requested for the current notification. */
    private var foregroundRequested = false

    /** True once the service is being destroyed; async notification callbacks must stop. */
    @Volatile
    private var destroyed = false

    private var queueSaveJob: Job? = null

    /**
     * Player mutations must happen on the main looper. The suspending repository calls
     * inside this scope dispatch their own IO work, so main stays responsive.
     */
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val notificationManager by lazy {
        getSystemService(NotificationManager::class.java)
    }

    private val startSelfIntent by lazy { Intent(this, PlaybackService::class.java) }

    private val notificationProvider by lazy {
        DefaultMediaNotificationProvider.Builder(this)
            .setNotificationId(NOTIFICATION_ID)
            .build()
            .apply { setSmallIcon(R.drawable.ic_stat_music_note) }
    }

    private val notificationActionFactory = NotificationActionFactory()

    override fun onCreate() {
        super.onCreate()

        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
            ?: Intent(Intent.ACTION_MAIN).setPackage(packageName)
        val activityIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        session = MediaLibrarySession.Builder(this, playerProvider.player, sessionCallback)
            .setSessionActivity(activityIntent)
            .setCustomLayout(customLayout())
            .build()

        // Media3 only forwards builder session extras to Media3 controllers; the legacy
        // MediaSessionCompat read by Android Auto is only updated by setSessionExtras().
        // Without this, Auto cannot see the slot reservations and slides the heart into
        // the free skip-next slot until a next track exists.
        session?.setSessionExtras(slotReservationExtras())

        // Warm stored source sessions (DataStore only) so the first Android Auto
        // browse/play does not pay the lazy restore cost on a cold process.
        serviceScope.launch {
            registry.all().forEach { provider ->
                runCatching { provider.restoreSession() }
            }
        }

        // Keep the heart icon in sync when a track is favorited from the phone, the
        // car, or another controller. Room emits immediately and on every change.
        // A transient DB failure must not take the media service down with it.
        serviceScope.launch {
            runCatching {
                repository.observeFavorites().collect { songs ->
                    val updated = songs.mapTo(mutableSetOf()) { it.id.raw }
                    val changed = updated != favoriteIds
                    favoriteIds = updated
                    updateCustomLayout()
                    if (changed) {
                        session?.notifyChildrenChanged(
                            MediaId.section(MediaId.LOCAL, "favorites").raw,
                            Integer.MAX_VALUE,
                            null,
                        )
                    }
                }
            }
        }

        playerProvider.player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                updateCustomLayout()
                scheduleQueueSave()

                // Restoring the persisted queue at startup is not a user play: don't
                // record it in recents and don't fetch recommendations yet.
                if (restoringQueue) return

                val mediaId = mediaItem?.mediaId ?: return
                mapper.songFor(mediaId)?.let { song ->
                    serviceScope.launch {
                        repository.recordPlayed(song)
                        session?.notifyChildrenChanged(
                            MediaId.section(MediaId.LOCAL, "recent").raw,
                            Integer.MAX_VALUE,
                            null,
                        )
                    }
                }
                topUpQueue(mediaItem)
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                scheduleQueueSave()
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                updateCustomLayout()
                scheduleQueueSave()
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                scheduleQueueSave()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                scheduleQueueSave()
                // A restored queue is deliberately left unprepared so startup never
                // starts streaming. Prepare on demand when playback is requested.
                val player = playerProvider.player
                if (playWhenReady &&
                    player.playbackState == Player.STATE_IDLE &&
                    player.mediaItemCount > 0
                ) {
                    val item = player.currentMediaItem
                    player.prepare()
                    // The restore path skips recommendations, so top up now that the
                    // user actually started playback (skip controls stay available).
                    item?.let(::topUpQueue)
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                scheduleQueueSave()
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                scheduleQueueSave()
            }
        })

        restoreQueue()
    }

    /**
     * Brings back the last queue (metadata only, not prepared) so the service is
     * immediately active with a meaningful notification after a restart, while still
     * avoiding any network work until the user actually presses play.
     */
    private fun restoreQueue() {
        serviceScope.launch {
            // A corrupted/undecodable session or a transient DataStore failure must
            // never take the media service down; an empty session is safest.
            runCatching {
                val saved = sessionStore.load() ?: return@runCatching
                val player = playerProvider.player
                if (player.mediaItemCount > 0) return@runCatching

                val items = saved.songs.map { mapper.toPlayable(it.toSong()) }
                if (items.isEmpty()) return@runCatching

                restoringQueue = true
                try {
                    player.setMediaItems(
                        items,
                        saved.startIndex.coerceIn(0, items.lastIndex),
                        saved.positionMs.coerceAtLeast(0L),
                    )
                } finally {
                    restoringQueue = false
                }
                player.shuffleModeEnabled = saved.shuffle
                player.repeatMode = saved.repeatMode
            }
        }
    }

    private fun scheduleQueueSave() {
        queueSaveJob?.cancel()
        queueSaveJob = serviceScope.launch {
            delay(QUEUE_SAVE_DEBOUNCE_MS)
            saveQueue()
        }
    }

    private suspend fun saveQueue() {
        val player = playerProvider.player
        val count = player.mediaItemCount
        if (count == 0) {
            sessionStore.save(null)
            return
        }
        // An unprepared player has no meaningful position yet. Keeping the previous
        // snapshot avoids overwriting a restored position with 0 before the user
        // actually starts playback.
        if (player.playbackState == Player.STATE_IDLE) return

        val songs = (0 until count).mapNotNull { index ->
            runCatching { player.getMediaItemAt(index) }.getOrNull()?.toSavedSong()
        }
        if (songs.isEmpty()) {
            sessionStore.save(null)
            return
        }
        sessionStore.save(
            SavedQueue(
                songs = songs,
                startIndex = player.currentMediaItemIndex.coerceIn(0, songs.lastIndex),
                positionMs = player.currentPosition.coerceAtLeast(0L),
                shuffle = player.shuffleModeEnabled,
                repeatMode = player.repeatMode,
            ),
        )
    }

    /**
     * Media3 normally puts the service back into the background shortly after a pause.
     * BuffoMusic instead keeps the media notification (and therefore the foreground
     * service) for as long as a queue exists, so it stays listed under "Active apps"
     * and external controllers always find a live session.
     */
    override fun onUpdateNotification(
        session: MediaSession,
        startInForegroundRequired: Boolean,
    ) {
        if (session.player.mediaItemCount == 0) {
            notificationManager.cancel(NOTIFICATION_ID)
            stopForeground(STOP_FOREGROUND_REMOVE)
            foregroundRequested = false
            return
        }

        val mediaNotification = notificationProvider.createNotification(
            session,
            session.mediaButtonPreferences,
            notificationActionFactory,
            MediaNotification.Provider.Callback { updated ->
                postNotification(updated.notification)
            },
        )
        postNotification(mediaNotification.notification)
    }

    private fun postNotification(notification: Notification) {
        if (destroyed || playerProvider.player.mediaItemCount == 0) return
        try {
            // Same trick Media3 uses: ask for a foreground start first so Android
            // grants the service the allowance, then pin the media notification.
            if (!foregroundRequested) {
                ContextCompat.startForegroundService(this, startSelfIntent)
            }
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
            foregroundRequested = true
        } catch (_: IllegalStateException) {
            // Android 12+ can refuse a foreground start from the background. The
            // service is still alive while Android Auto or the app is bound, and the
            // next foreground transition pins the notification again.
        }
    }

    /**
     * Custom notification actions are not published (heart/shuffle live in the Android
     * Auto extras), but the provider requires the full factory interface.
     */
    private inner class NotificationActionFactory : MediaNotification.ActionFactory {

        override fun createMediaAction(
            mediaSession: MediaSession,
            icon: IconCompat,
            title: CharSequence,
            command: Int,
        ): NotificationCompat.Action =
            NotificationCompat.Action(icon, title, mediaActionIntent(command.toLong()))

        override fun createCustomAction(
            mediaSession: MediaSession,
            icon: IconCompat,
            title: CharSequence,
            customAction: String,
            extras: Bundle,
        ): NotificationCompat.Action =
            NotificationCompat.Action(
                icon,
                title,
                mediaActionIntent(Player.COMMAND_PLAY_PAUSE.toLong()),
            )

        override fun createCustomActionFromCustomCommandButton(
            mediaSession: MediaSession,
            customCommandButton: CommandButton,
        ): NotificationCompat.Action =
            NotificationCompat.Action(
                IconCompat.createWithResource(
                    this@PlaybackService,
                    customCommandButton.iconResId,
                ),
                customCommandButton.displayName,
                mediaActionIntent(Player.COMMAND_PLAY_PAUSE.toLong()),
            )

        override fun createMediaActionPendingIntent(
            mediaSession: MediaSession,
            command: Long,
        ): PendingIntent = mediaActionIntent(command)
    }

    private fun mediaActionIntent(command: Long): PendingIntent {
        val keyCode = when (command) {
            Player.COMMAND_PLAY_PAUSE.toLong() -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            Player.COMMAND_SEEK_TO_NEXT.toLong(),
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM.toLong(),
            -> KeyEvent.KEYCODE_MEDIA_NEXT
            Player.COMMAND_SEEK_TO_PREVIOUS.toLong(),
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM.toLong(),
            -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            Player.COMMAND_SEEK_FORWARD.toLong() -> KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
            Player.COMMAND_SEEK_BACK.toLong() -> KeyEvent.KEYCODE_MEDIA_REWIND
            Player.COMMAND_STOP.toLong() -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        val intent = Intent(Intent.ACTION_MEDIA_BUTTON)
            .setComponent(ComponentName(this, PlaybackService::class.java))
            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        return PendingIntent.getService(
            this,
            keyCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    /**
     * Android Auto keeps the skip slots blocked even while seek-next/previous is
     * temporarily unavailable (for example a one-track queue before recommendations are
     * appended). Without the reservation, custom actions such as the heart slide into
     * the free skip-next slot for a few seconds.
     */
    private fun slotReservationExtras() = Bundle().apply {
        putBoolean(MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_NEXT, true)
        putBoolean(MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_PREV, true)
    }

    /**
     * Android Auto renders these as custom actions in its extras/overflow menu. Media3
     * maps them into PlaybackStateCompat custom actions for legacy car controllers.
     */
    private fun customLayout(): List<CommandButton> {
        val player = playerProvider.player
        val item = player.currentMediaItem
        val isFavorite = item?.mediaId?.takeIf { it.isNotBlank() }
            ?.let { it in favoriteIds } == true
        return listOf(
            CommandButton.Builder(
                if (isFavorite) CommandButton.ICON_HEART_FILLED
                else CommandButton.ICON_HEART_UNFILLED,
            )
                .setSessionCommand(PlaybackActions.TOGGLE_FAVORITE)
                .setDisplayName(if (isFavorite) "Remove from favorites" else "Add to favorites")
                .setEnabled(item != null && item.mediaId.isNotBlank())
                .build(),
            CommandButton.Builder(
                if (player.shuffleModeEnabled) CommandButton.ICON_SHUFFLE_ON
                else CommandButton.ICON_SHUFFLE_OFF,
            )
                .setSessionCommand(PlaybackActions.TOGGLE_SHUFFLE)
                .setDisplayName(
                    if (player.shuffleModeEnabled) "Turn shuffle off" else "Turn shuffle on",
                )
                .build(),
        )
    }

    private fun updateCustomLayout() {
        session?.setCustomLayout(customLayout())
    }

    /**
     * Media3 only exposes next/previous transport controls (phone, notification and
     * Android Auto) while a next item exists. Whenever the queue would otherwise end
     * here, append the source's recommendations so skip always works and playback keeps
     * going ("let YouTube choose the next song") instead of stopping.
     */
    private fun topUpQueue(mediaItem: MediaItem) {
        val player = playerProvider.player
        val count = player.mediaItemCount
        if (count > 1 && player.currentMediaItemIndex < count - 1) return
        val mediaId = mediaItem.mediaId
        if (mediaId.isBlank()) return
        serviceScope.launch {
            val song = mapper.songFor(mediaId)
                ?: repository.song(MediaId(mediaId)).getOrNull()
                ?: return@launch
            val related = repository.recommendations(song).getOrDefault(emptyList())
                .filterNot { it.id == song.id }
            if (related.isEmpty()) return@launch
            // Bail out if the user changed the queue while we were looking.
            if (player.currentMediaItem?.mediaId != mediaId) return@launch
            if (player.mediaItemCount > 1 &&
                player.currentMediaItemIndex < player.mediaItemCount - 1
            ) {
                return@launch
            }
            val existing = (0 until player.mediaItemCount).mapNotNull { index ->
                runCatching { player.getMediaItemAt(index).mediaId }.getOrNull()
            }.toSet()
            val fresh = related.filterNot { it.id.raw in existing }
            if (fresh.isEmpty()) return@launch
            player.addMediaItems(fresh.map(mapper::toPlayable))
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    /**
     * With a queue present the service stays in the foreground, so it must survive the
     * app being dismissed from recents (that is what keeps BuffoMusic "active" for
     * Android Auto). Without a queue there is nothing to keep alive.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (playerProvider.player.mediaItemCount > 0) return
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        destroyed = true
        queueSaveJob?.cancel()
        notificationManager.cancel(NOTIFICATION_ID)
        stopForeground(STOP_FOREGROUND_REMOVE)
        serviceScope.cancel()
        session?.release()
        session = null
        playerProvider.release()
        super.onDestroy()
    }

    private fun MediaItem.toSavedSong(): SavedSong? {
        if (mediaId.isBlank()) return null
        val metadata = mediaMetadata
        return SavedSong(
            mediaId = mediaId,
            title = metadata.title?.toString()?.takeIf { it.isNotBlank() } ?: "Unknown",
            subtitle = metadata.artist?.toString()?.takeIf { it.isNotBlank() },
            artworkUri = metadata.artworkUri?.toString(),
            durationMs = metadata.durationMs ?: 0L,
        )
    }

    private fun SavedSong.toSong() = MediaContent.Song(
        id = MediaId(mediaId),
        title = title,
        subtitle = subtitle,
        artworkUri = artworkUri,
        durationMs = durationMs,
    )

    private companion object {
        const val NOTIFICATION_ID = DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID
        const val QUEUE_SAVE_DEBOUNCE_MS = 500L
    }
}
