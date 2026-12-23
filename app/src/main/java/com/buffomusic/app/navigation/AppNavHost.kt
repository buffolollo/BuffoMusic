package com.buffomusic.app.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.buffomusic.app.ui.components.BrandMark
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
import com.buffomusic.app.ui.theme.BuffoTheme
import com.buffomusic.app.ui.theme.BuffoType
import com.buffomusic.app.ui.theme.DockShape
import com.buffomusic.app.ui.theme.PillShape
import com.buffomusic.core.model.MediaContent
import com.buffomusic.core.model.MediaId

private data class Destination(
    val label: String,
    val icon: ImageVector,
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
                BuffoRail(
                    destinations = destinations,
                    isSelected = ::isSelected,
                    onSelect = { navigate(it.route) },
                )
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (showChrome) {
                        if (compact) {
                            Column {
                                MiniPlayer(
                                    snapshot = snapshot,
                                    controller = controller,
                                    onExpand = { navigate(PlayerRoute) },
                                    progress = progress,
                                )
                                BuffoDock(
                                    destinations = destinations,
                                    isSelected = ::isSelected,
                                    onSelect = { navigate(it.route) },
                                )
                            }
                        } else {
                            MiniPlayer(
                                snapshot = snapshot,
                                controller = controller,
                                onExpand = { navigate(PlayerRoute) },
                                progress = progress,
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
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

@Composable
private fun BuffoDock(
    destinations: List<Destination>,
    isSelected: (Destination) -> Boolean,
    onSelect: (Destination) -> Unit,
) {
    val edge = BuffoTheme.colors.tileEdge
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(DockShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(1.dp, edge, DockShape)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            destinations.forEach { destination ->
                DockItem(
                    destination = destination,
                    selected = isSelected(destination),
                    onClick = { onSelect(destination) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun DockItem(
    destination: Destination,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = BuffoMotion.fastSpatial(),
        label = "dockItemScale",
    )
    val container by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer
        else Color.Transparent,
        animationSpec = BuffoMotion.effects(),
        label = "dockContainer",
    )
    val content by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
        else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = BuffoMotion.effects(),
        label = "dockContent",
    )
    Column(
        modifier = modifier
            .scale(scale)
            .clip(PillShape)
            .background(container)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = destination.icon,
            contentDescription = destination.label,
            tint = content,
            modifier = Modifier.size(if (selected) 24.dp else 22.dp),
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = destination.label,
            style = BuffoType.Eyebrow,
            color = content,
            maxLines = 1,
        )
    }
}

@Composable
private fun BuffoRail(
    destinations: List<Destination>,
    isSelected: (Destination) -> Boolean,
    onSelect: (Destination) -> Unit,
) {
    val edge = BuffoTheme.colors.tileEdge
    Column(
        modifier = Modifier
            .width(94.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, edge.copy(alpha = 0.4f))
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 10.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BrandMark(size = 46.dp, contentDescription = "BuffoMusic")
        Spacer(Modifier.height(24.dp))
        destinations.forEach { destination ->
            RailItem(
                destination = destination,
                selected = isSelected(destination),
                onClick = { onSelect(destination) },
            )
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun RailItem(
    destination: Destination,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = BuffoMotion.fastSpatial(),
        label = "railItemScale",
    )
    val container by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer
        else Color.Transparent,
        animationSpec = BuffoMotion.effects(),
        label = "railContainer",
    )
    val content by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
        else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = BuffoMotion.effects(),
        label = "railContent",
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(RoundedCornerShape(22.dp))
            .background(container)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = destination.icon,
            contentDescription = destination.label,
            tint = content,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = destination.label,
            style = BuffoType.Eyebrow,
            color = content,
            maxLines = 1,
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
private fun ScreenSurface(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        content()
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
        modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        enterTransition = {
            slideInHorizontally(BuffoMotion.navigationSpatial()) { it }
        },
        exitTransition = {
            slideOutHorizontally(BuffoMotion.navigationSpatial()) { -it / 4 }
        },
        popEnterTransition = {
            slideInHorizontally(BuffoMotion.navigationSpatial()) { -it / 4 }
        },
        popExitTransition = {
            slideOutHorizontally(BuffoMotion.navigationSpatial()) { it }
        },
    ) {
        composable<HomeRoute> {
            ScreenSurface {
                HomeScreen(
                    onSearch = { navController.navigate(SearchRoute) },
                    onSettings = { navController.navigate(SettingsRoute) },
                    onOpenSection = { navController.navigate(LibraryRoute(it)) },
                    onPlay = onPlay,
                )
            }
        }

        composable<SearchRoute> {
            ScreenSurface {
                SearchScreen(
                    onPlay = onPlay,
                    onOpen = { openMedia(navController, it) },
                    onAddToQueue = onAddToQueue,
                    onAddToPlaylist = onAddToPlaylist,
                )
            }
        }

        composable<LibraryRoute> {
            ScreenSurface {
                LibraryScreen(
                    onBack = { navController.navigateUp() },
                    onOpen = { openMedia(navController, it) },
                    onPlay = onPlay,
                    onAddToQueue = onAddToQueue,
                    onAddToPlaylist = onAddToPlaylist,
                )
            }
        }

        composable<PlaylistRoute> {
            ScreenSurface {
                PlaylistDetailScreen(
                    onBack = { navController.navigateUp() },
                    onPlay = onPlay,
                    onAddToQueue = onAddToQueue,
                    onAddToPlaylist = onAddToPlaylist,
                )
            }
        }

        composable<SettingsRoute> {
            ScreenSurface {
                SettingsScreen(onBack = { navController.navigateUp() })
            }
        }

        composable<PlayerRoute>(
            enterTransition = {
                slideInVertically(BuffoMotion.navigationSpatial()) { it }
            },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { EnterTransition.None },
            popExitTransition = {
                slideOutVertically(BuffoMotion.navigationSpatial()) { it }
            },
        ) {
            ScreenSurface {
                PlayerScreen(
                    onBack = { navController.navigateUp() },
                    onAddToPlaylist = onAddToPlaylist,
                )
            }
        }
    }
}
