package com.buffomusic.app.ui.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.buffomusic.app.navigation.LibraryRoute
import com.buffomusic.core.domain.BrowseLibraryUseCase
import com.buffomusic.core.domain.ObserveFavoritesUseCase
import com.buffomusic.core.domain.ToggleFavoriteUseCase
import com.buffomusic.core.model.MediaContent
import com.buffomusic.core.model.MediaId
import com.buffomusic.core.model.SectionIcon
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val browse: BrowseLibraryUseCase,
    observeFavorites: ObserveFavoritesUseCase,
    private val toggleFavoriteSong: ToggleFavoriteUseCase,
) : ViewModel() {

    val parentId: String = savedStateHandle.toRoute<LibraryRoute>().parentId
    private val isRoot = MediaId(parentId).raw == MediaId.ROOT
    private val isFavorites = MediaId(parentId).itemId == "favorites" &&
        MediaId(parentId).sourceId == MediaId.LOCAL

    sealed interface UiState {
        data object Loading : UiState
        data class Success(val items: List<MediaContent>) : UiState
        data object Empty : UiState
        data class Error(val message: String) : UiState
    }

    /** Bumped by [load] so retry re-runs the browse call. */
    private val reload = MutableStateFlow(0)

    val favoriteIds: StateFlow<Set<String>> = observeFavorites()
        .map { songs -> songs.mapTo(mutableSetOf()) { it.id.raw } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /**
     * The browse result is combined with the live favorites stream, so:
     *  - the library root always contains a "Favorites" section, with its real count;
     *  - toggling a heart updates the list immediately without a reload.
     */
    val uiState: StateFlow<UiState> = combine(
        reload.flatMapLatest {
            flow { emit(browse(MediaId(parentId))) }
        },
        observeFavorites(),
    ) { result, favorites ->
        result.fold(
            onSuccess = { items ->
                val merged = if (isRoot) {
                    listOf(favoritesSection(favorites), playlistsSection()) + items
                } else {
                    items
                }
                if (merged.isEmpty()) UiState.Empty else UiState.Success(merged)
            },
            onFailure = { UiState.Error(it.message ?: "Could not open this library") },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    fun load() {
        reload.value += 1
    }

    fun toggleFavorite(song: MediaContent.Song) {
        viewModelScope.launch { toggleFavoriteSong(song) }
    }

    fun isFavoritesList(): Boolean = isFavorites

    fun isPlaylistsList(): Boolean = MediaId(parentId).itemId == "playlists" &&
        MediaId(parentId).sourceId == MediaId.LOCAL

    private fun favoritesSection(favorites: List<MediaContent.Song>) = MediaContent.Section(
        id = MediaId.section(MediaId.LOCAL, "favorites"),
        title = "Favorites",
        subtitle = when (favorites.size) {
            0 -> "No favorites yet"
            1 -> "1 track"
            else -> "${favorites.size} tracks"
        },
        // Show a real cover from the favorites collection instead of an empty tile.
        artworkUri = favorites.firstOrNull()?.artworkUri,
        icon = SectionIcon.FAVORITES,
    )

    private fun playlistsSection() = MediaContent.Section(
        id = MediaId.section(MediaId.LOCAL, "playlists"),
        title = "Playlists",
        subtitle = "Local and Jellyfin collections",
        icon = SectionIcon.PLAYLISTS,
    )

    fun title(): String = when {
        MediaId(parentId).sourceId == "jellyfin" && MediaId(parentId).itemId == "recent" ->
            "Recently Added"

        MediaId(parentId).itemId == "recent" -> "Recently Played"
        MediaId(parentId).itemId == "favorites" -> "Favorites"
        MediaId(parentId).itemId == "playlists" -> "Playlists"
        MediaId(parentId).itemId == "artists" -> "Artists"
        MediaId(parentId).itemId == "albums" -> "Albums"
        MediaId(parentId).itemId == "songs" -> "Songs"
        MediaId(parentId).itemId == "genres" -> "Genres"
        MediaId(parentId).itemId == "home" -> "YouTube"
        else -> MediaId(parentId).type.replaceFirstChar { it.uppercase() }.ifBlank { "Library" }
    }
}
