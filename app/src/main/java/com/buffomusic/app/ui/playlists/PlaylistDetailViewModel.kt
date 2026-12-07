package com.buffomusic.app.ui.playlists

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.buffomusic.app.navigation.PlaylistRoute
import com.buffomusic.core.domain.ObserveFavoritesUseCase
import com.buffomusic.core.domain.PlaylistsUseCase
import com.buffomusic.core.domain.ToggleFavoriteUseCase
import com.buffomusic.core.model.MediaContent
import com.buffomusic.core.model.MediaId
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlaylistDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val playlists: PlaylistsUseCase,
    observeFavorites: ObserveFavoritesUseCase,
    private val toggleFavoriteSong: ToggleFavoriteUseCase,
) : ViewModel() {

    val playlistId: MediaId = MediaId(savedStateHandle.toRoute<PlaylistRoute>().playlistId)
    private val reload = MutableStateFlow(0)

    val title: StateFlow<String> = playlists().map { list ->
        list.firstOrNull { it.id == playlistId }?.title ?: "Playlist"
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "Playlist")

    val songs: StateFlow<List<MediaContent.Song>> = reload.flatMapLatest {
        flow { emit(playlists.songs(playlistId).getOrDefault(emptyList())) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favoriteIds: StateFlow<Set<String>> = observeFavorites()
        .map { songs -> songs.mapTo(mutableSetOf()) { it.id.raw } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    fun toggleFavorite(song: MediaContent.Song) {
        viewModelScope.launch { toggleFavoriteSong(song) }
    }

    fun removeAt(position: Int) {
        viewModelScope.launch {
            playlists.removeAt(playlistId, position)
            reload.value += 1
        }
    }

    fun move(from: Int, to: Int) {
        viewModelScope.launch {
            playlists.move(playlistId, from, to)
            reload.value += 1
        }
    }

    fun rename(name: String) {
        viewModelScope.launch { playlists.rename(playlistId, name) }
    }

    fun delete(onDone: () -> Unit) {
        viewModelScope.launch {
            playlists.delete(playlistId)
            onDone()
        }
    }

    val isLocal: Boolean = playlistId.sourceId == MediaId.LOCAL
}
