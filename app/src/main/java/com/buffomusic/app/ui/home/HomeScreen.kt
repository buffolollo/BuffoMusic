package com.buffomusic.app.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.buffomusic.app.ui.components.BrandMark
import com.buffomusic.app.ui.components.BuffoIconButton
import com.buffomusic.app.ui.components.BuffoPrimaryPill
import com.buffomusic.app.ui.components.ContentTile
import com.buffomusic.app.ui.components.EqualizerBars
import com.buffomusic.app.ui.components.ErrorState
import com.buffomusic.app.ui.components.LoadingState
import com.buffomusic.app.ui.components.SectionHeader
import com.buffomusic.app.ui.components.VinylDisc
import com.buffomusic.app.ui.components.fallbackIconFor
import com.buffomusic.app.ui.components.tileImageFor
import com.buffomusic.app.ui.theme.BuffoMotion
import com.buffomusic.app.ui.theme.BuffoTheme
import com.buffomusic.app.ui.theme.BuffoType
import com.buffomusic.app.ui.theme.HeroShape
import com.buffomusic.app.ui.theme.PanelShape
import com.buffomusic.app.ui.theme.TileArchShape
import com.buffomusic.app.ui.theme.TileCutShape
import com.buffomusic.app.ui.theme.TileShape
import com.buffomusic.core.model.MediaContent
import com.buffomusic.core.model.MediaId
import com.buffomusic.core.model.SectionIcon

