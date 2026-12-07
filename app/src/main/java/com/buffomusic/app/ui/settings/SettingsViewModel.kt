package com.buffomusic.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.buffomusic.core.data.SettingsKeys
import com.buffomusic.core.domain.AuthenticateSourceUseCase
import com.buffomusic.core.domain.CredentialStore
import com.buffomusic.core.domain.Credentials
import com.buffomusic.core.domain.ObserveSourcesUseCase
import com.buffomusic.core.domain.RestoreSessionsUseCase
import com.buffomusic.core.domain.SignOutSourceUseCase
import com.buffomusic.core.model.SourceInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    observeSources: ObserveSourcesUseCase,
    private val authenticate: AuthenticateSourceUseCase,
    private val signOutSource: SignOutSourceUseCase,
    private val restoreSessions: RestoreSessionsUseCase,
    private val credentialStore: CredentialStore,
) : ViewModel() {

    val sources: StateFlow<List<SourceInfo>> = observeSources()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _serverUrl = MutableStateFlow("")
    val serverUrl = _serverUrl.asStateFlow()

    private val _username = MutableStateFlow("")
    val username = _username.asStateFlow()

    private val _password = MutableStateFlow("")
    val password = _password.asStateFlow()

    private val _youtubeServer = MutableStateFlow("")
    val youtubeServer = _youtubeServer.asStateFlow()

    private val _youtubeApiKey = MutableStateFlow("")
    val youtubeApiKey = _youtubeApiKey.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    private val _isConnecting = MutableStateFlow(false)
    val isConnecting = _isConnecting.asStateFlow()

    private val _isConnectingYouTube = MutableStateFlow(false)
    val isConnectingYouTube = _isConnectingYouTube.asStateFlow()

    init {
        viewModelScope.launch {
            restoreSessions()
            _serverUrl.value = credentialStore.get(SettingsKeys.JELLYFIN_SERVER).orEmpty()
            _username.value = credentialStore.get(SettingsKeys.JELLYFIN_USERNAME).orEmpty()
            _youtubeServer.value = credentialStore.get(SettingsKeys.YOUTUBE_SERVER).orEmpty()
            _youtubeApiKey.value = credentialStore.get(SettingsKeys.YOUTUBE_API_KEY).orEmpty()
        }
    }

    fun onServerUrl(value: String) { _serverUrl.value = value }
    fun onUsername(value: String) { _username.value = value }
    fun onPassword(value: String) { _password.value = value }
    fun onYouTubeServer(value: String) { _youtubeServer.value = value }
    fun onYouTubeApiKey(value: String) { _youtubeApiKey.value = value }
    fun consumeMessage() { _message.value = null }

    fun connectJellyfin() {
        if (_isConnecting.value) return
        viewModelScope.launch {
            _isConnecting.value = true
            val result = authenticate(
                "jellyfin",
                Credentials.Jellyfin(serverUrl.value.trim(), username.value.trim(), password.value),
            )
            result.fold(
                onSuccess = {
                    credentialStore.put(SettingsKeys.JELLYFIN_USERNAME, username.value.trim())
                    _password.value = ""
                    _message.value = "Connected to Jellyfin"
                },
                onFailure = { _message.value = it.message ?: "Could not connect to Jellyfin" },
            )
            _isConnecting.value = false
        }
    }

    /** Validates the server/API key through /health and stores them for the YouTube source. */
    fun connectYouTube() {
        if (_isConnectingYouTube.value) return
        viewModelScope.launch {
            _isConnectingYouTube.value = true
            val result = authenticate(
                "youtube",
                Credentials.YouTube(
                    serverUrl = youtubeServer.value.trim(),
                    apiKey = youtubeApiKey.value.trim(),
                ),
            )
            result.fold(
                onSuccess = {
                    _message.value = "Connected to the BuffoMusic server"
                },
                onFailure = {
                    _message.value = it.message ?: "Could not reach the BuffoMusic server"
                },
            )
            _isConnectingYouTube.value = false
        }
    }

    fun signOut(sourceId: String) {
        viewModelScope.launch {
            signOutSource(sourceId)
            if (sourceId == "youtube") {
                _youtubeServer.value = ""
                _youtubeApiKey.value = ""
            }
            _message.value = "Signed out"
        }
    }
}
