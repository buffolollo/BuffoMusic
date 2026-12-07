package com.buffomusic.app.ui.playlists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.buffomusic.core.domain.PlaylistsUseCase
import com.buffomusic.core.model.MediaContent
import com.buffomusic.core.model.MediaId
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PlaylistsViewModel @Inject constructor(
    private val playlists: PlaylistsUseCase,
) : ViewModel() {

    val all: StateFlow<List<MediaContent.Playlist>> = playlists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun create(name: String, songs: List<MediaContent.Song> = emptyList()) {
        if (name.isBlank()) return
        viewModelScope.launch { playlists.create(name.trim(), songs) }
    }

    fun addSong(playlistId: MediaId, song: MediaContent.Song) {
        viewModelScope.launch { playlists.addSong(playlistId, song) }
    }

    fun delete(id: MediaId) {
        viewModelScope.launch { playlists.delete(id) }
    }

    fun rename(id: MediaId, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { playlists.rename(id, name.trim()) }
    }

    suspend fun exportJson(): Result<String> = playlists.export()

    suspend fun importJson(json: String): Result<Int> = playlists.import(json)
}
