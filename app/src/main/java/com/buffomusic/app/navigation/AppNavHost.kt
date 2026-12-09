package com.buffomusic.app.navigation

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.buffomusic.app.ui.components.MiniPlayer
import com.buffomusic.app.ui.home.HomeScreen
import com.buffomusic.app.ui.library.LibraryScreen
import com.buffomusic.app.ui.player.PlayerScreen
import com.buffomusic.app.ui.player.PlayerViewModel
import com.buffomusic.app.ui.playlists.AddToPlaylistDialog
import com.buffomusic.app.ui.playlists.PlaylistDetailScreen
import com.buffomusic.app.ui.playlists.PlaylistsViewModel
import com.buffomusic.app.ui.search.SearchScreen
import com.buffomusic.app.ui.settings.SettingsScreen
import com.buffomusic.app.ui.theme.BuffoMotion
import com.buffomusic.core.model.MediaContent
import com.buffomusic.core.model.MediaId

private data class Destination(
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val route: Any,
)

@UnstableApi
@Composable
fun AppNavHost() {
    val navController = rememberNavController()
    val playerViewModel: PlayerViewModel = viewModel()
    val playlistsViewModel: PlaylistsViewModel = viewModel()
    var pendingPlaylistSong by remember { mutableStateOf<MediaContent.Song?>(null) }

    val snapshot by playerViewModel.snapshot.collectAsStateWithLifecycle()
    val progress by playerViewModel.progress.collectAsStateWithLifecycle()
    val controller by playerViewModel.controller.collectAsStateWithLifecycle()
    val backStack by navController.currentBackStackEntryAsState()
    val showChrome = backStack?.destination?.route?.contains("PlayerRoute") != true

    fun isSelected(destination: Destination): Boolean {
        val current = backStack?.destination?.route ?: return false
        val name = destination.route::class.qualifiedName ?: return false
        // Type-safe routes with arguments may appear as "<class>/{arg}" or
        // "<class>?arg=...", so compare the stable class-name prefix.
        return current.startsWith(name)
    }

    val destinations = listOf(
        Destination("Home", Icons.Default.Home, HomeRoute),
        Destination("Search", Icons.Default.Search, SearchRoute),
        Destination("Library", Icons.Default.LibraryMusic, LibraryRoute(MediaId.ROOT)),
        Destination("Settings", Icons.Default.Settings, SettingsRoute),
    )

    fun navigate(route: Any) {
        navController.navigate(route) {
            launchSingleTop = true
            restoreState = true
        }
    }

    fun playAndOpen(song: MediaContent.Song, queue: List<MediaContent.Song>) {
        playerViewModel.play(song, queue)
        navigate(PlayerRoute)
    }

    fun addToQueue(song: MediaContent.Song) {
        playerViewModel.addToQueue(song)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val compact = maxWidth < 600.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (!compact && showChrome) {
                NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    destinations.forEach { destination ->
                        NavigationRailItem(
                            selected = isSelected(destination),
                            onClick = { navigate(destination.route) },
                            icon = { Icon(destination.icon, contentDescription = null) },
                            label = { Text(destination.label) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                // Each screen draws its own TopAppBar, and the bottom bar handles its
                // own insets. Letting this Scaffold consume the status bar as well
                // padded every page twice, leaving a large empty band above the title.
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (compact && showChrome) {
                        Column {
                            MiniPlayer(
                                snapshot = snapshot,
                                controller = controller,
                                onExpand = { navigate(PlayerRoute) },
                                progress = progress,
                            )
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                tonalElevation = 0.dp,
                            ) {
                                destinations.forEach { destination ->
                                    NavigationBarItem(
                                        selected = isSelected(destination),
                                        onClick = { navigate(destination.route) },
                                        icon = { Icon(destination.icon, contentDescription = null) },
                                        label = { Text(destination.label) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                },
            ) { padding ->
                AppNavContent(
                    navController = navController,
                    padding = padding,
                    onPlay = ::playAndOpen,
                    onAddToQueue = ::addToQueue,
                    onAddToPlaylist = { pendingPlaylistSong = it },
                )
            }
        }
    }

    pendingPlaylistSong?.let { song ->
        AddToPlaylistDialog(
            song = song,
            viewModel = playlistsViewModel,
            onDismiss = { pendingPlaylistSong = null },
        )
    }
}

private fun openMedia(navController: NavHostController, rawId: String) {
    val id = MediaId(rawId)
    if (id.sourceId == MediaId.LOCAL && id.type.lowercase() == "playlist") {
        navController.navigate(PlaylistRoute(rawId))
    } else {
        navController.navigate(LibraryRoute(rawId))
    }
}

@Composable
private fun AppNavContent(
    navController: NavHostController,
    padding: androidx.compose.foundation.layout.PaddingValues,
    onPlay: (MediaContent.Song, List<MediaContent.Song>) -> Unit,
    onAddToQueue: (MediaContent.Song) -> Unit,
    onAddToPlaylist: (MediaContent.Song) -> Unit,
) {
    NavHost(
        navController = navController,
        startDestination = HomeRoute,
        modifier = Modifier.padding(padding),
        // Fast, matched crossfade. The stock Navigation-Compose transition is long
        // enough for the outgoing page to stay on top and swallow the next tap;
        // removing the exit entirely leaves a ghost frame instead. ~120 ms is short
        // enough to feel instant and still removes the old page cleanly.
        enterTransition = { fadeIn(animationSpec = BuffoMotion.navigation()) },
        exitTransition = { fadeOut(animationSpec = BuffoMotion.navigation()) },
        popEnterTransition = { fadeIn(animationSpec = BuffoMotion.navigation()) },
        popExitTransition = { fadeOut(animationSpec = BuffoMotion.navigation()) },
    ) {
        composable<HomeRoute> {
            HomeScreen(
                onSearch = { navController.navigate(SearchRoute) },
                onSettings = { navController.navigate(SettingsRoute) },
                onOpenSection = { navController.navigate(LibraryRoute(it)) },
                onPlay = { song -> onPlay(song, listOf(song)) },
            )
        }

        composable<SearchRoute> {
            SearchScreen(
                onPlay = onPlay,
                onOpen = { openMedia(navController, it) },
                onAddToQueue = onAddToQueue,
                onAddToPlaylist = onAddToPlaylist,
            )
        }

        composable<LibraryRoute> {
            LibraryScreen(
                onBack = { navController.navigateUp() },
                onOpen = { openMedia(navController, it) },
                onPlay = onPlay,
                onAddToQueue = onAddToQueue,
                onAddToPlaylist = onAddToPlaylist,
            )
        }

        composable<PlaylistRoute> {
            PlaylistDetailScreen(
                onBack = { navController.navigateUp() },
                onPlay = onPlay,
                onAddToQueue = onAddToQueue,
                onAddToPlaylist = onAddToPlaylist,
            )
        }

        composable<SettingsRoute> {
            SettingsScreen(onBack = { navController.navigateUp() })
        }

        composable<PlayerRoute> {
            PlayerScreen(
                onBack = { navController.navigateUp() },
                onAddToPlaylist = onAddToPlaylist,
            )
        }
    }
}
