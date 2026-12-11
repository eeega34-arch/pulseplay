package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.model.MediaItemEntity
import com.example.data.model.MediaType
import com.example.playback.PlaybackService
import com.example.ui.components.AddMediaBottomSheet
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.components.LiquidGlassPill
import com.example.ui.components.MiniPlayerBar
import com.example.ui.navigation.MusicRoute
import com.example.ui.navigation.PlayerRoute
import com.example.ui.navigation.PlaylistDetailRoute
import com.example.ui.navigation.PlaylistsRoute
import com.example.ui.navigation.SMART_FAVORITES_ID
import com.example.ui.navigation.SMART_RECENT_ID
import com.example.ui.navigation.VideosRoute
import com.example.ui.screens.MusicScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.PlaylistDetailScreen
import com.example.ui.screens.PlaylistsScreen
import com.example.ui.screens.VideosScreen
import com.example.ui.theme.PulsePlayTheme
import com.example.ui.viewmodel.LibraryViewModel

private data class NavTabItem(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val route: Any,
    val testTag: String
)

class MainActivity : ComponentActivity() {

    private var externalMediaUriState by mutableStateOf<Uri?>(null)
    private var openPlayerOnLaunchState by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        parseIntent(intent)

        setContent {
            val viewModel: LibraryViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            PulsePlayTheme(darkTheme = uiState.darkTheme) {
                PulsePlayApp(
                    viewModel = viewModel,
                    externalMediaUri = externalMediaUriState,
                    onConsumedExternalUri = { externalMediaUriState = null },
                    openPlayerRequested = openPlayerOnLaunchState,
                    onConsumedOpenPlayer = { openPlayerOnLaunchState = false }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseIntent(intent)
    }

    private fun parseIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_VIEW && intent.data != null) {
            externalMediaUriState = intent.data
        }
        if (intent.getBooleanExtra(PlaybackService.EXTRA_OPEN_PLAYER, false)) {
            openPlayerOnLaunchState = true
        }
    }
}

