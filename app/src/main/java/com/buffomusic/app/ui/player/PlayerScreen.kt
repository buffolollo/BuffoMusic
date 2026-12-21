package com.buffomusic.app.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.buffomusic.app.ui.components.BuffoIconButton
import com.buffomusic.app.ui.components.BuffoStageBackground
import com.buffomusic.app.ui.components.EqualizerBars
import com.buffomusic.app.ui.components.VinylDisc
import com.buffomusic.app.ui.components.formatDuration
import com.buffomusic.app.ui.theme.BuffoMotion
import com.buffomusic.app.ui.theme.BuffoTheme
import com.buffomusic.app.ui.theme.BuffoType
import com.buffomusic.app.ui.theme.HeroShape
import com.buffomusic.app.ui.theme.SleeveShape
import com.buffomusic.app.ui.theme.TileShape
import com.buffomusic.core.media.PlayerSnapshot
import com.buffomusic.core.model.MediaContent
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private data class TrackText(val title: String, val artist: String)

/**
 * Now playing — an editorial, album-first layout.
 *
 * One hero (the cover), one primary action (play), tonal containment instead of lines,
 * springs for every state change, and a compact/wide layout that keeps the controls in
 * reach on phones, landscape phones and tablets.
 */
@UnstableApi
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    onBack: () -> Unit,
    onAddToPlaylist: (MediaContent.Song) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val controller by viewModel.controller.collectAsStateWithLifecycle()
    val queue by viewModel.queue.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val repeatMode by viewModel.repeatMode.collectAsStateWithLifecycle()
    val shuffleEnabled by viewModel.shuffleEnabled.collectAsStateWithLifecycle()

    var showQueue by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { viewModel.onScreenVisible() }

    val isFavorite = snapshot.mediaId?.let { favoriteIds.contains(it) } == true
    val currentQueueIndex = queue.indexOfFirst { it.isCurrent }
    val queuePosition = if (currentQueueIndex >= 0 && queue.isNotEmpty()) {
        "${currentQueueIndex + 1} / ${queue.size}"
    } else {
        null
    }
    val upNext = if (currentQueueIndex >= 0) {
        queue.getOrNull(currentQueueIndex + 1)
    } else {
        queue.getOrNull(1)
    }

    val addToPlaylist = {
        val mediaController = controller
        if (mediaController != null) {
            scope.launch {
                viewModel.currentSong(mediaController)?.let(onAddToPlaylist)
            }
        }
        Unit
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            NowPlayingTopBar(
                onBack = onBack,
                queueCount = queue.size,
                onQueue = { showQueue = true },
                onAddToPlaylist = addToPlaylist,
            )
        },
    ) { padding ->
        BuffoStageBackground(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val wide = maxWidth >= 600.dp
                if (wide) {
                    val artworkSize = minOf(maxHeight - 40.dp, maxWidth * 0.40f)
                        .coerceIn(180.dp, 380.dp)
                    WideNowPlaying(
                        artworkSize = artworkSize,
                        snapshot = snapshot,
                        progress = progress,
                        queuePosition = queuePosition,
                        upNext = upNext,
                        isFavorite = isFavorite,
                        shuffleEnabled = shuffleEnabled,
                        repeatMode = repeatMode,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onSeek = viewModel::seek,
                        onShuffle = viewModel::toggleShuffle,
                        onPrevious = viewModel::skipPrevious,
                        onTogglePlay = viewModel::togglePlay,
                        onNext = viewModel::skipNext,
                        onRepeat = viewModel::cycleRepeat,
                        onOpenQueue = { showQueue = true },
                    )
                } else {
                    val artworkSize = minOf(maxWidth - 44.dp, maxHeight * 0.40f)
                        .coerceIn(180.dp, 320.dp)
                    CompactNowPlaying(
                        artworkSize = artworkSize,
                        snapshot = snapshot,
                        progress = progress,
                        queuePosition = queuePosition,
                        upNext = upNext,
                        isFavorite = isFavorite,
                        shuffleEnabled = shuffleEnabled,
                        repeatMode = repeatMode,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onSeek = viewModel::seek,
                        onShuffle = viewModel::toggleShuffle,
                        onPrevious = viewModel::skipPrevious,
                        onTogglePlay = viewModel::togglePlay,
                        onNext = viewModel::skipNext,
                        onRepeat = viewModel::cycleRepeat,
                        onOpenQueue = { showQueue = true },
                    )
                }
            }
        }
    }

    if (showQueue) {
        ModalBottomSheet(
            onDismissRequest = { showQueue = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            QueueSheetContent(
                queue = queue,
                onPlayItem = { index ->
                    viewModel.playQueueItem(index)
                    scope.launch {
                        sheetState.hide()
                        showQueue = false
                    }
                },
                onRemove = viewModel::removeFromQueue,
                onMoveItem = viewModel::moveQueueItem,
                onClear = viewModel::clearQueue,
            )
        }
    }
}

