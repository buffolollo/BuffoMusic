package com.buffomusic.app.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.buffomusic.app.ui.components.SectionHeader
import com.buffomusic.app.ui.theme.BuffoTheme
import com.buffomusic.app.ui.theme.BuffoType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val sources by viewModel.sources.collectAsStateWithLifecycle()
    val server by viewModel.serverUrl.collectAsStateWithLifecycle()
    val username by viewModel.username.collectAsStateWithLifecycle()
    val password by viewModel.password.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val isConnecting by viewModel.isConnecting.collectAsStateWithLifecycle()
    val youtubeServer by viewModel.youtubeServer.collectAsStateWithLifecycle()
    val youtubeApiKey by viewModel.youtubeApiKey.collectAsStateWithLifecycle()
    val isConnectingYouTube by viewModel.isConnectingYouTube.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    if (message != null) {
        androidx.compose.runtime.LaunchedEffect(message) {
            snackbarHostState.showSnackbar(message!!)
            viewModel.consumeMessage()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Settings", style = BuffoType.Editorial) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 24.dp),
        ) {
            SnackbarHost(snackbarHostState)
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    top = 0.dp,
                    bottom = 24.dp,
                ),
            ) {
            item(key = "jellyfin") {
                SectionHeader("Jellyfin", "Connect to your self-hosted server")
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        OutlinedTextField(
                            value = server,
                            onValueChange = viewModel::onServerUrl,
                            label = { Text("Server URL") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = username,
                            onValueChange = viewModel::onUsername,
                            label = { Text("Username") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = password,
                            onValueChange = viewModel::onPassword,
                            label = { Text("Password") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Button(
                                onClick = viewModel::connectJellyfin,
                                enabled = server.isNotBlank() && username.isNotBlank() &&
                                    password.isNotBlank() && !isConnecting,
                            ) {
                                if (isConnecting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.height(18.dp).padding(end = 8.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                }
                                Text(if (isConnecting) "Connecting…" else "Connect")
                            }
                            Spacer(Modifier.width(12.dp))
                            val jellyfin = sources.firstOrNull { it.id == "jellyfin" }
                            when {
                                jellyfin?.signedIn == true -> TextButton(
                                    onClick = { viewModel.signOut("jellyfin") },
                                ) { Text("Sign out") }

                                jellyfin != null -> ConnectionStatus(false)
                            }
                        }
                    }
                }
            }

            item(key = "youtube") {
                SectionHeader("YouTube", "Streaming server")
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "YouTube search and audio are handled by your BuffoMusicAPI server. " +
                                "No yt-dlp or ffmpeg runs on this device.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = youtubeServer,
                            onValueChange = viewModel::onYouTubeServer,
                            label = { Text("Server URL") },
                            placeholder = { Text("http://192.168.1.10:2347") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = youtubeApiKey,
                            onValueChange = viewModel::onYouTubeApiKey,
                            label = { Text("API key") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Button(
                                onClick = viewModel::connectYouTube,
                                enabled = youtubeServer.isNotBlank() &&
                                    youtubeApiKey.isNotBlank() && !isConnectingYouTube,
                            ) {
                                if (isConnectingYouTube) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.height(18.dp).padding(end = 8.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                }
                                Text(if (isConnectingYouTube) "Connecting…" else "Connect")
                            }
                            Spacer(Modifier.width(12.dp))
                            val youtube = sources.firstOrNull { it.id == "youtube" }
                            when {
                                youtube?.signedIn == true -> TextButton(
                                    onClick = { viewModel.signOut("youtube") },
                                ) { Text("Sign out") }

                                youtube != null -> ConnectionStatus(false)
                            }
                        }
                    }
                }
            }

            item(key = "auto") {
                SectionHeader("Android Auto", "Designed for the road")
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Surface(
                                shape = androidx.compose.foundation.shape.CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(44.dp),
                            ) {
                                Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
                                    Icon(
                                        Icons.Default.Mic,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("Voice search", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Say “Hey Google, play …” while driving",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "You can also browse and tap from the car screen. Typed search is for when you are parked.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
}

/** Small status chip using the app's semantic colour tokens, not raw accent everywhere. */
@Composable
private fun ConnectionStatus(connected: Boolean) {
    val colour = if (connected) BuffoTheme.colors.success else MaterialTheme.colorScheme.error
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Icon(
            imageVector = if (connected) Icons.Filled.CheckCircle else Icons.Filled.Warning,
            contentDescription = null,
            tint = colour,
            modifier = Modifier.height(18.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = if (connected) "Connected" else "Not connected",
            style = BuffoType.Eyebrow,
            color = colour,
        )
    }
}
