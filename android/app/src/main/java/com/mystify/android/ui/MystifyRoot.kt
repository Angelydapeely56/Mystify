package com.mystify.android.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mystify.android.domain.model.AuthState
import com.mystify.android.domain.model.PlaylistCustomization
import com.mystify.android.domain.model.ShelfItem
import com.mystify.android.domain.model.Track
import com.mystify.android.ui.components.MainTab
import com.mystify.android.ui.components.MiniPlayerBar
import com.mystify.android.ui.components.MystifyBackdrop
import com.mystify.android.ui.components.MystifyBottomBar
import com.mystify.android.ui.components.PipMiniPlayer
import com.mystify.android.ui.screens.AlbumDetailScreen
import com.mystify.android.ui.screens.ArtistDetailScreen
import com.mystify.android.ui.screens.DevicesScreen
import com.mystify.android.ui.screens.HomeScreen
import com.mystify.android.ui.screens.LibraryScreen
import com.mystify.android.ui.screens.LikedSongsScreen
import com.mystify.android.ui.screens.LocalAudioScreen
import com.mystify.android.ui.screens.LoginScreen
import com.mystify.android.ui.screens.LyricsScreen
import com.mystify.android.ui.screens.NowPlayingScreen
import com.mystify.android.ui.screens.PlaylistDetailScreen
import com.mystify.android.ui.screens.ProfileScreen
import com.mystify.android.ui.screens.QueueScreen
import com.mystify.android.ui.screens.SearchScreen
import com.mystify.android.ui.screens.SettingsScreen
import com.mystify.android.ui.state.MystifyViewModel
import com.mystify.android.ui.theme.LocalMystifyColors
import com.mystify.android.ui.theme.MystifyTheme

