package com.buffomusic.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.buffomusic.app.ui.components.BuffoIconButton
import com.buffomusic.app.ui.theme.BuffoTheme
import com.buffomusic.app.ui.theme.BuffoType
import com.buffomusic.app.ui.theme.PanelShape
import com.buffomusic.app.ui.theme.PillShape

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
        LaunchedEffect(message) {
            snackbarHostState.showSnackbar(message!!)
            viewModel.consumeMessage()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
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
                    text = "CONTROL ROOM",
                    style = BuffoType.Eyebrow,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text("Settings", style = BuffoType.Hero)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 24.dp),
        ) {
            SnackbarHost(snackbarHostState)
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
            ) {
                item(key = "jellyfin") {
                    SettingsPanel(
                        eyebrow = "SELF-HOSTED",
                        title = "Jellyfin",
                        subtitle = "Connect to your own music server",
                    ) {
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
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(16.dp))
                        ConnectionControls(
                            isConnecting = isConnecting,
                            onConnect = viewModel::connectJellyfin,
                            enabled = server.isNotBlank() && username.isNotBlank() &&
                                password.isNotBlank() && !isConnecting,
                            signedIn = sources.firstOrNull { it.id == "jellyfin" }?.signedIn == true,
                            hasSource = sources.any { it.id == "jellyfin" },
                            onSignOut = { viewModel.signOut("jellyfin") },
                        )
                    }
                }

                item(key = "youtube") {
                    SettingsPanel(
                        eyebrow = "STREAMING BRIDGE",
                        title = "YouTube",
                        subtitle = "Your BuffoMusicAPI server handles search and audio",
                    ) {
                        Text(
                            "No yt-dlp or ffmpeg runs on this device — search, metadata and audio " +
                                "are delegated to your server.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(16.dp))
                        ConnectionControls(
                            isConnecting = isConnectingYouTube,
                            onConnect = viewModel::connectYouTube,
                            enabled = youtubeServer.isNotBlank() &&
                                youtubeApiKey.isNotBlank() && !isConnectingYouTube,
                            signedIn = sources.firstOrNull { it.id == "youtube" }?.signedIn == true,
                            hasSource = sources.any { it.id == "youtube" },
                            onSignOut = { viewModel.signOut("youtube") },
                        )
                    }
                }

                item(key = "auto") {
                    SettingsPanel(
                        eyebrow = "ON THE ROAD",
                        title = "Android Auto",
                        subtitle = "Designed for the dashboard",
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.secondaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Default.Mic,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(21.dp),
                                )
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
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsPanel(
    eyebrow: String,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    val edge = BuffoTheme.colors.tileEdge
    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 7.dp)) {
        Text(
            text = eyebrow,
            style = BuffoType.Eyebrow,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
        )
        Text(
            text = title,
            style = BuffoType.Editorial,
            modifier = Modifier.padding(start = 4.dp),
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
        )
        Surface(
            shape = PanelShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, edge, PanelShape),
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                content()
            }
        }
    }
}

@Composable
private fun ConnectionControls(
    isConnecting: Boolean,
    onConnect: () -> Unit,
    enabled: Boolean,
    signedIn: Boolean,
    hasSource: Boolean,
    onSignOut: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Button(
            onClick = onConnect,
            enabled = enabled,
            shape = PillShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        ) {
            if (isConnecting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp).padding(end = 6.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
            Text(if (isConnecting) "Connecting…" else "Connect")
        }
        Spacer(Modifier.width(12.dp))
        when {
            signedIn -> TextButton(
                onClick = onSignOut,
                shape = PillShape,
            ) { Text("Sign out") }

            hasSource -> ConnectionStatus(false)
        }
    }
}

/** Small status chip using the app's semantic colour tokens. */
@Composable
private fun ConnectionStatus(connected: Boolean) {
    val colour = if (connected) BuffoTheme.colors.success else MaterialTheme.colorScheme.error
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (connected) Icons.Filled.CheckCircle else Icons.Filled.Warning,
            contentDescription = null,
            tint = colour,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = if (connected) "Connected" else "Not connected",
            style = BuffoType.Eyebrow,
            color = colour,
        )
    }
}