@Composable
private fun PulsePlayApp(
    viewModel: LibraryViewModel,
    externalMediaUri: Uri?,
    onConsumedExternalUri: () -> Unit,
    openPlayerRequested: Boolean,
    onConsumedOpenPlayer: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val player by viewModel.player.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val isFullPlayerOpen = currentDestination?.hasRoute<PlayerRoute>() == true

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showAddMediaSheet by remember { mutableStateOf(false) }
    var playlistTargetItem by remember { mutableStateOf<MediaItemEntity?>(null) }
    var notificationPermissionAsked by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationPermissionAsked) {
            notificationPermissionAsked = true
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.playbackController.pauseIfVideo()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val pickVideosLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50)
    ) { uris ->
        viewModel.importPickedVideos(uris)
    }

    val pickDocumentsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        viewModel.importPickedDocuments(uris)
    }

    val linkFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        treeUri?.let { viewModel.linkMediaFolder(it) }
    }

    val launchPickVideos = {
        pickVideosLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
        )
    }

    val launchPickAudio = {
        pickDocumentsLauncher.launch(arrayOf("audio/*", "video/*"))
    }

    val launchLinkFolder = {
        linkFolderLauncher.launch(null)
    }

    LaunchedEffect(uiState.statusBanner) {
        val msg = uiState.statusBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearBanner()
    }

    LaunchedEffect(externalMediaUri) {
        val uri = externalMediaUri ?: return@LaunchedEffect
        ensureNotificationPermission()
        viewModel.handleExternalMediaUri(uri) {
            navController.navigate(PlayerRoute) { launchSingleTop = true }
        }
        onConsumedExternalUri()
    }

    LaunchedEffect(openPlayerRequested) {
        if (openPlayerRequested) {
            viewModel.ensurePlaybackConnected()
            if (playbackState.currentItem != null) {
                navController.navigate(PlayerRoute) { launchSingleTop = true }
            }
            onConsumedOpenPlayer()
        }
    }

    val navTabs = remember {
        listOf(
            NavTabItem("Music", Icons.Filled.MusicNote, Icons.Outlined.MusicNote, MusicRoute, "nav_music"),
            NavTabItem("Videos", Icons.Filled.Videocam, Icons.Outlined.Videocam, VideosRoute, "nav_videos"),
            NavTabItem(
                "Playlists",
                Icons.AutoMirrored.Filled.QueueMusic,
                Icons.AutoMirrored.Outlined.QueueMusic,
                PlaylistsRoute,
                "nav_playlists"
            )
        )
    }

    fun navigateTopTab(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun playAndMaybeOpenVideo(item: MediaItemEntity, queue: List<MediaItemEntity>) {
        ensureNotificationPermission()
        viewModel.playItem(item, queue, resume = item.mediaType == MediaType.VIDEO)
        if (item.mediaType == MediaType.VIDEO) {
            navController.navigate(PlayerRoute) { launchSingleTop = true }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp
        val hasMiniPlayer = playbackState.currentItem != null
        val floatingBottomPadding = when {
            isFullPlayerOpen -> 0.dp
            useRail && hasMiniPlayer -> 90.dp
            useRail -> 16.dp
            hasMiniPlayer -> 156.dp
            else -> 92.dp
        }

        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = if (isFullPlayerOpen) 0.dp else innerPadding.calculateTopPadding())
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (useRail && !isFullPlayerOpen) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.background,
                            modifier = Modifier
                                .fillMaxHeight()
                                .statusBarsPadding()
                                .navigationBarsPadding()
                        ) {
                            navTabs.forEach { tab ->
                                val selected = when (tab.route) {
                                    is MusicRoute -> currentDestination?.hasRoute<MusicRoute>() == true
                                    is VideosRoute -> currentDestination?.hasRoute<VideosRoute>() == true
                                    is PlaylistsRoute -> currentDestination?.hasRoute<PlaylistsRoute>() == true ||
                                        currentDestination?.hasRoute<PlaylistDetailRoute>() == true
                                    else -> false
                                }
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTopTab(tab.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        NavHost(
                            navController = navController,
                            startDestination = MusicRoute,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            composable<MusicRoute> {
                                MusicScreen(
                                    uiState = uiState,
                                    playbackState = playbackState,
                                    bottomContentPadding = floatingBottomPadding,
                                    onToggleSearch = viewModel::setSearchActive,
                                    onSearchQueryChange = viewModel::setSearchQuery,
                                    onSortSelected = viewModel::setSortOrder,
                                    onToggleTheme = viewModel::toggleDarkTheme,
                                    onToggleFavoritesOnly = viewModel::toggleMusicFavoritesOnly,
                                    onOpenAddMedia = { showAddMediaSheet = true },
                                    onPickVideos = launchPickVideos,
                                    onPickAudioFiles = launchPickAudio,
                                    onLinkFolder = launchLinkFolder,
                                    onRescanFolders = viewModel::rescanLinkedFolders,
                                    onPlayTrack = { track, list ->
                                        playAndMaybeOpenVideo(track, list)
                                    },
                                    onPlayAll = { list, shuffle ->
                                        ensureNotificationPermission()
                                        viewModel.playAll(list, shuffle)
                                    },
                                    onToggleFavorite = viewModel::toggleFavorite,
                                    onPlayNext = viewModel.playbackController::playNextInQueue,
                                    onAddToQueue = viewModel.playbackController::addToQueue,
                                    onRequestAddToPlaylist = { playlistTargetItem = it },
                                    onRemoveTrack = viewModel::deleteMediaItem
                                )
                            }

                            composable<VideosRoute> {
                                VideosScreen(
                                    uiState = uiState,
                                    playbackState = playbackState,
                                    bottomContentPadding = floatingBottomPadding,
                                    onToggleSearch = viewModel::setSearchActive,
                                    onSearchQueryChange = viewModel::setSearchQuery,
                                    onSortSelected = viewModel::setSortOrder,
                                    onToggleTheme = viewModel::toggleDarkTheme,
                                    onToggleFavoritesOnly = viewModel::toggleVideoFavoritesOnly,
                                    onOpenAddMedia = { showAddMediaSheet = true },
                                    onPickVideos = launchPickVideos,
                                    onPickAudioFiles = launchPickAudio,
                                    onLinkFolder = launchLinkFolder,
                                    onPlayVideo = { video, list ->
                                        playAndMaybeOpenVideo(video, list)
                                    },
                                    onPlayAll = { list ->
                                        ensureNotificationPermission()
                                        if (list.isNotEmpty()) {
                                            playAndMaybeOpenVideo(list.first(), list)
                                        }
                                    },
                                    onToggleFavorite = viewModel::toggleFavorite,
                                    onAddToQueue = viewModel.playbackController::addToQueue,
                                    onRequestAddToPlaylist = { playlistTargetItem = it },
                                    onRemoveVideo = viewModel::deleteMediaItem
                                )
                            }

                            composable<PlaylistsRoute> {
                                PlaylistsScreen(
                                    uiState = uiState,
                                    bottomContentPadding = floatingBottomPadding,
                                    onOpenPlaylist = { id, title ->
                                        navController.navigate(PlaylistDetailRoute(id, title))
                                    },
                                    onCreatePlaylist = { name -> viewModel.createPlaylist(name) },
                                    onRenamePlaylist = viewModel::renamePlaylist,
                                    onDeletePlaylist = viewModel::deletePlaylist
                                )
                            }

                            composable<PlaylistDetailRoute> { entry ->
                                val route: PlaylistDetailRoute = entry.toRoute()
                                val items by remember(route.playlistId) {
                                    viewModel.observePlaylistItems(route.playlistId)
                                }.collectAsStateWithLifecycle(initialValue = emptyList())

                                PlaylistDetailScreen(
                                    playlistId = route.playlistId,
                                    title = route.title,
                                    items = items,
                                    playbackState = playbackState,
                                    bottomContentPadding = floatingBottomPadding,
                                    onBack = { navController.popBackStack() },
                                    onPlayItem = { item, list ->
                                        playAndMaybeOpenVideo(item, list)
                                    },
                                    onPlayAll = { list, shuffle ->
                                        ensureNotificationPermission()
                                        viewModel.playAll(list, shuffle)
                                        if (list.firstOrNull()?.mediaType == MediaType.VIDEO) {
                                            navController.navigate(PlayerRoute) { launchSingleTop = true }
                                        }
                                    },
                                    onToggleFavorite = viewModel::toggleFavorite,
                                    onPlayNext = viewModel.playbackController::playNextInQueue,
                                    onAddToQueue = viewModel.playbackController::addToQueue,
                                    onRequestAddToPlaylist = { playlistTargetItem = it },
                                    onRemoveItem = { item ->
                                        if (route.playlistId == SMART_FAVORITES_ID ||
                                            route.playlistId == SMART_RECENT_ID
                                        ) {
                                            viewModel.deleteMediaItem(item)
                                        } else {
                                            viewModel.removeTrackFromPlaylist(route.playlistId, item.id)
                                        }
                                    }
                                )
                            }

                            composable<PlayerRoute> {
                                PlayerScreen(
                                    player = player,
                                    playbackState = playbackState,
                                    onBack = { navController.popBackStack() },
                                    onTogglePlayPause = viewModel.playbackController::togglePlayPause,
                                    onSeekTo = viewModel.playbackController::seekTo,
                                    onSeekBy = viewModel.playbackController::seekBy,
                                    onSkipNext = viewModel.playbackController::skipNext,
                                    onSkipPrevious = viewModel.playbackController::skipPrevious,
                                    onToggleShuffle = viewModel.playbackController::toggleShuffle,
                                    onCycleRepeat = viewModel.playbackController::cycleRepeatMode,
                                    onSetSpeed = viewModel.playbackController::setPlaybackSpeed,
                                    onStartSleepTimer = viewModel.playbackController::startSleepTimer,
                                    onCancelSleepTimer = viewModel.playbackController::cancelSleepTimer,
                                    onToggleFavorite = viewModel::toggleFavorite,
                                    onRequestAddToPlaylist = { playlistTargetItem = it },
                                    onSkipToQueueIndex = viewModel.playbackController::skipToQueueIndex,
                                    onRemoveFromQueue = viewModel.playbackController::removeFromQueue
                                )
                            }
                        }
                    }
                }

                // Floating Apple Music Liquid Glass Dock
                if (!isFullPlayerOpen) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .widthIn(max = 520.dp)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (playbackState.currentItem != null) {
                            MiniPlayerBar(
                                playbackState = playbackState,
                                onOpenPlayer = {
                                    navController.navigate(PlayerRoute) { launchSingleTop = true }
                                },
                                onTogglePlayPause = { viewModel.playbackController.togglePlayPause() },
                                onSkipNext = { viewModel.playbackController.skipNext() }
                            )
                        }

                        if (!useRail) {
                            LiquidGlassTabBar(
                                tabs = navTabs,
                                isSelected = { tab ->
                                    when (tab.route) {
                                        is MusicRoute -> currentDestination?.hasRoute<MusicRoute>() == true
                                        is VideosRoute -> currentDestination?.hasRoute<VideosRoute>() == true
                                        is PlaylistsRoute -> currentDestination?.hasRoute<PlaylistsRoute>() == true ||
                                            currentDestination?.hasRoute<PlaylistDetailRoute>() == true
                                        else -> false
                                    }
                                },
                                onSelectTab = { navigateTopTab(it.route) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddMediaSheet) {
        AddMediaBottomSheet(
            linkedFolders = uiState.linkedFolders,
            onDismiss = { showAddMediaSheet = false },
            onPickVideos = launchPickVideos,
            onPickAudioFiles = launchPickAudio,
            onLinkFolder = launchLinkFolder,
            onRescanFolders = viewModel::rescanLinkedFolders,
            onUnlinkFolder = viewModel::unlinkFolder
        )
    }

    playlistTargetItem?.let { target ->
        AddToPlaylistDialog(
            playlists = uiState.playlists,
            onDismiss = { playlistTargetItem = null },
            onSelectPlaylist = { playlistId ->
                viewModel.addTrackToPlaylist(playlistId, target.id)
            },
            onCreateNewPlaylist = { name ->
                viewModel.createPlaylist(name, initialMediaId = target.id)
            }
        )
    }
}

@Composable
private fun LiquidGlassTabBar(
    tabs: List<NavTabItem>,
    isSelected: (NavTabItem) -> Boolean,
    onSelectTab: (NavTabItem) -> Unit,
    modifier: Modifier = Modifier
) {
    LiquidGlassPill(
        shape = CircleShape,
        elevation = 16.dp,
        modifier = modifier
            .fillMaxWidth()
            .height(62.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { tab ->
                val selected = isSelected(tab)
                val activeHighlight = if (selected) {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.11f)
                } else {
                    Color.Transparent
                }
                val contentTint = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(activeHighlight)
                        .clickable { onSelectTab(tab) }
                        .testTag(tab.testTag),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = tab.label,
                        tint = contentTint,
                        modifier = Modifier.size(21.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = contentTint
                    )
                }
            }
        }
    }
}