private val SPOTIFY_ID_PATTERN = Regex("^[A-Za-z0-9]{1,64}$")
private val CHROME_ROUTES = setOf(
    MainTab.HOME.route,
    MainTab.SEARCH.route,
    MainTab.LIBRARY.route,
    MainTab.LOCAL.route,
    "liked",
    "playlist/{id}",
    "album/{id}",
    "artist/{id}"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MystifyRoot(
    viewModel: MystifyViewModel,
    isInPipMode: Boolean = false,
    onEnterPip: () -> Unit = {}
) {
    val context = LocalContext.current
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.pendingAuthorizeUrl) {
        val url = state.pendingAuthorizeUrl ?: return@LaunchedEffect
        val parsed = Uri.parse(url)
        val allowedHost = parsed.scheme == "https" &&
            (parsed.host == "accounts.spotify.com" || parsed.host == "spotify.com")
        if (allowedHost) {
            runCatching {
                CustomTabsIntent.Builder().build().launchUrl(context, parsed)
            }
        }
        viewModel.consumeAuthorizeUrl()
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    MystifyTheme(settings = settings) {
        if (isInPipMode) {
            PipMiniPlayer(playback = state.playback)
            return@MystifyTheme
        }
        val showMainApp = authState is AuthState.SignedIn || state.offlineGuestMode
        Box(modifier = Modifier.fillMaxSize()) {
            if (!showMainApp) {
                LoginScreen(
                    authState = authState,
                    selectedSkin = settings.skin,
                    configuredClientId = state.configuredClientId,
                    devicePrompt = state.devicePrompt,
                    onSelectSkin = { skin -> viewModel.updateSettings { it.copy(skin = skin) } },
                    onSaveClientId = viewModel::saveClientId,
                    onSignInPkce = viewModel::beginPkceLogin,
                    onContinueOfflineLocal = viewModel::enterOfflineGuestMode
                )
            } else {
                val navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = backStackEntry?.destination?.route
                val profile = (authState as? AuthState.SignedIn)?.profile

                var showNowPlaying by remember { mutableStateOf(false) }
                var trackMenuTarget by remember { mutableStateOf<Pair<Track, String?>?>(null) }
                var playlistPickerTrack by remember { mutableStateOf<Track?>(null) }

                val showChrome = currentRoute in CHROME_ROUTES

                val openShelfItem: (ShelfItem) -> Unit = remember(navController, viewModel) {
                    { item ->
                        when (item) {
                            is ShelfItem.PlaylistItem -> navController.navigate("playlist/${item.playlist.id}")
                            is ShelfItem.AlbumItem -> navController.navigate("album/${item.album.id}")
                            is ShelfItem.ArtistItem -> navController.navigate("artist/${item.artist.id}")
                            is ShelfItem.TrackItem -> viewModel.playTrack(item.track)
                        }
                    }
                }

                LaunchedEffect(state.pendingSpotifyDeepLink, authState) {
                    val uri = state.pendingSpotifyDeepLink ?: return@LaunchedEffect
                    if (authState !is AuthState.SignedIn) return@LaunchedEffect
                    val parts = uri.removePrefix("spotify:").split(":")
                    if (parts.size >= 2) {
                        val kind = if (parts.size >= 4 && parts[0] == "user" && parts[2] == "playlist") {
                            "playlist"
                        } else {
                            parts[0]
                        }
                        val id = if (parts.size >= 4 && parts[0] == "user" && parts[2] == "playlist") {
                            parts[3]
                        } else {
                            parts[1]
                        }
                        if (SPOTIFY_ID_PATTERN.matches(id)) {
                            when (kind) {
                                "playlist" -> navController.navigate("playlist/$id")
                                "album" -> navController.navigate("album/$id")
                                "artist" -> navController.navigate("artist/$id")
                                "track" -> viewModel.playRemote(uris = listOf("spotify:track:$id"))
                            }
                        }
                    }
                    viewModel.consumeSpotifyDeepLink()
                }

                MystifyBackdrop {
                    NavHost(
                        navController = navController,
                        startDestination = if (state.offlineGuestMode) MainTab.LOCAL.route else MainTab.HOME.route,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        composable(MainTab.HOME.route) {
                            HomeScreen(
                                profile = profile,
                                shelves = state.homeShelves,
                                newReleases = state.newReleases,
                                isLoading = state.homeLoading,
                                error = state.homeError,
                                onRefresh = viewModel::refreshHome,
                                onOpenProfile = { navController.navigate("profile") },
                                onOpenSettings = { navController.navigate("settings") },
                                onOpenDevices = {
                                    viewModel.refreshDevices()
                                    navController.navigate("devices")
                                },
                                onSelectShelfItem = openShelfItem
                            )
                        }

                        composable(MainTab.SEARCH.route) {
                            SearchScreen(
                                query = state.searchQuery,
                                results = state.searchResults,
                                isLoading = state.searchLoading,
                                error = state.searchError,
                                currentTrackId = state.playback.currentTrack?.id,
                                isPlaying = state.playback.isPlaying,
                                onQueryChange = viewModel::onSearchQueryChange,
                                onPlayTrack = { viewModel.playTrack(it) },
                                onToggleLike = viewModel::toggleLike,
                                onOpenArtist = { navController.navigate("artist/$it") },
                                onOpenAlbum = { navController.navigate("album/$it") },
                                onOpenPlaylist = { navController.navigate("playlist/$it") }
                            )
                        }

                        composable(MainTab.LIBRARY.route) {
                            LibraryScreen(
                                playlists = state.playlists,
                                savedAlbums = state.savedAlbums,
                                followedArtists = state.followedArtists,
                                likedCount = state.likedTracks.size,
                                isLoading = state.libraryLoading,
                                error = state.libraryError,
                                onRefresh = viewModel::refreshLibrary,
                                onOpenLikedSongs = { navController.navigate("liked") },
                                onOpenPlaylist = { navController.navigate("playlist/$it") },
                                onOpenAlbum = { navController.navigate("album/$it") },
                                onOpenArtist = { navController.navigate("artist/$it") },
                                onCreatePlaylist = viewModel::createPlaylist
                            )
                        }

                        composable(MainTab.LOCAL.route) {
                            LocalAudioScreen(
                                tracks = state.localTracks,
                                isLoading = state.localLoading,
                                error = state.localError,
                                currentTrackId = state.playback.currentTrack?.id,
                                isPlaying = state.playback.isPlaying,
                                onScanLocal = viewModel::scanLocalTracks,
                                onPlayLocalTrack = viewModel::playLocalTrack,
                                onOpenProfile = { navController.navigate("profile") },
                                onOpenSettings = { navController.navigate("settings") }
                            )
                        }

                        composable("liked") {
                            LikedSongsScreen(
                                tracks = state.likedTracks,
                                isLoading = state.libraryLoading,
                                error = state.libraryError,
                                currentTrackId = state.playback.currentTrack?.id,
                                isPlaying = state.playback.isPlaying,
                                onBack = { navController.popBackStack() },
                                onRetry = viewModel::refreshLibrary,
                                onPlayAll = { shuffle ->
                                    val uris = state.likedTracks.map { it.uri }
                                    if (uris.isNotEmpty()) {
                                        viewModel.playRemote(uris = uris, shuffle = shuffle)
                                    }
                                },
                                onPlayTrack = { viewModel.playTrack(it) },
                                onToggleLike = viewModel::toggleLike,
                                onMoreTrack = { trackMenuTarget = it to null }
                            )
                        }

                        composable(
                            route = "playlist/{id}",
                            arguments = listOf(navArgument("id") { type = NavType.StringType })
                        ) { entry ->
                            val id = entry.arguments?.getString("id") ?: return@composable
                            LaunchedEffect(id) { viewModel.loadPlaylist(id) }
                            PlaylistDetailScreen(
                                detail = state.activePlaylist?.takeIf { it.summary.id == id },
                                customization = settings.playlistCustomizations[id] ?: PlaylistCustomization(),
                                isPinned = id in settings.profileCustomization.pinnedPlaylistIds,
                                isLoading = state.activePlaylistLoading,
                                error = state.activePlaylistError,
                                currentTrackId = state.playback.currentTrack?.id,
                                isPlaying = state.playback.isPlaying,
                                onBack = { navController.popBackStack() },
                                onRetry = { viewModel.loadPlaylist(id) },
                                onPlayAll = { shuffle ->
                                    viewModel.playRemote(contextUri = "spotify:playlist:$id", shuffle = shuffle)
                                },
                                onPlayTrack = { track, ctx -> viewModel.playTrack(track, ctx) },
                                onToggleLike = viewModel::toggleLike,
                                onMoreTrack = { trackMenuTarget = it to id },
                                onTogglePin = { viewModel.togglePinPlaylist(id) },
                                onUpdatePlaylist = { name, desc, custom ->
                                    viewModel.updatePlaylistDetailsAndCustomization(id, name, desc, custom)
                                }
                            )
                        }

                        composable(
                            route = "album/{id}",
                            arguments = listOf(navArgument("id") { type = NavType.StringType })
                        ) { entry ->
                            val id = entry.arguments?.getString("id") ?: return@composable
                            LaunchedEffect(id) { viewModel.loadAlbum(id) }
                            AlbumDetailScreen(
                                detail = state.activeAlbum?.takeIf { it.summary.id == id },
                                isLoading = state.activeAlbumLoading,
                                error = state.activeAlbumError,
                                currentTrackId = state.playback.currentTrack?.id,
                                isPlaying = state.playback.isPlaying,
                                onBack = { navController.popBackStack() },
                                onRetry = { viewModel.loadAlbum(id) },
                                onPlayAll = { shuffle ->
                                    viewModel.playRemote(contextUri = "spotify:album:$id", shuffle = shuffle)
                                },
                                onToggleSave = viewModel::toggleSaveActiveAlbum,
                                onPlayTrack = { track, ctx -> viewModel.playTrack(track, ctx) },
                                onToggleLike = viewModel::toggleLike,
                                onOpenArtist = { navController.navigate("artist/$it") }
                            )
                        }

                        composable(
                            route = "artist/{id}",
                            arguments = listOf(navArgument("id") { type = NavType.StringType })
                        ) { entry ->
                            val id = entry.arguments?.getString("id") ?: return@composable
                            LaunchedEffect(id) { viewModel.loadArtist(id) }
                            ArtistDetailScreen(
                                detail = state.activeArtist?.takeIf { it.id == id },
                                isLoading = state.activeArtistLoading,
                                error = state.activeArtistError,
                                currentTrackId = state.playback.currentTrack?.id,
                                isPlaying = state.playback.isPlaying,
                                onBack = { navController.popBackStack() },
                                onRetry = { viewModel.loadArtist(id) },
                                onToggleFollow = viewModel::toggleFollowActiveArtist,
                                onPlayTopTracks = {
                                    viewModel.playRemote(contextUri = "spotify:artist:$id")
                                },
                                onPlayTrack = { viewModel.playTrack(it) },
                                onToggleLike = viewModel::toggleLike,
                                onOpenAlbum = { navController.navigate("album/$it") }
                            )
                        }

                        composable("lyrics") {
                            LyricsScreen(
                                track = state.playback.currentTrack,
                                lyrics = state.lyrics,
                                positionMs = state.playback.progressMs,
                                offsetMs = state.lyricOffsetMs,
                                isLoading = state.lyricsLoading,
                                error = state.lyricsError,
                                onBack = { navController.popBackStack() },
                                onRetry = viewModel::loadLyricsForCurrent,
                                onSeek = viewModel::seekTo,
                                onAdjustOffset = viewModel::adjustLyricOffset
                            )
                        }

                        composable("queue") {
                            LaunchedEffect(Unit) { viewModel.refreshQueue() }
                            QueueScreen(
                                queueState = state.queue,
                                isPlaying = state.playback.isPlaying,
                                isLoading = state.queueLoading,
                                onBack = { navController.popBackStack() },
                                onRefresh = viewModel::refreshQueue,
                                onPlayTrack = { viewModel.playTrack(it) }
                            )
                        }

                        composable("devices") {
                            LaunchedEffect(Unit) { viewModel.refreshDevices() }
                            DevicesScreen(
                                devices = state.devices,
                                isLocalActive = state.playback.isLocalPlayback,
                                volumePercent = state.playback.volumePercent,
                                isLoading = state.devicesLoading,
                                error = state.devicesError,
                                onBack = { navController.popBackStack() },
                                onRefresh = viewModel::refreshDevices,
                                onSelectDevice = viewModel::transferToDevice,
                                onSelectLocalPhone = viewModel::selectLocalPhoneDevice,
                                onVolumeChange = viewModel::setVolume
                            )
                        }

                        composable("profile") {
                            ProfileScreen(
                                profile = profile,
                                customization = settings.profileCustomization,
                                playlists = state.playlists,
                                savedAlbumCount = state.savedAlbums.size,
                                followedArtistCount = state.followedArtists.size,
                                likedTrackCount = state.likedTracks.size,
                                onBack = { navController.popBackStack() },
                                onSaveCustomization = viewModel::saveProfileCustomization,
                                onOpenPlaylist = { navController.navigate("playlist/$it") }
                            )
                        }

                        composable("settings") {
                            SettingsScreen(
                                settings = settings,
                                profile = profile,
                                configuredClientId = state.configuredClientId,
                                onBack = { navController.popBackStack() },
                                onOpenProfile = { navController.navigate("profile") },
                                onUpdateSettings = viewModel::updateSettings,
                                onSaveClientId = viewModel::saveClientId,
                                onSignIn = viewModel::exitOfflineGuestMode,
                                onSignOut = viewModel::signOut
                            )
                        }
                    }

                    if (showChrome) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (state.playback.currentTrack != null) {
                                MiniPlayerBar(
                                    playback = state.playback,
                                    onOpenNowPlaying = { showNowPlaying = true },
                                    onPlayPause = viewModel::togglePlayPause,
                                    onNext = viewModel::nextTrack,
                                    onToggleLike = state.playback.currentTrack?.let { current ->
                                        { viewModel.toggleLike(current) }
                                    },
                                    onPopOutPip = onEnterPip
                                )
                            }
                            MystifyBottomBar(
                                currentRoute = currentRoute,
                                onSelect = { tab ->
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.startDestinationId) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            )
                        }
                    }

                    BackHandler(enabled = showNowPlaying && state.playback.currentTrack != null) {
                        showNowPlaying = false
                    }
                    AnimatedVisibility(
                        visible = showNowPlaying && state.playback.currentTrack != null,
                        enter = slideInVertically { it },
                        exit = slideOutVertically { it }
                    ) {
                        NowPlayingScreen(
                            playback = state.playback,
                            onClose = { showNowPlaying = false },
                            onPlayPause = viewModel::togglePlayPause,
                            onPrevious = viewModel::previousTrack,
                            onNext = viewModel::nextTrack,
                            onSeek = viewModel::seekTo,
                            onToggleShuffle = viewModel::toggleShuffle,
                            onCycleRepeat = viewModel::cycleRepeat,
                            onToggleLike = {
                                state.playback.currentTrack?.let(viewModel::toggleLike)
                            },
                            onOpenDevices = {
                                showNowPlaying = false
                                navController.navigate("devices")
                            },
                            onOpenLyrics = {
                                showNowPlaying = false
                                viewModel.loadLyricsForCurrent()
                                navController.navigate("lyrics")
                            },
                            onOpenQueue = {
                                showNowPlaying = false
                                navController.navigate("queue")
                            },
                            onPopOutPip = onEnterPip
                        )
                    }

                    trackMenuTarget?.let { (track, playlistId) ->
                        val colors = LocalMystifyColors.current
                        ModalBottomSheet(
                            onDismissRequest = { trackMenuTarget = null },
                            containerColor = colors.bgRaised
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 20.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = track.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = track.artistLine,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary,
                                    modifier = Modifier.padding(bottom = 8.dp)
                                )
                                if (!track.isLocal) {
                                    SheetActionRow(Icons.AutoMirrored.Filled.QueueMusic, "Add to queue") {
                                        viewModel.addToQueue(track)
                                        trackMenuTarget = null
                                    }
                                    SheetActionRow(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist") {
                                        playlistPickerTrack = track
                                        trackMenuTarget = null
                                    }
                                    track.albumId?.let { albumId ->
                                        SheetActionRow(Icons.Filled.Album, "Go to album") {
                                            navController.navigate("album/$albumId")
                                            trackMenuTarget = null
                                        }
                                    }
                                    if (playlistId != null) {
                                        SheetActionRow(Icons.Filled.Delete, "Remove from playlist") {
                                            viewModel.removeTrackFromPlaylist(playlistId, track)
                                            trackMenuTarget = null
                                        }
                                    }
                                }
                            }
                        }
                    }

                    playlistPickerTrack?.let { track ->
                        val colors = LocalMystifyColors.current
                        AlertDialog(
                            onDismissRequest = { playlistPickerTrack = null },
                            containerColor = colors.bgRaised,
                            title = { Text("Add to playlist", color = colors.textPrimary) },
                            text = {
                                if (state.playlists.isEmpty()) {
                                    Text("No playlists yet.", color = colors.textSecondary)
                                } else {
                                    Column(
                                        modifier = Modifier
                                            .heightIn(max = 320.dp)
                                            .verticalScroll(rememberScrollState())
                                    ) {
                                        state.playlists.forEach { playlist ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .clickable {
                                                        viewModel.addTrackToPlaylist(playlist.id, track)
                                                        playlistPickerTrack = null
                                                    },
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(playlist.name, color = colors.textPrimary)
                                            }
                                        }
                                    }
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = { playlistPickerTrack = null }) {
                                    Text("Close", color = colors.textSecondary)
                                }
                            }
                        )
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 148.dp, start = 16.dp, end = 16.dp)
            )
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val colors = LocalMystifyColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = colors.textPrimary)
        Text(text = label, style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary)
    }
}
