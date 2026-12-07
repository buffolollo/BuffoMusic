package com.buffomusic.app.ui.playlists

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.buffomusic.core.model.MediaContent

@Composable
fun AddToPlaylistDialog(
    song: MediaContent.Song,
    viewModel: PlaylistsViewModel,
    onDismiss: () -> Unit,
) {
    val playlists by viewModel.all.collectAsStateWithLifecycle()
    var newName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to playlist") },
        text = {
            Column {
                if (playlists.isEmpty()) {
                    Text(
                        "No playlists yet — create one below.",
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
                playlists.forEach { playlist ->
                    ListItem(
                        headlineContent = { Text(playlist.title) },
                        supportingContent = { Text(playlist.subtitle ?: "") },
                        modifier = Modifier.clickable {
                            viewModel.addSong(playlist.id, song)
                            onDismiss()
                        },
                    )
                }
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("New playlist") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                )
                TextButton(
                    onClick = {
                        if (newName.isNotBlank()) {
                            viewModel.create(newName, listOf(song))
                            onDismiss()
                        }
                    },
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    Text("Create playlist with this song")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
