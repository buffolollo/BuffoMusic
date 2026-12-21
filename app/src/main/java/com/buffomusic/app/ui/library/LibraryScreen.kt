package com.buffomusic.app.ui.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.buffomusic.app.ui.components.BuffoIconButton
import com.buffomusic.app.ui.components.BuffoPrimaryPill
import com.buffomusic.app.ui.components.ContentTile
import com.buffomusic.app.ui.components.EmptyState
import com.buffomusic.app.ui.components.ErrorState
import com.buffomusic.app.ui.components.LoadingState
import com.buffomusic.app.ui.components.SongRow
import com.buffomusic.app.ui.components.fallbackIconFor
import com.buffomusic.app.ui.components.tileImageFor
import com.buffomusic.app.ui.playlists.PlaylistsViewModel
import com.buffomusic.app.ui.theme.BuffoTheme
import com.buffomusic.app.ui.theme.BuffoType
import com.buffomusic.app.ui.theme.PanelShape
import com.buffomusic.app.ui.theme.TileArchShape
import com.buffomusic.app.ui.theme.TileCutShape
import com.buffomusic.app.ui.theme.TileShape
import com.buffomusic.core.model.MediaContent
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onPlay: (MediaContent.Song, List<MediaContent.Song>) -> Unit,
    onAddToQueue: (MediaContent.Song) -> Unit,
    onAddToPlaylist: (MediaContent.Song) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel(),
    playlistsViewModel: PlaylistsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showCreate by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val json = playlistsViewModel.exportJson().getOrNull()
            if (json == null) {
                status = "Export failed"
                return@launch
            }
            runCatching {
                val stream = context.contentResolver.openOutputStream(uri)
                    ?: error("Could not open the export destination")
                stream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            }.onSuccess { status = "Playlists exported" }
                .onFailure { status = "Export failed" }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (text == null) {
                status = "Import failed"
                return@launch
            }
            val count = playlistsViewModel.importJson(text).getOrNull()
            status = if (count == null) "Import failed" else "Imported $count playlists"
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        LibraryHeader(
            title = viewModel.title(),
            onBack = onBack,
            isPlaylistsList = viewModel.isPlaylistsList(),
            onCreatePlaylist = { newName = ""; showCreate = true },
            onImport = { importLauncher.launch(arrayOf("application/json", "*/*")) },
            onExport = { exportLauncher.launch("buffomusic-playlists.json") },
        )
        status?.let { message ->
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
            ) {
                Text(
                    text = message,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                )
            }
        }
        when (state) {
            is LibraryViewModel.UiState.Loading -> LoadingState(Modifier.fillMaxSize())

            is LibraryViewModel.UiState.Error -> ErrorState(
                message = (state as LibraryViewModel.UiState.Error).message,
                onRetry = viewModel::load,
                modifier = Modifier.fillMaxSize(),
            )

            is LibraryViewModel.UiState.Empty -> EmptyState(
                title = if (viewModel.isFavoritesList()) "No favorites yet" else "Nothing here yet",
                message = if (viewModel.isFavoritesList()) {
                    "Tap the heart on any song to keep it here."
                } else {
                    "Browse another section or search for something to play."
                },
                icon = if (viewModel.isFavoritesList()) {
                    Icons.Default.FavoriteBorder
                } else {
                    Icons.Default.LibraryMusic
                },
                modifier = Modifier.fillMaxSize().padding(32.dp),
            )

            is LibraryViewModel.UiState.Success -> {
                val items = (state as LibraryViewModel.UiState.Success).items
                val songs = items.filterIsInstance<MediaContent.Song>()
                val containers = items.filter { it !is MediaContent.Song }

                if (songs.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 16.dp),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
                    ) {
                        item(key = "summary") {
                            val edge = BuffoTheme.colors.tileEdge
                            Surface(
                                shape = PanelShape,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 8.dp)
                                    .border(1.dp, edge, PanelShape),
                            ) {
                                Row(
                                    modifier = Modifier.padding(18.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${songs.size} ${if (songs.size == 1) "track" else "tracks"}",
                                            style = BuffoType.Editorial,
                                        )
                                        Text(
                                            text = "Tap a track to start the queue",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    BuffoPrimaryPill(
                                        text = "Play all",
                                        icon = Icons.Default.PlayArrow,
                                        onClick = { onPlay(songs.first(), songs) },
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp),
                                    )
                                }
                            }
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
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(148.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 20.dp,
                            end = 20.dp,
                            top = 10.dp,
                            bottom = 20.dp,
                        ),
                    ) {
                        itemsIndexed(containers, key = { _, content -> content.id.raw }) { index, content ->
                            val shapes = listOf(TileCutShape, TileShape, TileArchShape)
                            val accents = listOf(
                                MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.secondaryContainer,
                                MaterialTheme.colorScheme.tertiaryContainer,
                            )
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
                                fallbackIcon = fallbackIconFor(content),
                                imageModel = tileImageFor(content),
                                shape = shapes[index % shapes.size],
                                fallbackAccent = accents[index % accents.size],
                                onClick = { onOpen(content.id.raw) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("New playlist") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Playlist name") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newName.isNotBlank()) {
                        playlistsViewModel.create(newName)
                        showCreate = false
                    }
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun LibraryHeader(
    title: String,
    onBack: () -> Unit,
    isPlaylistsList: Boolean,
    onCreatePlaylist: () -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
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
                text = "LIBRARY",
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
        if (isPlaylistsList) {
            BuffoIconButton(
                icon = Icons.Default.Add,
                onClick = onCreatePlaylist,
                contentDescription = "New playlist",
            )
            Spacer(Modifier.width(8.dp))
            var menuExpanded by remember { mutableStateOf(false) }
            Box {
                BuffoIconButton(
                    icon = Icons.Default.MoreVert,
                    onClick = { menuExpanded = true },
                    contentDescription = "Playlist options",
                )
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Import playlists") },
                        leadingIcon = {
                            Icon(Icons.Default.FileUpload, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onImport()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Export playlists") },
                        leadingIcon = {
                            Icon(Icons.Default.FileDownload, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onExport()
                        },
                    )
                }
            }
        }
    }
}
