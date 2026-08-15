package com.ttaweb.podcatch.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ttaweb.podcatch.AppContainer
import com.ttaweb.podcatch.ui.components.MiniPlayer
import com.ttaweb.podcatch.ui.discover.DiscoverScreen
import com.ttaweb.podcatch.ui.downloads.DownloadsScreen
import com.ttaweb.podcatch.ui.home.HomeScreen
import com.ttaweb.podcatch.ui.library.LibraryScreen
import com.ttaweb.podcatch.ui.player.PlayerActions
import com.ttaweb.podcatch.ui.player.PlayerScreen
import com.ttaweb.podcatch.ui.podcast.PodcastDetailScreen
import com.ttaweb.podcatch.ui.queue.QueueScreen
import com.ttaweb.podcatch.ui.settings.SettingsScreen

private object Routes {
    const val HOME = "home"
    const val LIBRARY = "library"
    const val DISCOVER = "discover"
    const val QUEUE = "queue"
    const val SETTINGS = "settings"
    const val DOWNLOADS = "downloads"
    const val PLAYER = "player"
    const val PODCAST = "podcast/{podcastId}"

    fun podcast(id: Long) = "podcast/$id"
}

private data class TabDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

private val TABS = listOf(
    TabDestination(Routes.HOME, "Home", Icons.Filled.Home),
    TabDestination(Routes.LIBRARY, "Library", Icons.Filled.LibraryMusic),
    TabDestination(Routes.DISCOVER, "Discover", Icons.Filled.Search),
    TabDestination(Routes.QUEUE, "Queue", Icons.Filled.QueueMusic),
)

@Composable
fun PodcatchApp(
    container: AppContainer,
    /** A feed URL handed to us by another app via a share or a podcast:// link. */
    sharedFeedUrl: String? = null,
    onSharedFeedHandled: () -> Unit = {},
    navController: NavHostController = rememberNavController(),
) {
    val player = container.playerController
    val playerState by player.state.collectAsStateWithLifecycle()
    val queue by player.queue.collectAsStateWithLifecycle()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val snackbarHostState = remember { SnackbarHostState() }

    // A feed arriving from outside the app always lands on the Library tab.
    LaunchedEffect(sharedFeedUrl) {
        if (!sharedFeedUrl.isNullOrBlank() && currentRoute != Routes.LIBRARY) {
            navController.navigateToTab(Routes.LIBRARY)
        }
    }

    LaunchedEffect(playerState.errorMessage) {
        playerState.errorMessage?.let {
            snackbarHostState.showSnackbar(it)
            player.dismissError()
        }
    }

    val showChrome = currentRoute in TABS.map { it.route }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            AnimatedVisibility(
                visible = showChrome,
                enter = slideInVertically { it },
                exit = slideOutVertically { it },
            ) {
                Column {
                    AnimatedVisibility(visible = playerState.hasEpisode) {
                        MiniPlayer(
                            state = playerState,
                            onExpand = { navController.navigate(Routes.PLAYER) },
                            onTogglePlayPause = player::togglePlayPause,
                            onSkipNext = player::skipToNext,
                        )
                    }

                    NavigationBar {
                        TABS.forEach { tab ->
                            val selected = backStackEntry?.destination?.hierarchy
                                ?.any { it.route == tab.route } == true

                            NavigationBarItem(
                                selected = selected,
                                onClick = { navController.navigateToTab(tab.route) },
                                icon = {
                                    if (tab.route == Routes.QUEUE && queue.size > 1) {
                                        BadgedBox(badge = { Badge { Text((queue.size - 1).toString()) } }) {
                                            Icon(tab.icon, contentDescription = tab.label)
                                        }
                                    } else {
                                        Icon(tab.icon, contentDescription = tab.label)
                                    }
                                },
                                label = { Text(tab.label) },
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        // Screens draw their own top bars, so only the bottom inset is passed down. On
        // routes without the bottom bar, fall back to the raw system inset.
        val systemBottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val contentPadding = PaddingValues(
            bottom = maxOf(innerPadding.calculateBottomPadding(), systemBottomInset),
        )

        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.fillMaxSize(),
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    playerState = playerState,
                    onOpenPodcast = { navController.navigate(Routes.podcast(it)) },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onOpenDiscover = { navController.navigateToTab(Routes.DISCOVER) },
                    contentPadding = contentPadding,
                )
            }

            composable(Routes.LIBRARY) {
                LibraryScreen(
                    onOpenPodcast = { navController.navigate(Routes.podcast(it)) },
                    onOpenDownloads = { navController.navigate(Routes.DOWNLOADS) },
                    onOpenDiscover = { navController.navigateToTab(Routes.DISCOVER) },
                    contentPadding = contentPadding,
                    initialFeedUrl = sharedFeedUrl,
                    onInitialFeedHandled = onSharedFeedHandled,
                )
            }

            composable(Routes.DISCOVER) {
                DiscoverScreen(
                    onOpenPodcast = { navController.navigate(Routes.podcast(it)) },
                    contentPadding = contentPadding,
                )
            }

            composable(Routes.QUEUE) {
                QueueScreen(
                    queue = queue,
                    isPlaying = playerState.isPlaying,
                    contentPadding = contentPadding,
                    onPlay = player::playFromQueue,
                    onRemove = player::removeFromQueue,
                    onMoveToTop = { index ->
                        val target = if (queue.firstOrNull()?.isCurrent == true) 1 else 0
                        player.moveInQueue(index, target)
                    },
                    onClearQueue = player::clearQueue,
                )
            }

            composable(Routes.PODCAST) { entry ->
                val podcastId = entry.arguments?.getString("podcastId")?.toLongOrNull()
                if (podcastId == null) {
                    LaunchedEffect(Unit) { navController.popBackStack() }
                } else {
                    PodcastDetailScreen(
                        podcastId = podcastId,
                        playerState = playerState,
                        onBack = { navController.popBackStack() },
                        contentPadding = contentPadding,
                    )
                }
            }

            composable(Routes.DOWNLOADS) {
                DownloadsScreen(
                    playerState = playerState,
                    onBack = { navController.popBackStack() },
                    contentPadding = contentPadding,
                )
            }

            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onBack = { navController.popBackStack() },
                    contentPadding = contentPadding,
                )
            }

            composable(Routes.PLAYER) {
                PlayerScreen(
                    state = playerState,
                    skipBackSeconds = container.settingsRepository.skipBackSeconds,
                    skipForwardSeconds = container.settingsRepository.skipForwardSeconds,
                    onCollapse = { navController.popBackStack() },
                    actions = PlayerActions(
                        onTogglePlayPause = player::togglePlayPause,
                        onSeekToFraction = player::seekToFraction,
                        onSkipBack = player::skipBack,
                        onSkipForward = player::skipForward,
                        onSkipNext = player::skipToNext,
                        onSetSpeed = player::setSpeed,
                        onSetSleepTimer = player::setSleepTimer,
                        onOpenQueue = {
                            navController.popBackStack()
                            navController.navigateToTab(Routes.QUEUE)
                        },
                    ),
                )
            }
        }
    }
}

/** Tab switching that keeps one back-stack entry per tab and restores scroll state. */
private fun NavHostController.navigateToTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
