package com.buffomusic.app.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.buffomusic.app.ui.components.ContentTile
import com.buffomusic.app.ui.components.EmptyState
import com.buffomusic.app.ui.components.ErrorState
import com.buffomusic.app.ui.components.LoadingState
import com.buffomusic.app.ui.components.SectionHeader
import com.buffomusic.app.ui.components.SongRow
import com.buffomusic.app.ui.components.VoiceSearchBar
import com.buffomusic.app.ui.components.fallbackIconFor
import com.buffomusic.app.ui.components.tileImageFor
import com.buffomusic.core.model.MediaContent

@Composable
fun SearchScreen(
    onPlay: (MediaContent.Song, List<MediaContent.Song>) -> Unit,
    onOpen: (String) -> Unit,
    onAddToQueue: (MediaContent.Song) -> Unit,
    onAddToPlaylist: (MediaContent.Song) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val recent by viewModel.recentQueries.collectAsStateWithLifecycle()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize()) {
        VoiceSearchBar(
            query = query,
            onQueryChange = viewModel::onQueryChange,
            onSearch = viewModel::onSearch,
        )
        when (state) {
            is SearchViewModel.UiState.Idle -> {
                if (query.isBlank() && recent.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp),
                    ) {
                        item(key = "recent-header") { SectionHeader("Recent searches") }
                        itemsIndexed(recent, key = { _, previous -> previous }) { _, previous ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 2.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                    .clickable {
                                        viewModel.onQueryChange(previous)
                                        viewModel.onSearch(previous)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.History,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = previous,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                } else {
                    EmptyState(
                        title = "Find something to play",
                        message = "Type a song, artist or playlist — or tap the microphone and say it.",
                        icon = Icons.Default.Search,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            is SearchViewModel.UiState.Loading -> LoadingState(Modifier.fillMaxSize())

            is SearchViewModel.UiState.Error -> ErrorState(
                message = (state as SearchViewModel.UiState.Error).message,
                onRetry = { viewModel.onSearch(query) },
                modifier = Modifier.fillMaxSize(),
            )

            is SearchViewModel.UiState.Empty -> EmptyState(
                title = "No results",
                message = "Try a different spelling or a shorter query.",
                icon = Icons.Default.Search,
                modifier = Modifier.fillMaxSize(),
            )

            is SearchViewModel.UiState.Success -> {
                val results = (state as SearchViewModel.UiState.Success).results
                val songs = results.filterIsInstance<MediaContent.Song>()
                val others = results.filter { it !is MediaContent.Song }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 16.dp),
                    contentPadding = PaddingValues(top = 0.dp),
                ) {
                    if (others.isNotEmpty()) {
                        item(key = "browse-header") {
                            SectionHeader("Albums, artists & playlists")
                        }
                        item(key = "browse-row") {
                            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp)) {
                                items(others, key = { it.id.raw }) { content ->
                                    ContentTile(
                                        title = when (content) {
                                            is MediaContent.Album -> content.title
                                            is MediaContent.Artist -> content.title
                                            is MediaContent.Playlist -> content.title
                                            is MediaContent.Genre -> content.title
                                            is MediaContent.Section -> content.title
                                            is MediaContent.Song -> content.title
                                        },
                                        subtitle = content.subtitle,
                                        artworkUri = content.artworkUri,
                                        modifier = Modifier.width(132.dp),
                                        fallbackIcon = fallbackIconFor(content),
                                        imageModel = tileImageFor(content),
                                        onClick = { onOpen(content.id.raw) },
                                    )
                                }
                            }
                        }
                    }

                    if (songs.isNotEmpty()) {
                        item(key = "songs-header") {
                            SectionHeader("Songs", "${songs.size} results")
                        }
                        items(songs, key = { it.id.raw }) { song ->
                            SongRow(
                                song = song,
                                isFavorite = favoriteIds.contains(song.id.raw),
                                onPlay = { onPlay(song, songs) },
                                onFavorite = { viewModel.toggleFavorite(song) },
                                onAddToQueue = { onAddToQueue(song) },
                                onAddToPlaylist = { onAddToPlaylist(song) },
                            )
                        }
                    }
                }
            }
        }
    }
}