@Composable
private fun NowPlayingTopBar(
    onBack: () -> Unit,
    queueCount: Int,
    onQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.Transparent)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BuffoIconButton(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            onClick = onBack,
            contentDescription = "Back",
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.82f),
        )
        Spacer(Modifier.weight(1f))
        BuffoIconButton(
            icon = Icons.AutoMirrored.Filled.QueueMusic,

            onClick = onQueue,
            contentDescription = if (queueCount > 0) {
                "Queue, $queueCount ${if (queueCount == 1) "track" else "tracks"}"
            } else {
                "Queue"
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.82f),
        )
        var menuExpanded by remember { mutableStateOf(false) }
        Spacer(Modifier.width(8.dp))
        Box {
            BuffoIconButton(
                icon = Icons.Default.MoreVert,
                onClick = { menuExpanded = true },
                contentDescription = "More options",
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.82f),
            )
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text("Add to playlist") },
                    leadingIcon = { Icon(Icons.Default.PlaylistAdd, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onAddToPlaylist()
                    },
                )
            }
        }
    }
}

@Composable
private fun CompactNowPlaying(
    artworkSize: Dp,
    snapshot: PlayerSnapshot,
    progress: Float,
    queuePosition: String?,
    upNext: QueueItem?,
    isFavorite: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    onToggleFavorite: () -> Unit,
    onSeek: (Float) -> Unit,
    onShuffle: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onRepeat: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(12.dp))
        Artwork(
            artworkUri = snapshot.artworkUri,
            size = artworkSize,
            isPlaying = snapshot.playWhenReady,
        )
        Spacer(Modifier.height(24.dp))
        TrackHeading(
            snapshot = snapshot,
            queuePosition = queuePosition,
            isFavorite = isFavorite,
            onToggleFavorite = onToggleFavorite,
        )
        Spacer(Modifier.height(20.dp))
        PlaybackScrubber(
            mediaId = snapshot.mediaId,
            progress = progress,
            durationMs = snapshot.durationMs,
            enabled = snapshot.durationMs > 0 && snapshot.errorMessage == null,
            onSeek = onSeek,
        )
        Spacer(Modifier.height(12.dp))
        TransportControls(
            isPlaying = snapshot.playWhenReady,
            isBuffering = snapshot.isBuffering,
            canPlay = snapshot.errorMessage == null,
            shuffleEnabled = shuffleEnabled,
            repeatMode = repeatMode,
            onShuffle = onShuffle,
            onPrevious = onPrevious,
            onTogglePlay = onTogglePlay,
            onNext = onNext,
            onRepeat = onRepeat,
        )
        if (upNext != null) {
            Spacer(Modifier.height(18.dp))
            UpNextCard(
                item = upNext,
                onOpenQueue = onOpenQueue,
                onSkip = onNext,
            )
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun WideNowPlaying(
    artworkSize: Dp,
    snapshot: PlayerSnapshot,
    progress: Float,
    queuePosition: String?,
    upNext: QueueItem?,
    isFavorite: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    onToggleFavorite: () -> Unit,
    onSeek: (Float) -> Unit,
    onShuffle: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onRepeat: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(
            artworkUri = snapshot.artworkUri,
            size = artworkSize,
            isPlaying = snapshot.playWhenReady,
        )
        Spacer(Modifier.width(36.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                TrackHeading(
                    snapshot = snapshot,
                    queuePosition = queuePosition,
                    isFavorite = isFavorite,
                    onToggleFavorite = onToggleFavorite,
                )
                Spacer(Modifier.height(24.dp))
                PlaybackScrubber(
                    mediaId = snapshot.mediaId,
                    progress = progress,
                    durationMs = snapshot.durationMs,
                    enabled = snapshot.durationMs > 0 && snapshot.errorMessage == null,
                    onSeek = onSeek,
                )
                Spacer(Modifier.height(16.dp))
                TransportControls(
                    isPlaying = snapshot.playWhenReady,
                    isBuffering = snapshot.isBuffering,
                    canPlay = snapshot.errorMessage == null,
                    shuffleEnabled = shuffleEnabled,
                    repeatMode = repeatMode,
                    onShuffle = onShuffle,
                    onPrevious = onPrevious,
                    onTogglePlay = onTogglePlay,
                    onNext = onNext,
                    onRepeat = onRepeat,
                )
                if (upNext != null) {
                    Spacer(Modifier.height(20.dp))
                    UpNextCard(
                        item = upNext,
                        onOpenQueue = onOpenQueue,
                        onSkip = onNext,
                    )
                }
            }
        }
    }
}

