package com.buffomusic.app.ui.home

import com.buffomusic.core.domain.BrowseLibraryUseCase
import com.buffomusic.core.domain.ObserveFavoritesUseCase
import com.buffomusic.core.domain.ObserveRecentUseCase
import com.buffomusic.core.model.MediaContent
import com.buffomusic.core.model.MediaId
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val browse: BrowseLibraryUseCase,
    observeRecent: ObserveRecentUseCase,
    observeFavorites: ObserveFavoritesUseCase,
) : ViewModel() {

    data class HomeData(
        val sections: List<MediaContent>,
        val recent: List<MediaContent.Song>,
        val favorites: List<MediaContent.Song>,
    )

    sealed interface UiState {
        data object Loading : UiState
        data class Success(val data: HomeData) : UiState
        data class Error(val message: String) : UiState
    }

    private val _uiState = MutableStateFlow<UiState>(UiState.Loading)
    val uiState = _uiState.asStateFlow()

    private val reload = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            reload.flatMapLatest {
                flow {
                    val sections = browse(MediaId(MediaId.ROOT)).getOrDefault(emptyList())
                    combine(observeRecent(), observeFavorites()) { recent, favorites ->
                        HomeData(sections, recent, favorites)
                    }.collect { emit(it) }
                }
            }
                .catch { _uiState.value = UiState.Error(it.message ?: "Could not load your library") }
                .collect { _uiState.value = UiState.Success(it) }
        }
    }

    /** Gives the error state's "Try again" action a real effect. */
    fun retry() {
        _uiState.value = UiState.Loading
        reload.value += 1
    }
}
