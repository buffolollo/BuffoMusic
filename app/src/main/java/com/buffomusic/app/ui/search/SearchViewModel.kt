package com.buffomusic.app.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.buffomusic.core.domain.ObserveFavoritesUseCase
import com.buffomusic.core.domain.SearchMusicUseCase
import com.buffomusic.core.domain.ToggleFavoriteUseCase
import com.buffomusic.core.model.MediaContent
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

@OptIn(kotlinx.coroutines.FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val search: SearchMusicUseCase,
    observeFavorites: ObserveFavoritesUseCase,
    private val toggleFavoriteSong: ToggleFavoriteUseCase,
) : ViewModel() {

    sealed interface UiState {
        data object Idle : UiState
        data object Loading : UiState
        data class Success(val results: List<MediaContent>) : UiState
        data object Empty : UiState
        data class Error(val message: String) : UiState
    }

    private val _query = MutableStateFlow("")
    val query = _query.asStateFlow()

    private val _recentQueries = MutableStateFlow<List<String>>(emptyList())
    val recentQueries = _recentQueries.asStateFlow()

    private val _uiState = MutableStateFlow<UiState>(UiState.Idle)
    val uiState = _uiState.asStateFlow()

    val favoriteIds: StateFlow<Set<String>> = observeFavorites()
        .map { songs -> songs.mapTo(mutableSetOf()) { it.id.raw } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    fun toggleFavorite(song: MediaContent.Song) {
        viewModelScope.launch { toggleFavoriteSong(song) }
    }

    /** The query the current state belongs to; prevents duplicate debounce + IME fires. */
    private var currentKey: String? = null
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            _query
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinctUntilChanged()
                .debounce(350)
                .collect { requestSearch(it) }
        }
    }

    fun onQueryChange(value: String) {
        _query.value = value
        if (value.isBlank()) {
            searchJob?.cancel()
            currentKey = null
            _uiState.value = UiState.Idle
        }
    }

    fun onSearch(value: String) {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return
        _query.value = trimmed
        _recentQueries.value = (listOf(trimmed) + _recentQueries.value.filterNot { it == trimmed }).take(6)
        // Explicit submit / retry always runs, even for the same text.
        requestSearch(trimmed, force = true)
    }

    private fun requestSearch(text: String, force: Boolean = false) {
        val key = text.trim().lowercase(Locale.ROOT)
        if (!force && key == currentKey &&
            (_uiState.value !is UiState.Idle || searchJob?.isActive == true)
        ) {
            return
        }
        searchJob?.cancel()
        currentKey = key
        searchJob = viewModelScope.launch { runSearch(text) }
    }

    private suspend fun runSearch(text: String) {
        _uiState.value = UiState.Loading
        val outcome = search(text)
        val results = outcome.getOrNull()
        _uiState.value = when {
            results == null -> UiState.Error(
                outcome.exceptionOrNull()?.message ?: "Search failed. Check your connection and try again.",
            )
            results.isEmpty() -> UiState.Empty
            else -> UiState.Success(results)
        }
    }
}