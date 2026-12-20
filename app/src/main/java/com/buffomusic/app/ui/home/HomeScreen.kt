package com.buffomusic.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.buffomusic.app.ui.components.ContentTile
import com.buffomusic.app.ui.components.ErrorState
import com.buffomusic.app.ui.components.LoadingState
import com.buffomusic.app.ui.components.SectionHeader
import com.buffomusic.app.ui.components.fallbackIconFor
import com.buffomusic.app.ui.components.tileImageFor
import com.buffomusic.app.ui.theme.BuffoTheme
import com.buffomusic.app.ui.theme.BuffoType
import com.buffomusic.app.ui.theme.HeroShape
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
                    contentPadding = PaddingValues(top = 0.dp),
                ) {
                    if (data.recent.isNotEmpty()) {
                        item(key = "hero") {
                            SectionHeader("Continue listening", "Pick up where you left off")
                            ContinueListeningCard(
                                song = data.recent.first(),
                                onPlay = { onPlay(data.recent.first(), data.recent) },
                            )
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
                            SectionHeader("Your libraries", "Sources and collections")
                            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp)) {
                                items(sections, key = { it.id.raw }) { content ->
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
                                        modifier = Modifier.width(132.dp),
                                        fallbackIcon = fallbackIconFor(content),
                                        imageModel = tileImageFor(content),
                                        onClick = { onOpenSection(content.id.raw) },
                                    )
                                    Spacer(Modifier.size(12.dp))
                                }
                            }
                        }
                    }

                    if (data.favorites.isNotEmpty()) {
                        item(key = "favorites") {
                            SectionHeader(
                                title = "Favorites",
                                subtitle = "The tracks you keep coming back to",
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
                                        modifier = Modifier.width(132.dp),
                                        onClick = { onPlay(song, data.favorites) },
                                    )
                                    Spacer(Modifier.size(12.dp))
                                }
                            }
                        }
                    }

                    item(key = "connect") {
                        Spacer(Modifier.height(8.dp))
                        MakeItYoursCard(onSettings = onSettings)
                        Spacer(Modifier.height(24.dp))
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
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("BuffoMusic", style = MaterialTheme.typography.headlineMedium)
            Text(
                text = "Your music, everywhere",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onSearch) {
            Icon(Icons.Default.Search, contentDescription = "Search music")
        }
        IconButton(onClick = onSettings) {
            Icon(Icons.Default.Settings, contentDescription = "Settings")
        }
    }
}

@Composable
private fun ContinueListeningCard(song: MediaContent.Song, onPlay: () -> Unit) {
    val glow = BuffoTheme.colors
    Row(
        modifier = Modifier
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clip(HeroShape)
            .background(
                Brush.linearGradient(
                    listOf(glow.heroGlow, MaterialTheme.colorScheme.surfaceContainerHigh),
                ),
            )
            .clickable(onClick = onPlay)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(30.dp),
            )
            AsyncImage(
                model = song.artworkUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "RECENTLY PLAYED",
                style = BuffoType.Eyebrow,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = song.title,
                style = BuffoType.Editorial,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                text = song.subtitle ?: "Unknown artist",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Play again",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun MakeItYoursCard(onSettings: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = "MAKE IT YOURS",
                style = BuffoType.Eyebrow,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Bring your own library",
                style = BuffoType.Editorial,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                text = "Connect Jellyfin or point YouTube at your BuffoMusicAPI server. " +
                    "Everything is also available on Android Auto by voice, tap or browse.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            FilledTonalButton(
                onClick = onSettings,
                modifier = Modifier.padding(top = 16.dp),
            ) {
                Text("Open settings")
            }
        }
    }
}