@Composable
private fun Artwork(
    artworkUri: String?,
    size: Dp,
    isPlaying: Boolean,
) {
    val context = LocalContext.current
    val artworkScale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.96f,
        animationSpec = BuffoMotion.spatial(),
        label = "artworkScale",
    )
    val request = remember(artworkUri) {
        artworkUri?.let {
            ImageRequest.Builder(context)
                .data(it)
                .crossfade(350)
                .build()
        }
    }

    val edge = BuffoTheme.colors.tileEdge
    val coverSize = size * 0.86f
    Box(
        modifier = Modifier
            .size(size)
            .scale(artworkScale),
        contentAlignment = Alignment.Center,
    ) {
        VinylDisc(
            modifier = Modifier
                .size(size * 0.76f)
                .align(Alignment.CenterEnd),
            rotating = isPlaying,
        )
        Box(
            modifier = Modifier
                .size(coverSize)
                .align(Alignment.CenterStart)
                .clip(SleeveShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.surfaceContainerHigh,
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        ),
                    ),
                )
                .border(1.dp, edge, SleeveShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(56.dp),
            )
            if (request != null) {
                AsyncImage(
                    model = request,
                    contentDescription = "Album artwork",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(SleeveShape),
                )
            }
        }
    }
}

@Composable
private fun TrackHeading(
    snapshot: PlayerSnapshot,
    queuePosition: String?,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "NOW PLAYING",
                style = BuffoType.Eyebrow,
                color = MaterialTheme.colorScheme.primary,
            )
            if (snapshot.playWhenReady) {
                Spacer(Modifier.width(8.dp))
                EqualizerBars(
                    modifier = Modifier.size(16.dp, 11.dp),
                    playing = true,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (queuePosition != null) {
                Text(
                    text = "  ·  $queuePosition",
                    style = BuffoType.Eyebrow,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.weight(1f))
            FavoriteToggle(
                checked = isFavorite,
                enabled = snapshot.mediaId != null,
                onToggle = onToggleFavorite,
            )
        }
        Spacer(Modifier.height(10.dp))
        AnimatedContent(
            targetState = TrackText(
                title = snapshot.title ?: "Nothing playing",
                artist = snapshot.artist ?: "Pick a song from your library",
            ),
            transitionSpec = {
                fadeIn(animationSpec = BuffoMotion.effects()) togetherWith
                    fadeOut(animationSpec = BuffoMotion.effects())
            },
            contentAlignment = Alignment.TopStart,
            label = "trackText",
        ) { text ->
            Column {
                Text(
                    text = text.title,
                    style = BuffoType.Hero,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = text.artist,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        PlaybackStatus(snapshot = snapshot)
    }
}

@Composable
private fun FavoriteToggle(
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    val scale by animateFloatAsState(
        targetValue = if (checked) 1.1f else 1f,
        animationSpec = BuffoMotion.fastSpatial(),
        label = "favoriteScale",
    )
    FilledIconToggleButton(
        checked = checked,
        onCheckedChange = { onToggle() },
        modifier = Modifier.size(48.dp),
        enabled = enabled,
        colors = IconButtonDefaults.filledIconToggleButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            checkedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            checkedContentColor = MaterialTheme.colorScheme.primary,
        ),
    ) {
        Icon(
            imageVector = if (checked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            contentDescription = if (checked) "Remove from favorites" else "Add to favorites",
            modifier = Modifier.scale(scale),
        )
    }
}

@Composable
private fun PlaybackStatus(snapshot: PlayerSnapshot) {
    val error = snapshot.errorMessage
    val message = error ?: if (snapshot.isBuffering) "Preparing stream…" else null
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(animationSpec = BuffoMotion.effects()) +
            expandVertically(animationSpec = BuffoMotion.spatial()),
        exit = fadeOut(animationSpec = BuffoMotion.effects()) +
            shrinkVertically(animationSpec = BuffoMotion.spatial()),
    ) {
        Row(
            modifier = Modifier.padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (error == null) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = message.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = if (error != null) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PlaybackScrubber(
    mediaId: String?,
    progress: Float,
    durationMs: Long,
    enabled: Boolean,
    onSeek: (Float) -> Unit,
) {
    var scrubProgress by remember { mutableStateOf<Float?>(null) }
    var isDragging by remember { mutableStateOf(false) }
    // Reset the local drag position on track changes, and clear it only after the
    // player's position catches up so releasing the thumb never snaps back.
    LaunchedEffect(mediaId) { scrubProgress = null }
    LaunchedEffect(progress) {
        val target = scrubProgress
        if (!isDragging && target != null && abs(progress - target) < 0.01f) {
            scrubProgress = null
        }
    }
    val shown = (scrubProgress ?: progress).coerceIn(0f, 1f)

    Column(modifier = Modifier.fillMaxWidth()) {
        ScrubberTrack(
            fraction = shown,
            enabled = enabled,
            onScrub = {
                isDragging = true
                scrubProgress = it
            },
            onCommit = {
                isDragging = false
                scrubProgress = it
                onSeek(it)
            },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatDuration((shown * durationMs).toLong()),
                style = BuffoType.Tabular,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = formatDuration(durationMs),
                style = BuffoType.Tabular,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Deliberately custom instead of the Material slider: a single rounded track and a
 * round thumb that stays inside the bounds. The whole 48dp row is the drag target and
 * exposes progress semantics for accessibility.
 */
@Composable
private fun ScrubberTrack(
    fraction: Float,
    enabled: Boolean,
    onScrub: (Float) -> Unit,
    onCommit: (Float) -> Unit,
) {
    val thumbPx = with(LocalDensity.current) { 22.dp.toPx() }
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val progressColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val holeColor = MaterialTheme.colorScheme.background

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                setProgress { target ->
                    if (enabled) {
                        onCommit(target.coerceIn(0f, 1f))
                        true
                    } else {
                        false
                    }
                }
            }
            .pointerInput(enabled, thumbPx) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val usableWidth = (size.width - thumbPx).coerceAtLeast(1f)
                    fun fractionAt(x: Float): Float =
                        ((x - thumbPx / 2f) / usableWidth).coerceIn(0f, 1f)

                    var last = fractionAt(down.position.x)
                    onScrub(last)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        last = fractionAt(change.position.x)
                        onScrub(last)
                        change.consume()
                        if (!change.pressed) break
                    }
                    onCommit(last)
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val thumbRadius = thumbPx / 2f
            val start = thumbRadius
            val end = size.width - thumbRadius
            val trackHeight = 8.dp.toPx()
            val trackRadius = CornerRadius(trackHeight / 2f)
            val y = size.height / 2f

            drawRoundRect(
                color = trackColor,
                topLeft = Offset(start, y - trackHeight / 2f),
                size = Size((end - start).coerceAtLeast(0f), trackHeight),
                cornerRadius = trackRadius,
            )
            val filled = start + (end - start) * fraction
            if (filled > start) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(progressColor, secondaryColor),
                        startX = start,
                        endX = end,
                    ),
                    topLeft = Offset(start, y - trackHeight / 2f),
                    size = Size(filled - start, trackHeight),
                    cornerRadius = trackRadius,
                )
            }
            drawCircle(
                color = progressColor,
                radius = thumbRadius,
                center = Offset(filled, y),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.5f),
                radius = thumbRadius * 0.26f,
                center = Offset(filled, y),
            )
        }
    }
}

