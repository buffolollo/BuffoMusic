package com.buffomusic.app.ui.playlists

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.buffomusic.app.ui.components.EmptyState
import com.buffomusic.app.ui.components.SongRow
import com.buffomusic.app.ui.theme.BuffoType
import com.buffomusic.core.model.MediaContent

@OptIn(ExperimentalMaterial3Api::class)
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
        TopAppBar(
            title = {
                Text(
                    text = title,
                    style = BuffoType.Editorial,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                IconButton(onClick = { onPlay(songs.first(), songs) }, enabled = songs.isNotEmpty()) {
                    Icon(Icons.Default.PlaylistPlay, contentDescription = "Play all")
                }
                if (viewModel.isLocal) {
                    IconButton(onClick = { newName = title; renaming = true }) {
                        Icon(Icons.Default.Edit, contentDescription = "Rename playlist")
                    }
                    IconButton(onClick = { deleting = true }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete playlist")
                    }
                }
            },
        )

        when {
            songs.isEmpty() -> EmptyState(
                title = "Empty playlist",
                message = "Use the three-dot menu on a song to add it here.",
                icon = Icons.Default.PlaylistPlay,
                modifier = Modifier.fillMaxSize(),
            )

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize().padding(bottom = 16.dp),
                contentPadding = PaddingValues(horizontal = 0.dp),
            ) {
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
