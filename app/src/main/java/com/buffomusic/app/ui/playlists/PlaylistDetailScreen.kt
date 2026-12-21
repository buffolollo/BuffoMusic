package com.buffomusic.app.ui.playlists

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.buffomusic.app.ui.components.BuffoIconButton
import com.buffomusic.app.ui.components.BuffoPrimaryPill
import com.buffomusic.app.ui.components.EmptyState
import com.buffomusic.app.ui.components.SongRow
import com.buffomusic.app.ui.theme.BuffoTheme
import com.buffomusic.app.ui.theme.BuffoType
import com.buffomusic.app.ui.theme.SleeveShape
import com.buffomusic.core.model.MediaContent

@Composable
fun PlaylistDetailScreen(
    onBack: () -> Unit,
    onPlay: (MediaContent.Song, List<MediaContent.Song>) -> Unit,
    onAddToQueue: (MediaContent.Song) -> Unit,
    onAddToPlaylist: (MediaContent.Song) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlaylistDetailViewModel = hiltViewModel(),
) {
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val title by viewModel.title.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()

    var renaming by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf(title) }
    var deleting by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        PlaylistHeader(
            title = title,
            onBack = onBack,
            onPlayAll = { onPlay(songs.first(), songs) },
            canPlay = songs.isNotEmpty(),
            isLocal = viewModel.isLocal,
            onRename = { newName = title; renaming = true },
            onDelete = { deleting = true },
        )

        when {
            songs.isEmpty() -> EmptyState(
                title = "Empty playlist",
                message = "Use the three-dot menu on a song to add it here.",
                icon = Icons.Default.PlaylistPlay,
                modifier = Modifier.fillMaxSize(),
            )

            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 16.dp),
                contentPadding = PaddingValues(top = 2.dp, bottom = 12.dp),
            ) {
                item(key = "hero") {
                    PlaylistHero(
                        title = title,
                        songs = songs,
                        onPlayAll = { onPlay(songs.first(), songs) },
                    )
                }
                itemsIndexed(songs, key = { index, song -> song.id.raw + index }) { index, song ->
                    SongRow(
                        song = song,
                        isFavorite = favoriteIds.contains(song.id.raw),
                        onPlay = { onPlay(song, songs) },
                        onFavorite = { viewModel.toggleFavorite(song) },
                        onAddToQueue = { onAddToQueue(song) },
                        onAddToPlaylist = { onAddToPlaylist(song) },
                        onMoveUp = if (index > 0 && viewModel.isLocal) {
                            { viewModel.move(index, index - 1) }
                        } else {
                            null
                        },
                        onMoveDown = if (index < songs.lastIndex && viewModel.isLocal) {
                            { viewModel.move(index, index + 1) }
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }

    if (renaming) {
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Rename playlist") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.rename(newName)
                    renaming = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
        )
    }

    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Delete playlist?") },
            text = { Text("The songs stay in your library.") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    viewModel.delete(onBack)
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PlaylistHeader(
    title: String,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    canPlay: Boolean,
    isLocal: Boolean,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BuffoIconButton(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            onClick = onBack,
            contentDescription = "Back",
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "PLAYLIST",
                style = BuffoType.Eyebrow,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = title,
                style = BuffoType.Editorial,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BuffoIconButton(
            icon = Icons.Default.PlayArrow,
            onClick = onPlayAll,
            contentDescription = "Play all",
            containerColor = if (canPlay) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = if (canPlay) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (isLocal) {
            Spacer(Modifier.width(8.dp))
            BuffoIconButton(
                icon = Icons.Default.Edit,
                onClick = onRename,
                contentDescription = "Rename playlist",
            )
            Spacer(Modifier.width(8.dp))
            BuffoIconButton(
                icon = Icons.Default.Delete,
                onClick = onDelete,
                contentDescription = "Delete playlist",
            )
        }
    }
}

@Composable
private fun PlaylistHero(
    title: String,
    songs: List<MediaContent.Song>,
    onPlayAll: () -> Unit,
) {
    val edge = BuffoTheme.colors.tileEdge
    val cover = songs.firstOrNull()?.artworkUri
    Surface(
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .border(1.dp, edge, RoundedCornerShape(30.dp)),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(118.dp)
                        .clip(SleeveShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .border(1.dp, edge, SleeveShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(36.dp),
                    )
                    if (cover != null) {
                        AsyncImage(
                            model = cover,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "COLLECTION",
                        style = BuffoType.Eyebrow,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Text(
                        text = title,
                        style = BuffoType.Editorial,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Text(
                        text = "${songs.size} ${if (songs.size == 1) "track" else "tracks"}",
                        style = BuffoType.Tabular,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            BuffoPrimaryPill(
                text = "Play all",
                icon = Icons.Default.PlaylistPlay,
                onClick = onPlayAll,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 13.dp),
            )
        }
    }
}