@Composable
private fun TransportControls(
    isPlaying: Boolean,
    isBuffering: Boolean,
    canPlay: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    onShuffle: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onRepeat: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        ModeButton(
            active = shuffleEnabled,
            icon = Icons.Default.Shuffle,
            description = if (shuffleEnabled) "Turn shuffle off" else "Turn shuffle on",
            onClick = onShuffle,
        )
        IconButton(
            onClick = onPrevious,
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            Icon(
                imageVector = Icons.Default.SkipPrevious,
                contentDescription = "Previous track",
                modifier = Modifier.size(30.dp),
            )
        }
        PlayButton(
            isPlaying = isPlaying,
            isBuffering = isBuffering,
            enabled = canPlay,
            onClick = onTogglePlay,
        )
        IconButton(
            onClick = onNext,
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            Icon(
                imageVector = Icons.Default.SkipNext,
                contentDescription = "Next track",
                modifier = Modifier.size(30.dp),
            )
        }
        ModeButton(
            active = repeatMode != Player.REPEAT_MODE_OFF,
            icon = if (repeatMode == Player.REPEAT_MODE_ONE) {
                Icons.Default.RepeatOne
            } else {
                Icons.Default.Repeat
            },
            description = when (repeatMode) {
                Player.REPEAT_MODE_ONE -> "Repeat one"
                Player.REPEAT_MODE_ALL -> "Repeat all"
                else -> "Repeat off"
            },
            onClick = onRepeat,
        )
    }
}

