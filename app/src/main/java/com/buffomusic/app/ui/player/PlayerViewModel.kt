package com.buffomusic.app.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import com.buffomusic.core.domain.MusicRepository
import com.buffomusic.core.domain.ObserveFavoritesUseCase
import com.buffomusic.core.domain.ToggleFavoriteUseCase
import com.buffomusic.core.media.MediaItemMapper
import com.buffomusic.core.media.PlaybackController
import com.buffomusic.core.media.PlayerSnapshot
import com.buffomusic.core.model.MediaContent
import com.buffomusic.core.model.MediaId
import com.buffomusic.core.model.upgradeArtworkUri
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@UnstableApi
@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val playback: PlaybackController,
    private val mapper: MediaItemMapper,
    private val repository: MusicRepository,
    observeFavorites: ObserveFavoritesUseCase,
    private val toggleFavoriteSong: ToggleFavoriteUseCase,
) : ViewModel() {

    val controller: StateFlow<MediaController?> = playback.controller
    val snapshot: StateFlow<PlayerSnapshot> = playback.snapshot

    /** Media ids of favorited songs, so the player heart reflects the stored state. */
    val favoriteIds: StateFlow<Set<String>> = observeFavorites()
        .map { songs -> songs.mapTo(mutableSetOf()) { it.id.raw } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /**
     * The real playback queue, rebuilt from the MediaController itself (not from a
     * parallel list), so removals, skips and automatic track changes stay in sync.
     */
    private val _queue = MutableStateFlow<List<QueueItem>>(emptyList())
    val queue: StateFlow<List<QueueItem>> = _queue

    private val _upNext = MutableStateFlow<QueueItem?>(null)
    val upNext: StateFlow<QueueItem?> = _upNext.asStateFlow()

    private val _progress = MutableStateFlow(0f)
    val progress: StateFlow<Float> = _progress.asStateFlow()

    /** Playback modes are mirrored here so the UI actually recomposes when they change. */
    private val _repeatMode = MutableStateFlow(Player.REPEAT_MODE_OFF)
    val repeatMode: StateFlow<Int> = _repeatMode.asStateFlow()

    private val _shuffleEnabled = MutableStateFlow(false)
    val shuffleEnabled: StateFlow<Boolean> = _shuffleEnabled.asStateFlow()

    private var playJob: Job? = null
    private var ticker: Job? = null
    private var listenedController: MediaController? = null

    private val queueListener = object : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) = rebuildQueue()
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = rebuildQueue()

        override fun onRepeatModeChanged(repeatMode: Int) {
            _repeatMode.value = repeatMode
            rebuildQueue()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _shuffleEnabled.value = shuffleModeEnabled
            rebuildQueue()
        }
    }

    init {
        viewModelScope.launch {
            playback.controller.collect { ctrl ->
                if (ctrl == null) {
                    _queue.value = emptyList()
                    _upNext.value = null
                    return@collect
                }
                if (ctrl !== listenedController) {
                    listenedController?.removeListener(queueListener)
                    ctrl.addListener(queueListener)
                    listenedController = ctrl
                }
                _repeatMode.value = ctrl.repeatMode
                _shuffleEnabled.value = ctrl.shuffleModeEnabled
                rebuildQueue()
            }
        }
    }

    private fun rebuildQueue() {
        val ctrl = playback.controller.value ?: run {
            _queue.value = emptyList()
            _upNext.value = null
            return
        }
        val count = ctrl.mediaItemCount
        val currentIndex = ctrl.currentMediaItemIndex
        val items = (0 until count).mapNotNull { index ->
            val item = runCatching { ctrl.getMediaItemAt(index) }.getOrNull() ?: return@mapNotNull null
            val meta = item.mediaMetadata
            QueueItem(
                index = index,
                mediaId = item.mediaId,
                title = meta.title?.toString()?.takeIf { it.isNotBlank() } ?: "Unknown",
                artist = meta.artist?.toString()?.takeIf { it.isNotBlank() },
                artworkUri = upgradeArtworkUri(meta.artworkUri?.toString()),
                isCurrent = index == currentIndex,
            )
        }
        _queue.value = items
        val nextIndex = ctrl.nextMediaItemIndex
        _upNext.value = if (nextIndex != C.INDEX_UNSET) {
            items.firstOrNull { it.index == nextIndex }
        } else {
            null
        }
    }

    fun play(song: MediaContent.Song, queue: List<MediaContent.Song> = listOf(song)) {
        // Stop the old track immediately and show the newly selected track before the
        // service/ExoPlayer has finished switching. Without this the Player screen
        // keeps the previous metadata until the stream is ready.
        playback.controller.value?.let { player ->
            runCatching { player.pause() }
        }
        playback.beginPending(song)
        // Start the server's `/track` preload in parallel with controller setup.
        viewModelScope.launch { repository.preload(song.id) }

        // Never drop a tap just because the MediaController is still connecting;
        // that left the previous song and artwork on screen and in the speakers.
        playJob?.cancel()
        playJob = viewModelScope.launch {
            val player = playback.awaitController()
            if (player == null) {
                playback.failPending("The player is still starting. Tap the song again.")
                return@launch
            }
            // Keep the caller's order intact. Moving the tapped song to the front used
            // to break the queue (tapping track 5 of Favorites then skipped to track 1),
            // and with shuffle enabled ExoPlayer starts at a random position unless the
            // start index is explicit - which played a completely different song.
            val ordered = if (queue.any { it.id == song.id }) queue else listOf(song) + queue
            val startIndex = ordered.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
            runCatching {
                player.setMediaItems(ordered.map(mapper::toPlayable), startIndex, 0L)
                player.prepare()
                player.play()
            }.onFailure { error ->
                playback.failPending(error.message ?: "Could not start playback.")
            }
            rebuildQueue()
            // A one-item queue gets topped up with recommendations by PlaybackService,
            // so skip controls appear on the phone, in the notification and in the car.
        }
    }

    /** Appends a track to the current queue without interrupting playback. */
    fun addToQueue(song: MediaContent.Song) {
        viewModelScope.launch {
            val player = playback.awaitController()
            if (player == null) {
                playback.failPending("The player is still starting. Try again.")
                return@launch
            }
            val wasEmpty = player.mediaItemCount == 0
            if (wasEmpty) {
                playback.beginPending(song)
                viewModelScope.launch { repository.preload(song.id) }
            }
            runCatching {
                player.addMediaItem(mapper.toPlayable(song))
                if (wasEmpty) {
                    player.prepare()
                    player.play()
                }
            }.onFailure { error ->
                if (wasEmpty) playback.failPending(error.message ?: "Could not start playback.")
            }
            rebuildQueue()
        }
    }

    /** Removes a queue entry by its current index. */
    fun removeFromQueue(index: Int) {
        val player = controller.value ?: return
        if (index !in 0 until player.mediaItemCount) return
        player.removeMediaItem(index)
        rebuildQueue()
    }

    /** Moves a queue entry to a new position; used by the queue's reorder menu. */
    fun moveQueueItem(from: Int, to: Int) {
        val player = controller.value ?: return
        val count = player.mediaItemCount
        if (from !in 0 until count || to !in 0 until count || from == to) return
        player.moveMediaItem(from, to)
        rebuildQueue()
    }

    /** Jumps to a queue entry and starts playing it. */
    fun playQueueItem(index: Int) {
        val player = controller.value ?: return
        if (index !in 0 until player.mediaItemCount) return
        if (index != player.currentMediaItemIndex) {
            _queue.value.firstOrNull { it.index == index }?.let { item ->
                val pendingSong = MediaContent.Song(
                    id = MediaId(item.mediaId),
                    title = item.title,
                    subtitle = item.artist,
                    artworkUri = upgradeArtworkUri(item.artworkUri),
                )
                playback.beginPending(pendingSong)
                viewModelScope.launch { repository.preload(pendingSong.id) }
            }
        }
        player.seekTo(index, 0L)
        player.play()
        rebuildQueue()
    }

    /** Clears everything except the currently playing track. */
    fun clearQueue() {
        val player = controller.value ?: return
        val current = player.currentMediaItemIndex
        if (current !in 0 until player.mediaItemCount) {
            player.clearMediaItems()
            _queue.value = emptyList()
            _upNext.value = null
            return
        }
        val keep = player.getMediaItemAt(current)
        val position = player.currentPosition
        player.setMediaItem(keep, position)
        player.prepare()
        rebuildQueue()
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = viewModelScope.launch {
            while (true) {
                controller.value?.let { player ->
                    val duration = player.duration
                    _progress.value = if (duration > 0) {
                        player.currentPosition.toFloat() / duration
                    } else {
                        0f
                    }
                }
                delay(500)
            }
        }
    }

    fun onScreenVisible() = startTicker()

    fun togglePlay() {
        val player = controller.value ?: return
        if (player.playWhenReady) player.pause() else player.play()
    }

    /**
     * Always advances: at the end of the queue (or with a single item) it asks the
     * source for related tracks first, so the button is never a dead end.
     */
    fun skipNext() {
        viewModelScope.launch {
            val player = playback.awaitController() ?: return@launch
            if (player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                return@launch
            }
            // Only a one-off seed is topped up. A real collection queue (favorites,
            // playlist, album, search results) must end on its own instead of being
            // polluted with unrelated recommendations.
            if (player.mediaItemCount > 1) return@launch
            val current = currentSong(player)
            if (current != null) {
                val existing = (0 until player.mediaItemCount).mapNotNull { index ->
                    runCatching { player.getMediaItemAt(index).mediaId }.getOrNull()
                }.toSet()
                val songs = repository.recommendations(current).getOrDefault(emptyList())
                    .filterNot { it.id == current.id }
                    .filterNot { it.id.raw in existing }
                if (songs.isNotEmpty()) {
                    player.addMediaItems(songs.map(mapper::toPlayable))
                    rebuildQueue()
                }
            }
            if (player.hasNextMediaItem()) player.seekToNextMediaItem()
        }
    }

    fun skipPrevious() = controller.value?.seekToPreviousMediaItem()

    /** Adds or removes the currently playing (or optimistically pending) track. */
    fun toggleFavorite() {
        viewModelScope.launch {
            val song = playback.pendingSong()
                ?: playback.controller.value?.let { currentSong(it) }
                ?: return@launch
            toggleFavoriteSong(song)
        }
    }

    suspend fun currentSong(player: MediaController): MediaContent.Song? {
        playback.pendingSong()?.let { pending ->
            if (player.currentMediaItem?.mediaId != pending.id.raw) return pending
        }
        val item = player.currentMediaItem ?: return null
        mapper.songFor(item.mediaId)?.let { return it }
        val id = MediaId(item.mediaId)
        return repository.song(id).getOrNull()
    }

    fun seek(fraction: Float) {
        val player = controller.value ?: return
        val duration = player.duration
        if (duration > 0) player.seekTo((duration * fraction.coerceIn(0f, 1f)).toLong())
    }

    fun cycleRepeat() {
        controller.value?.let { player ->
            applyNextRepeatMode(player)
            return
        }
        viewModelScope.launch {
            val player = playback.awaitController() ?: return@launch
            applyNextRepeatMode(player)
        }
    }

    private fun applyNextRepeatMode(player: MediaController) {
        if (!player.isCommandAvailable(Player.COMMAND_SET_REPEAT_MODE)) return
        val next = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        player.repeatMode = next
        _repeatMode.value = next
        rebuildQueue()
    }

    fun toggleShuffle() {
        controller.value?.let { player ->
            applyToggleShuffle(player)
            return
        }
        viewModelScope.launch {
            val player = playback.awaitController() ?: return@launch
            applyToggleShuffle(player)
        }
    }

    private fun applyToggleShuffle(player: MediaController) {
        if (!player.isCommandAvailable(Player.COMMAND_SET_SHUFFLE_MODE)) return
        val next = !player.shuffleModeEnabled
        player.shuffleModeEnabled = next
        _shuffleEnabled.value = next
        rebuildQueue()
    }

    override fun onCleared() {
        super.onCleared()
        playJob?.cancel()
        ticker?.cancel()
        listenedController?.removeListener(queueListener)
        listenedController = null
    }
}

/** A single entry of the playback queue, as shown in the queue sheet. */
data class QueueItem(
    val index: Int,
    val mediaId: String,
    val title: String,
    val artist: String?,
    val artworkUri: String?,
    val isCurrent: Boolean = false,
)