@Composable
fun HomeScreen(
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onOpenSection: (String) -> Unit,
    onPlay: (MediaContent.Song, List<MediaContent.Song>) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize()) {
        HomeHeader(onSearch = onSearch, onSettings = onSettings)
        when (state) {
            is HomeViewModel.UiState.Loading -> LoadingState(Modifier.fillMaxSize())

            is HomeViewModel.UiState.Error -> ErrorState(
                message = (state as HomeViewModel.UiState.Error).message,
                onRetry = viewModel::retry,
                modifier = Modifier.fillMaxSize(),
            )

            is HomeViewModel.UiState.Success -> {
                val data = (state as HomeViewModel.UiState.Success).data
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 16.dp),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
                ) {
                    item(key = "hero") {
                        if (data.recent.isNotEmpty()) {
                            SectionHeader(
                                title = "Back in the groove",
                                subtitle = "Pick up where you left off",
                                eyebrow = "CONTINUE LISTENING",
                            )
                            ContinueListeningCard(
                                song = data.recent.first(),
                                totalTracks = data.recent.size,
                                onPlay = { onPlay(data.recent.first(), data.recent) },
                            )
                        } else {
                            StartListeningCard(onSearch = onSearch, onSettings = onSettings)
                        }
                    }

                    val sections = listOf(
                        MediaContent.Section(
                            id = MediaId.section(MediaId.LOCAL, "playlists"),
                            title = "Playlists",
                            subtitle = "Your saved collections",
                            icon = SectionIcon.PLAYLISTS,
                        ),
                    ) + data.sections

                    if (sections.isNotEmpty()) {
                        item(key = "sources") {
                            SectionHeader(
                                title = "Your libraries",
                                subtitle = "Sources and collections",
                                eyebrow = "COLLECTIONS",
                            )
                            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp)) {
                                itemsIndexed(sections, key = { _, content -> content.id.raw }) { index, content ->
                                    val shapes = listOf(TileCutShape, TileShape, TileArchShape)
                                    val accents = listOf(
                                        MaterialTheme.colorScheme.primaryContainer,
                                        MaterialTheme.colorScheme.secondaryContainer,
                                        MaterialTheme.colorScheme.tertiaryContainer,
                                    )
                                    ContentTile(
                                        title = when (content) {
                                            is MediaContent.Section -> content.title
                                            is MediaContent.Album -> content.title
                                            is MediaContent.Artist -> content.title
                                            is MediaContent.Playlist -> content.title
                                            is MediaContent.Genre -> content.title
                                            is MediaContent.Song -> content.title
                                        },
                                        subtitle = content.subtitle,
                                        artworkUri = content.artworkUri,
                                        modifier = Modifier.width(148.dp),
                                        fallbackIcon = fallbackIconFor(content),
                                        imageModel = tileImageFor(content),
                                        shape = shapes[index % shapes.size],
                                        fallbackAccent = accents[index % accents.size],
                                        onClick = { onOpenSection(content.id.raw) },
                                    )
                                    Spacer(Modifier.width(14.dp))
                                }
                            }
                        }
                    }

                    if (data.favorites.isNotEmpty()) {
                        item(key = "favorites") {
                            SectionHeader(
                                title = "Favorites",
                                subtitle = "The tracks you keep coming back to",
                                eyebrow = "YOUR PICKS",
                                actionLabel = "See all",
                                onAction = {
                                    onOpenSection(MediaId.section(MediaId.LOCAL, "favorites").raw)
                                },
                            )
                            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp)) {
                                items(data.favorites.take(12), key = { it.id.raw }) { song ->
                                    ContentTile(
                                        title = song.title,
                                        subtitle = song.subtitle,
                                        artworkUri = song.artworkUri,
                                        modifier = Modifier.width(148.dp),
                                        shape = TileShape,
                                        onClick = { onPlay(song, data.favorites) },
                                    )
                                    Spacer(Modifier.width(14.dp))
                                }
                            }
                        }
                    }

                    item(key = "connect") {
                        Spacer(Modifier.height(10.dp))
                        MakeItYoursCard(onSettings = onSettings)
                        Spacer(Modifier.height(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeader(
    onSearch: () -> Unit,
    onSettings: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BrandMark(size = 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("BuffoMusic", style = BuffoType.Editorial)
            Text(
                text = "YOUR LISTENING ROOM",
                style = BuffoType.Eyebrow,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        BuffoIconButton(
            icon = Icons.Default.Search,
            onClick = onSearch,
            contentDescription = "Search music",
        )
        Spacer(Modifier.width(8.dp))
        BuffoIconButton(
            icon = Icons.Default.Settings,
            onClick = onSettings,
            contentDescription = "Settings",
        )
    }
}

@Composable
private fun ContinueListeningCard(
    song: MediaContent.Song,
    totalTracks: Int,
    onPlay: () -> Unit,
) {
    val glow = BuffoTheme.colors
    val edge = glow.tileEdge
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = BuffoMotion.fastSpatial(),
        label = "heroPress",
    )

    Box(
        modifier = Modifier
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .fillMaxWidth()
            .scale(scale)
            .clip(HeroShape)
            .background(
                Brush.linearGradient(
                    listOf(
                        glow.heroGlow,
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        glow.heroGlowSecondary.copy(alpha = 0.72f),
                    ),
                ),
            )
            .border(1.dp, edge, HeroShape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onPlay,
            ),
    ) {
        Canvas(Modifier.matchParentSize()) {
            // Concentric record grooves echo the vinyl behind the cover.
            val center = Offset(size.width * 1.02f, size.height * 0.12f)
            for (index in 1..4) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.045f),
                    radius = size.height * (0.34f + index * 0.22f),
                    center = center,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()),
                )
            }
        }
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EqualizerBars(
                        modifier = Modifier.size(15.dp, 12.dp),
                        playing = true,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "RECENTLY PLAYED",
                        style = BuffoType.Eyebrow,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = song.title,
                    style = BuffoType.Editorial,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Text(
                    text = song.subtitle ?: "Unknown artist",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Spacer(Modifier.height(14.dp))
                BuffoPrimaryPill(
                    text = "Play again",
                    icon = Icons.Default.PlayArrow,
                    onClick = onPlay,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                )
                if (totalTracks > 1) {
                    Text(
                        text = "$totalTracks tracks in queue",
                        style = BuffoType.Tabular,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.padding(top = 9.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier.size(124.dp),
                contentAlignment = Alignment.Center,
            ) {
                VinylDisc(
                    modifier = Modifier
                        .size(108.dp)
                        .align(Alignment.CenterEnd)
                        .offset(x = 8.dp, y = 4.dp),
                    rotating = false,
                )
                Box(
                    modifier = Modifier
                        .size(104.dp)
                        .align(Alignment.CenterStart)
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(24.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp),
                    )
                    if (song.artworkUri != null) {
                        AsyncImage(
                            model = song.artworkUri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StartListeningCard(
    onSearch: () -> Unit,
    onSettings: () -> Unit,
) {
    val edge = BuffoTheme.colors.tileEdge
    Surface(
        shape = HeroShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .border(1.dp, edge, HeroShape),
    ) {
        Column(modifier = Modifier.padding(22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandMark(size = 40.dp)
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "START THE NIGHT",
                    style = BuffoType.Eyebrow,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = "Nothing queued yet.\nFind something worth repeating.",
                style = BuffoType.Editorial,
                modifier = Modifier.padding(top = 16.dp),
            )
            Text(
                text = "Search across YouTube and your connected Jellyfin library, " +
                    "or open Settings to link a source.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            Row(
                modifier = Modifier.padding(top = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BuffoPrimaryPill(
                    text = "Search music",
                    icon = Icons.Default.Search,
                    onClick = onSearch,
                )
                Spacer(Modifier.width(10.dp))
                BuffoPrimaryPill(
                    text = "Settings",
                    icon = Icons.Default.Settings,
                    onClick = onSettings,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun MakeItYoursCard(onSettings: () -> Unit) {
    val edge = BuffoTheme.colors.tileEdge
    val tertiary = MaterialTheme.colorScheme.tertiary
    val onSurface = MaterialTheme.colorScheme.onSurface
    Surface(
        shape = PanelShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .border(1.dp, edge, PanelShape),
    ) {
        Box {
            Canvas(Modifier.matchParentSize()) {
                val start = Offset(size.width * 0.9f, size.height * 0.1f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            tertiary.copy(alpha = 0.16f),
                            Color.Transparent,
                        ),
                        center = start,
                        radius = size.width * 0.55f,
                    ),
                    radius = size.width * 0.55f,
                    center = start,
                )
                for (index in 1..3) {
                    drawCircle(
                        color = onSurface.copy(alpha = 0.05f),
                        radius = size.width * (0.18f + index * 0.12f),
                        center = start,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()),
                    )
                }
            }
            Column(modifier = Modifier.padding(22.dp)) {
                Text(
                    text = "OPEN STUDIO",
                    style = BuffoType.Eyebrow,
                    color = MaterialTheme.colorScheme.tertiary,
                )
                Text(
                    text = "Bring your own library",
                    style = BuffoType.Editorial,
                    modifier = Modifier.padding(top = 5.dp),
                )
                Text(
                    text = "Connect Jellyfin or point YouTube at your BuffoMusicAPI server. " +
                        "Everything is also available on Android Auto by voice, tap or browse.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                BuffoPrimaryPill(
                    text = "Open settings",
                    icon = Icons.Default.Settings,
                    onClick = onSettings,
                    modifier = Modifier.padding(top = 18.dp),
                )
            }
        }
    }
}