@Composable
private fun ModeButton(
    active: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    val containerColor by animateColorAsState(
        targetValue = if (active) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            androidx.compose.ui.graphics.Color.Transparent
        },
        animationSpec = BuffoMotion.effects(),
        label = "modeContainer",
    )
    val contentColor by animateColorAsState(
        targetValue = if (active) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = BuffoMotion.effects(),
        label = "modeContent",
    )
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(containerColor),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = contentColor,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun PlayButton(
    isPlaying: Boolean,
    isBuffering: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = BuffoMotion.fastSpatial(),
        label = "playButtonScale",
    )
    val shape = RoundedCornerShape(30.dp)
    Box(
        modifier = Modifier
            .size(82.dp)
            .scale(scale)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary,
                        Color(0xFFFF7E5F),
                    ),
                ),
            )
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.foundation.LocalIndication.current,
                enabled = enabled,
                role = androidx.compose.ui.semantics.Role.Button,
                onClick = { if (enabled && !isBuffering) onClick() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (isBuffering) {
            CircularProgressIndicator(
                modifier = Modifier.size(30.dp),
                strokeWidth = 3.dp,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        } else {
            AnimatedContent(
                targetState = isPlaying,
                transitionSpec = {
                    (scaleIn(
                        initialScale = 0.7f,
                        animationSpec = BuffoMotion.fastSpatial(),
                    ) + fadeIn(animationSpec = BuffoMotion.effects()))
                        .togetherWith(
                            scaleOut(
                                targetScale = 0.7f,
                                animationSpec = BuffoMotion.fastSpatial(),
                            ) + fadeOut(animationSpec = BuffoMotion.effects()),
                        )
                },
                label = "playPause",
            ) { playing ->
                Icon(
                    imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (playing) "Pause" else "Play",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(38.dp),
                )
            }
        }
    }
}

@Composable
private fun UpNextCard(
    item: QueueItem,
    onOpenQueue: () -> Unit,
    onSkip: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .clickable(onClick = onOpenQueue)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                item.artworkUri?.let { artwork ->
                    AsyncImage(
                        model = artwork,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(14.dp)),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "UP NEXT",
                    style = BuffoType.Eyebrow,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.artist ?: "Unknown artist",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onSkip,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.SkipNext,
                    contentDescription = "Skip to next track",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun QueueSheetContent(
    queue: List<QueueItem>,
    onPlayItem: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onMoveItem: (Int, Int) -> Unit,
    onClear: () -> Unit,
) {
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val spacingPx = with(density) { 4.dp.toPx() }
    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableStateOf(0f) }
    var dragStep by remember { mutableStateOf(0f) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("Queue", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "${queue.size} ${if (queue.size == 1) "track" else "tracks"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (queue.size > 1) {
                TextButton(onClick = onClear) { Text("Clear") }
            }
        }

        Spacer(Modifier.height(12.dp))

        if (queue.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text("Nothing queued yet", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Songs you play are added here automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                state = listState,
                userScrollEnabled = draggingIndex == null,
                modifier = Modifier.heightIn(max = 460.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                itemsIndexed(
                    items = queue,
                    key = { _, item -> "${item.mediaId}#${item.index}" },
                ) { index, item ->
                    val isDragging = draggingIndex == index
                    // While dragging, open a live gap for the drop position. The
                    // neighbours spring up/down; the queue itself is only updated on
                    // release, so the drag gesture and list keys stay stable.
                    val activeTarget = if (draggingIndex != null && dragStep > 0f) {
                        val from = draggingIndex!!
                        (from + (dragOffset / dragStep).roundToInt())
                            .coerceIn(0, queue.lastIndex)
                    } else {
                        null
                    }
                    val shiftTarget = if (activeTarget != null && !isDragging) {
                        val from = draggingIndex!!
                        when {
                            from < activeTarget && index in (from + 1)..activeTarget ->
                                -dragStep
                            from > activeTarget && index in activeTarget until from ->
                                dragStep
                            else -> 0f
                        }
                    } else {
                        0f
                    }
                    val animatedShift by animateFloatAsState(
                        targetValue = shiftTarget,
                        animationSpec = BuffoMotion.fastSpatial(),
                        label = "queueShift",
                    )
                    val dragHandleModifier = Modifier.pointerInput(index, queue.size) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                draggingIndex = index
                                dragOffset = 0f
                                dragStep = listState.layoutInfo.visibleItemsInfo
                                    .firstOrNull { it.index == index }
                                    ?.size?.toFloat()
                                    ?.plus(spacingPx)
                                    ?: with(density) { 68.dp.toPx() }
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                dragOffset += amount.y
                            },
                            onDragEnd = {
                                val from = draggingIndex ?: index
                                val step = dragStep.takeIf { it > 0f }
                                    ?: with(density) { 68.dp.toPx() }
                                val target = (from + (dragOffset / step).roundToInt())
                                    .coerceIn(0, queue.lastIndex)
                                if (target != from) onMoveItem(from, target)
                                draggingIndex = null
                                dragOffset = 0f
                            },
                            onDragCancel = {
                                draggingIndex = null
                                dragOffset = 0f
                            },
                        )
                    }
                    QueueRow(
                        item = item,
                        isFirst = index == 0,
                        isLast = index == queue.lastIndex,
                        onPlay = { onPlayItem(item.index) },
                        onRemove = { onRemove(item.index) },
                        onMoveUp = if (index > 0) {
                            { onMoveItem(index, index - 1) }
                        } else {
                            null
                        },
                        onMoveDown = if (index < queue.lastIndex) {
                            { onMoveItem(index, index + 1) }
                        } else {
                            null
                        },
                        onMoveTop = if (index > 0) {
                            { onMoveItem(index, 0) }
                        } else {
                            null
                        },
                        onMoveBottom = if (index < queue.lastIndex) {
                            { onMoveItem(index, queue.lastIndex) }
                        } else {
                            null
                        },
                        modifier = Modifier
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer {
                                translationY = if (isDragging) dragOffset else animatedShift
                            },
                        dragHandleModifier = dragHandleModifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueRow(
    item: QueueItem,
    isFirst: Boolean,
    isLast: Boolean,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    onMoveTop: (() -> Unit)?,
    onMoveBottom: (() -> Unit)?,
    modifier: Modifier = Modifier,
    dragHandleModifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val playing = item.isCurrent
    val background = if (playing) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val titleColor = if (playing) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val supportingColor = if (playing) {
        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val shape = RoundedCornerShape(
        topStart = if (isFirst) 24.dp else 10.dp,
        topEnd = if (isFirst) 24.dp else 10.dp,
        bottomStart = if (isLast) 24.dp else 10.dp,
        bottomEnd = if (isLast) 24.dp else 10.dp,
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .clickable(onClick = onPlay)
            .padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .then(dragHandleModifier),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.DragHandle,
                contentDescription = "Hold and drag to reorder",
                tint = supportingColor,
                modifier = Modifier.size(20.dp),
            )
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = null,
                tint = supportingColor,
                modifier = Modifier.size(20.dp),
            )
            item.artworkUri?.let { artwork ->
                AsyncImage(
                    model = artwork,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(14.dp)),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = titleColor,
            )
            Text(
                text = item.artist ?: "Unknown artist",
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = supportingColor,
            )
        }
        if (playing) {
            Icon(
                imageVector = Icons.Default.GraphicEq,
                contentDescription = "Playing",
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(4.dp))
        }
        Box {
            IconButton(
                onClick = { menuExpanded = true },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "Queue options",
                    tint = supportingColor,
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text("Move up") },
                    enabled = onMoveUp != null,
                    onClick = {
                        menuExpanded = false
                        onMoveUp?.invoke()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Move down") },
                    enabled = onMoveDown != null,
                    onClick = {
                        menuExpanded = false
                        onMoveDown?.invoke()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Move to top") },
                    enabled = onMoveTop != null,
                    onClick = {
                        menuExpanded = false
                        onMoveTop?.invoke()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Move to bottom") },
                    enabled = onMoveBottom != null,
                    onClick = {
                        menuExpanded = false
                        onMoveBottom?.invoke()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Remove from queue") },
                    leadingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onRemove()
                    },
                )
            }
        }
    }
}
