package io.github.angelydapeely56.mystify.android

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.ArrowCircleDown
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        MystifyCore.ensureInit(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        setContent {
            MaterialTheme(colorScheme = MystifyColorScheme) {
                Surface(modifier = Modifier.fillMaxSize(), color = MystifyPalette.BgBase) {
                    MystifyApp()
                }
            }
        }
    }
}

@Composable
private fun MystifyApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var signedIn by remember { mutableStateOf(MystifyCore.hasSession()) }
    var username by remember { mutableStateOf(MystifyCore.getUsername()) }

    if (!signedIn) {
        LoginScreen(
            onSignedIn = { name ->
                username = name
                signedIn = true
                PlaybackService.ensureRunning(context)
            }
        )
        return
    }

    LaunchedEffect(Unit) {
        PlaybackService.ensureRunning(context)
    }

    // 0 = Home, 1 = Library, 2 = Search
    var selectedTab by remember { mutableIntStateOf(0) }

    var homeData by remember { mutableStateOf<HomeDataResult?>(null) }
    var homeFacet by remember { mutableStateOf("") }
    var homeLoading by remember { mutableStateOf(false) }

    var libraryItems by remember { mutableStateOf<List<LibraryItem>>(emptyList()) }
    var libraryLoading by remember { mutableStateOf(false) }
    var libraryError by remember { mutableStateOf<String?>(null) }
    var libraryFilter by remember { mutableStateOf("all") }
    val initialLibSort = remember { MystifyCore.loadLibrarySort(context) }
    var librarySort by remember { mutableStateOf(initialLibSort.first) }
    var librarySortAsc by remember { mutableStateOf(initialLibSort.second) }

    val initialPlSort = remember { MystifyCore.loadPlaylistSort(context) }
    var playlistSort by remember { mutableStateOf(initialPlSort.first) }
    var playlistSortAsc by remember { mutableStateOf(initialPlSort.second) }

    var showFriends by remember { mutableStateOf(false) }
    var friendsList by remember { mutableStateOf<List<FriendActivityItem>>(emptyList()) }
    var friendsLoading by remember { mutableStateOf(false) }
    var friendsError by remember { mutableStateOf<String?>(null) }

    var showNewReleases by remember { mutableStateOf(false) }
    var releasesList by remember { mutableStateOf<List<LibraryItem>>(emptyList()) }
    var releasesLoading by remember { mutableStateOf(false) }
    var releasesError by remember { mutableStateOf<String?>(null) }

    var trackUriToAdd by remember { mutableStateOf<String?>(null) }
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var editingPlaylist by remember { mutableStateOf<TracksPage?>(null) }
    var deletingPlaylist by remember { mutableStateOf<TracksPage?>(null) }

    var activePage by remember { mutableStateOf<TracksPage?>(null) }
    var activeArtist by remember { mutableStateOf<ArtistPageData?>(null) }
    var showAudioSettings by remember { mutableStateOf(false) }
    var pageLoading by remember { mutableStateOf(false) }
    var pageError by remember { mutableStateOf<String?>(null) }

    var searchQuery by remember { mutableStateOf("") }
    var searchFilter by remember { mutableStateOf("all") } // all | tracks | artists | albums | playlists
    var searchResult by remember { mutableStateOf<SearchResult?>(null) }
    var searchLoading by remember { mutableStateOf(false) }

    var audioSettings by remember { mutableStateOf(MystifyCore.loadAudioSettings(context)) }
    var sleepDeadlineMs by remember { mutableStateOf<Long?>(null) }
    var sleepMinutesLeft by remember { mutableStateOf<Int?>(null) }
    var sleepAtEnd by remember { mutableStateOf(false) }

    var playback by remember { mutableStateOf(PlaybackState()) }
    var showNowPlaying by remember { mutableStateOf(false) }
    val likedMap = remember { mutableStateMapOf<String, Boolean>() }

    val ambientTarget = ambientColorFromRgb(playback.color, MystifyPalette.AmbientDefault)
    val ambientColor by animateColorAsState(ambientTarget, tween(700), label = "appAmbient")

    fun checkLiked(uris: List<String>) {
        val missing = uris.filter { it.startsWith("spotify:track:") && !likedMap.containsKey(it) }.distinct()
        if (missing.isEmpty()) return
        scope.launch {
            val map = withContext(Dispatchers.IO) { MystifyCore.areLiked(missing.take(50)) }
            map.forEach { (k, v) -> likedMap[k] = v }
        }
    }

    fun toggleLike(uri: String) {
        if (uri.isEmpty()) return
        val next = !(likedMap[uri] ?: false)
        likedMap[uri] = next
        scope.launch {
            val ok = withContext(Dispatchers.IO) { MystifyCore.setLiked(uri, next) }
            if (!ok) {
                likedMap[uri] = !next
                snackbar.showSnackbar("Failed to update like")
            } else {
                snackbar.showSnackbar(if (next) "Added to Liked Songs" else "Removed from Liked Songs")
            }
        }
    }

    fun queueTrack(uri: String, playNext: Boolean) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) { MystifyCore.queueTrack(uri, playNext) }
            snackbar.showSnackbar(
                if (ok) (if (playNext) "Playing next" else "Added to queue")
                else "Failed to add to queue"
            )
        }
    }

    LaunchedEffect(sleepDeadlineMs) {
        val dl = sleepDeadlineMs
        if (dl == null) {
            sleepMinutesLeft = null
            return@LaunchedEffect
        }
        while (isActive) {
            val remaining = dl - System.currentTimeMillis()
            if (remaining <= 0L) {
                MystifyCore.setPaused(true)
                sleepDeadlineMs = null
                sleepMinutesLeft = null
                snackbar.showSnackbar("Sleep timer: playback stopped")
                break
            }
            sleepMinutesLeft = ((remaining + 59_999L) / 60_000L).toInt()
            delay(5_000L)
        }
    }

    LaunchedEffect(Unit) {
        while (isActive) {
            playback = withContext(Dispatchers.Default) {
                try {
                    MystifyCore.getPlaybackState()
                } catch (_: Throwable) {
                    PlaybackState()
                }
            }
            delay(400)
        }
    }

    LaunchedEffect(playback.uri) {
        if (playback.uri.isNotEmpty()) {
            checkLiked(listOf(playback.uri))
        }
    }

    fun loadHome(facet: String = homeFacet) {
        scope.launch {
            homeLoading = true
            homeFacet = facet
            homeData = withContext(Dispatchers.IO) { MystifyCore.loadHome(facet) }
            homeLoading = false
        }
    }

    fun loadLibrary() {
        scope.launch {
            libraryLoading = true
            libraryError = null
            val (items, err) = withContext(Dispatchers.IO) { MystifyCore.loadLibrary() }
            libraryItems = items
            libraryError = err
            libraryLoading = false
        }
    }

    fun loadFriends() {
        scope.launch {
            friendsLoading = true
            friendsError = null
            val (items, err) = withContext(Dispatchers.IO) { MystifyCore.loadFriends() }
            friendsList = items
            friendsError = err
            friendsLoading = false
        }
    }

    fun loadReleases() {
        scope.launch {
            releasesLoading = true
            releasesError = null
            val (items, err) = withContext(Dispatchers.IO) { MystifyCore.loadNewReleases() }
            releasesList = items
            releasesError = err
            releasesLoading = false
        }
    }

    fun openItem(uri: String, trackUri: String = "") {
        if (uri.startsWith("spotify:track:") || (trackUri.isNotEmpty() && uri == trackUri)) {
            val target = trackUri.ifEmpty { uri }
            PlaybackService.ensureRunning(context)
            scope.launch {
                val err = withContext(Dispatchers.IO) { MystifyCore.playTrack(target) }
                if (err != null) snackbar.showSnackbar(err)
            }
            return
        }
        if (uri.startsWith("spotify:artist:")) {
            scope.launch {
                pageLoading = true
                pageError = null
                val artist = withContext(Dispatchers.IO) { MystifyCore.loadArtist(uri) }
                if (artist.ok) {
                    activePage = null
                    activeArtist = artist
                    checkLiked(artist.topTracks.map { it.uri })
                } else {
                    pageError = artist.error
                    snackbar.showSnackbar(artist.error)
                }
                pageLoading = false
            }
            return
        }
        scope.launch {
            pageLoading = true
            pageError = null
            val page = withContext(Dispatchers.IO) { MystifyCore.loadTracks(uri) }
            if (page.ok) {
                activeArtist = null
                activePage = page
                checkLiked(page.tracks.map { it.uri })
            } else {
                pageError = page.error
                snackbar.showSnackbar(page.error)
            }
            pageLoading = false
        }
    }

    fun runSearch() {
        val q = searchQuery.trim()
        if (q.isEmpty()) return
        scope.launch {
            searchLoading = true
            val res = withContext(Dispatchers.IO) { MystifyCore.search(q) }
            searchResult = res
            if (res.ok) checkLiked(res.tracks.map { it.uri })
            searchLoading = false
        }
    }

    LaunchedEffect(signedIn) {
        if (signedIn) {
            if (homeData == null) loadHome("")
            if (libraryItems.isEmpty()) loadLibrary()
        }
    }

    BackHandler(enabled = showNowPlaying || showAudioSettings || showFriends || showNewReleases || activePage != null || activeArtist != null) {
        when {
            showNowPlaying -> showNowPlaying = false
            showAudioSettings -> showAudioSettings = false
            showFriends -> showFriends = false
            showNewReleases -> showNewReleases = false
            activePage != null -> activePage = null
            else -> activeArtist = null
        }
    }

    val bottomClearance = if (playback.hasTrack) 166.dp else 94.dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MystifyPalette.BgBase)
            .background(
                Brush.radialGradient(
                    colors = listOf(ambientColor.copy(alpha = 0.52f), Color.Transparent),
                    center = Offset(250f, 120f),
                    radius = 1200f,
                )
            )
            .background(
                Brush.radialGradient(
                    colors = listOf(MystifyPalette.LavenderDeep.copy(alpha = 0.16f), Color.Transparent),
                    center = Offset(900f, 1600f),
                    radius = 1100f,
                )
            )
    ) {
        // Main scrollable content
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                showAudioSettings -> {
                    AudioSettingsScreen(
                        settings = audioSettings,
                        sleepMinutesLeft = sleepMinutesLeft,
                        sleepAtEnd = sleepAtEnd,
                        bottomPadding = bottomClearance,
                        onUpdate = { next ->
                            audioSettings = next
                            MystifyCore.saveAudioSettings(context, next)
                        },
                        onSetSleepTimer = { minutes ->
                            sleepDeadlineMs = minutes?.let { System.currentTimeMillis() + it * 60_000L }
                        },
                        onSetSleepAtEnd = { enabled ->
                            sleepAtEnd = enabled
                            MystifyCore.sleepAtEnd(enabled)
                        },
                        onBack = { showAudioSettings = false },
                    )
                }

                showFriends -> {
                    FriendsScreen(
                        friends = friendsList,
                        loading = friendsLoading,
                        error = friendsError,
                        bottomPadding = bottomClearance,
                        onBack = { showFriends = false },
                        onRefresh = ::loadFriends,
                        onPlayTrack = { uri ->
                            PlaybackService.ensureRunning(context)
                            scope.launch {
                                val err = withContext(Dispatchers.IO) { MystifyCore.playTrack(uri) }
                                if (err != null) snackbar.showSnackbar(err)
                            }
                        },
                    )
                }

                showNewReleases -> {
                    NewReleasesScreen(
                        items = releasesList,
                        loading = releasesLoading,
                        error = releasesError,
                        bottomPadding = bottomClearance,
                        onBack = { showNewReleases = false },
                        onRefresh = ::loadReleases,
                        onOpenAlbum = { uri ->
                            showNewReleases = false
                            openItem(uri)
                        },
                    )
                }

                activePage != null -> {
                    TracksPageScreen(
                        page = activePage!!,
                        currentTrackUri = playback.uri,
                        likedMap = likedMap,
                        sort = playlistSort,
                        sortAsc = playlistSortAsc,
                        onSortChange = { nextSort, nextAsc ->
                            playlistSort = nextSort
                            playlistSortAsc = nextAsc
                            MystifyCore.savePlaylistSort(context, nextSort, nextAsc)
                        },
                        bottomPadding = bottomClearance,
                        onBack = { activePage = null },
                        onPlayIndex = { idx, orderedUris ->
                            PlaybackService.ensureRunning(context)
                            MystifyCore.playContext(activePage!!.uri, activePage!!.title, idx, orderedUris)
                        },
                        onToggleLike = ::toggleLike,
                        onAddToPlaylist = { uri -> trackUriToAdd = uri },
                        onRemoveTrack = { track ->
                            val plUri = activePage!!.uri
                            scope.launch {
                                val err = withContext(Dispatchers.IO) { MystifyCore.removeFromPlaylist(plUri, track.uid) }
                                if (err != null) {
                                    snackbar.showSnackbar(err)
                                } else {
                                    activePage = activePage?.copy(tracks = activePage!!.tracks.filterNot { it.uid == track.uid })
                                    snackbar.showSnackbar("Track removed from playlist")
                                }
                            }
                        },
                        onEditPlaylist = { editingPlaylist = activePage },
                        onDeletePlaylist = { deletingPlaylist = activePage },
                        onQueueTrack = ::queueTrack,
                    )
                }

                activeArtist != null -> {
                    ArtistPageScreen(
                        artist = activeArtist!!,
                        currentTrackUri = playback.uri,
                        likedMap = likedMap,
                        bottomPadding = bottomClearance,
                        onBack = { activeArtist = null },
                        onPlayTopIndex = { idx ->
                            PlaybackService.ensureRunning(context)
                            MystifyCore.playContext(activeArtist!!.uri, activeArtist!!.name, idx)
                        },
                        onToggleLike = ::toggleLike,
                        onAddToPlaylist = { uri -> trackUriToAdd = uri },
                        onQueueTrack = ::queueTrack,
                        onOpenAlbum = { uri -> openItem(uri) },
                        trackRowContent = { track, isActive, isLiked, onClick, onLike, onAddPl, onNextQ, onLastQ ->
                            TrackRow(track, isActive, isLiked, onClick, onLike, onAddPl, onNextQ, onLastQ, null)
                        },
                    )
                }

                selectedTab == 0 -> {
                    HomeScreen(
                        username = username,
                        data = homeData,
                        activeFacet = homeFacet,
                        loading = homeLoading,
                        bottomPadding = bottomClearance,
                        onSelectFacet = { loadHome(it) },
                        onRefresh = { loadHome(homeFacet) },
                        onOpenFriends = {
                            showFriends = true
                            if (friendsList.isEmpty()) loadFriends()
                        },
                        onOpenReleases = {
                            showNewReleases = true
                            if (releasesList.isEmpty()) loadReleases()
                        },
                        onOpenEqualizer = { showAudioSettings = true },
                        onOpenCard = { card -> openItem(card.uri, card.trackUri) },
                    )
                }

                selectedTab == 1 -> {
                    LibraryScreen(
                        username = username,
                        items = libraryItems,
                        filter = libraryFilter,
                        onFilterChange = { libraryFilter = it },
                        sort = librarySort,
                        sortAsc = librarySortAsc,
                        onSortChange = { nextSort, nextAsc ->
                            librarySort = nextSort
                            librarySortAsc = nextAsc
                            MystifyCore.saveLibrarySort(context, nextSort, nextAsc)
                        },
                        loading = libraryLoading,
                        error = libraryError ?: pageError,
                        bottomPadding = bottomClearance,
                        onRefresh = ::loadLibrary,
                        onCreatePlaylist = { showCreatePlaylist = true },
                        onOpenEqualizer = { showAudioSettings = true },
                        onLogout = {
                            MystifyCore.logout()
                            libraryItems = emptyList()
                            homeData = null
                            activePage = null
                            activeArtist = null
                            showFriends = false
                            showNewReleases = false
                            searchResult = null
                            likedMap.clear()
                            signedIn = false
                        },
                        onOpenItem = { openItem(it.uri) },
                    )
                }

                else -> {
                    SearchScreen(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        filter = searchFilter,
                        onFilterChange = { searchFilter = it },
                        onSearch = ::runSearch,
                        result = searchResult,
                        loading = searchLoading,
                        currentTrackUri = playback.uri,
                        likedMap = likedMap,
                        bottomPadding = bottomClearance,
                        onPlayTrack = { track ->
                            PlaybackService.ensureRunning(context)
                            MystifyCore.playTrack(track.uri)
                        },
                        onToggleLike = ::toggleLike,
                        onAddToPlaylist = { uri -> trackUriToAdd = uri },
                        onQueueTrack = ::queueTrack,
                        onOpenItem = { openItem(it.uri) },
                    )
                }
            }

            if (pageLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.4f)),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MystifyPalette.Lavender)
                }
            }
        }

        // Snackbar above floating dock
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (playback.hasTrack) 158.dp else 86.dp, start = 16.dp, end = 16.dp),
        )

        // Floating Mystify glass dock (MiniPlayer + Bottom Nav)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (playback.hasTrack) {
                FloatingMiniPlayer(
                    state = playback,
                    isLiked = likedMap[playback.uri] == true,
                    onToggleLike = { toggleLike(playback.uri) },
                    onClick = { showNowPlaying = true },
                    onTogglePause = {
                        PlaybackService.ensureRunning(context)
                        MystifyCore.togglePause()
                    },
                    onNext = { MystifyCore.next() },
                )
            }
            FloatingBottomNav(
                selected = selectedTab,
                onSelect = { tab ->
                    selectedTab = tab
                    activePage = null
                    activeArtist = null
                    showAudioSettings = false
                    showFriends = false
                    showNewReleases = false
                },
            )
        }

        // Full-screen Now Playing overlay
        if (showNowPlaying && playback.hasTrack) {
            NowPlayingScreen(
                state = playback,
                isLiked = likedMap[playback.uri] == true,
                onToggleLike = { toggleLike(playback.uri) },
                onAddToPlaylist = { trackUriToAdd = playback.uri },
                onDismiss = { showNowPlaying = false },
                onTogglePause = { MystifyCore.togglePause() },
                onNext = { MystifyCore.next() },
                onPrev = { MystifyCore.prev() },
                onSeek = { MystifyCore.seekMs(it) },
                onToggleShuffle = { MystifyCore.toggleShuffle() },
                onCycleRepeat = { MystifyCore.cycleRepeat() },
                onOpenEqualizer = {
                    showNowPlaying = false
                    showAudioSettings = true
                },
            )
        }
        // Playlist management dialogs
        val pendingTrackUri = trackUriToAdd
        if (pendingTrackUri != null) {
            AddToPlaylistDialog(
                playlists = libraryItems.filter { it.kind == "playlist" },
                onDismiss = { trackUriToAdd = null },
                onSelectPlaylist = { pl ->
                    trackUriToAdd = null
                    scope.launch {
                        val err = withContext(Dispatchers.IO) { MystifyCore.addToPlaylist(pl.uri, pendingTrackUri) }
                        if (err != null) {
                            snackbar.showSnackbar(err)
                        } else {
                            snackbar.showSnackbar("Added to \"${pl.name}\"")
                            if (activePage?.uri == pl.uri) openItem(pl.uri)
                        }
                    }
                },
                onCreateNew = { showCreatePlaylist = true },
            )
        }

        if (showCreatePlaylist) {
            CreatePlaylistDialog(
                onDismiss = { showCreatePlaylist = false },
                onCreate = { name ->
                    showCreatePlaylist = false
                    scope.launch {
                        val (newUri, err) = withContext(Dispatchers.IO) { MystifyCore.createPlaylist(name) }
                        if (err != null || newUri == null) {
                            snackbar.showSnackbar(err ?: "Failed to create playlist")
                        } else {
                            val pending = trackUriToAdd
                            if (pending != null) {
                                trackUriToAdd = null
                                withContext(Dispatchers.IO) { MystifyCore.addToPlaylist(newUri, pending) }
                                snackbar.showSnackbar("Created \"$name\" and added track")
                            } else {
                                snackbar.showSnackbar("Created playlist \"$name\"")
                            }
                            loadLibrary()
                        }
                    }
                },
            )
        }

        val editTarget = editingPlaylist
        if (editTarget != null) {
            EditPlaylistDialog(
                initialName = editTarget.title,
                initialDescription = editTarget.description,
                onDismiss = { editingPlaylist = null },
                onSave = { newName, newDesc ->
                    editingPlaylist = null
                    scope.launch {
                        val err = withContext(Dispatchers.IO) { MystifyCore.renamePlaylist(editTarget.uri, newName, newDesc) }
                        if (err != null) {
                            snackbar.showSnackbar(err)
                        } else {
                            if (activePage?.uri == editTarget.uri) {
                                activePage = activePage?.copy(title = newName, description = newDesc)
                            }
                            loadLibrary()
                            snackbar.showSnackbar("Playlist updated")
                        }
                    }
                },
            )
        }

        val deleteTarget = deletingPlaylist
        if (deleteTarget != null) {
            DeletePlaylistDialog(
                playlistName = deleteTarget.title,
                onDismiss = { deletingPlaylist = null },
                onConfirm = {
                    deletingPlaylist = null
                    scope.launch {
                        val err = withContext(Dispatchers.IO) { MystifyCore.deletePlaylist(deleteTarget.uri) }
                        if (err != null) {
                            snackbar.showSnackbar(err)
                        } else {
                            if (activePage?.uri == deleteTarget.uri) activePage = null
                            loadLibrary()
                            snackbar.showSnackbar("Playlist deleted")
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun FloatingMiniPlayer(
    state: PlaybackState,
    isLiked: Boolean,
    onToggleLike: () -> Unit,
    onClick: () -> Unit,
    onTogglePause: () -> Unit,
    onNext: () -> Unit,
) {
    val progress = if (state.durationMs > 0) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val tint = ambientColorFromRgb(state.color, MystifyPalette.AmbientDefault)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassSurface(
                corner = 22.dp,
                fill = lerp(tint, MystifyPalette.FloatingBarBg, 0.72f).copy(alpha = 0.94f),
                borderColor = MystifyPalette.GlassBorderStrong,
            )
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MystifyPalette.GlassFillStrong),
                contentAlignment = Alignment.Center,
            ) {
                if (state.artUrl.isNotEmpty()) {
                    AsyncImage(
                        model = state.artUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(Icons.Filled.MusicNote, null, tint = MystifyPalette.TextSecondary)
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    state.title,
                    color = MystifyPalette.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    buildString {
                        if (state.loading) append("Loading...")
                        else {
                            append(state.artist)
                            if (state.formatLabel.isNotEmpty()) append(" • ${state.formatLabel}")
                        }
                    },
                    color = MystifyPalette.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onToggleLike, modifier = Modifier.size(38.dp)) {
                Icon(
                    if (isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = "Like",
                    tint = if (isLiked) MystifyPalette.Rose else MystifyPalette.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(onClick = onTogglePause, modifier = Modifier.size(38.dp)) {
                Icon(
                    if (state.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = "Play/Pause",
                    tint = MystifyPalette.Lavender,
                    modifier = Modifier.size(26.dp),
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(38.dp)) {
                Icon(
                    Icons.Filled.SkipNext,
                    contentDescription = "Next",
                    tint = MystifyPalette.TextPrimary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        LinearProgressIndicator(
            progress = { progress },
            color = MystifyPalette.Lavender,
            trackColor = Color.White.copy(alpha = 0.08f),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .padding(bottom = 6.dp)
                .height(2.dp)
                .clip(CircleShape),
        )
    }
}

@Composable
private fun FloatingBottomNav(
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassSurface(
                corner = 26.dp,
                fill = MystifyPalette.FloatingBarBg,
                borderColor = MystifyPalette.GlassBorderStrong,
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NavPillItem("Home", Icons.Filled.Home, selected == 0) { onSelect(0) }
        NavPillItem("Library", Icons.Filled.LibraryMusic, selected == 1) { onSelect(1) }
        NavPillItem("Search", Icons.Filled.Search, selected == 2) { onSelect(2) }
    }
}

@Composable
private fun NavPillItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) MystifyPalette.Lavender.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (selected) MystifyPalette.Lavender else MystifyPalette.TextSecondary,
            modifier = Modifier.size(20.dp),
        )
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) MystifyPalette.Lavender else MystifyPalette.TextSecondary,
        )
    }
}

@Composable
private fun HomeScreen(
    username: String,
    data: HomeDataResult?,
    activeFacet: String,
    loading: Boolean,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onSelectFacet: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenFriends: () -> Unit,
    onOpenReleases: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenCard: (HomeCardItem) -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = bottomPadding),
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_mystify),
                    contentDescription = "Mystify",
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        data?.greeting?.ifEmpty { "Mystify" } ?: "Mystify",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = MystifyPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (username.isNotEmpty()) {
                        Text(username, fontSize = 12.sp, color = MystifyPalette.TextSecondary)
                    }
                }
                IconButton(onClick = onOpenReleases) {
                    Icon(Icons.Filled.NewReleases, contentDescription = "New Releases", tint = MystifyPalette.TextPrimary)
                }
                IconButton(onClick = onOpenFriends) {
                    Icon(Icons.Filled.People, contentDescription = "Friends", tint = MystifyPalette.TextPrimary)
                }
                IconButton(onClick = onOpenEqualizer) {
                    Icon(Icons.Filled.Equalizer, contentDescription = "Audio & Equalizer", tint = MystifyPalette.Lavender)
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh", tint = MystifyPalette.TextPrimary)
                }
            }
        }

        // Chips row matching home.webp
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChipPill("All", selected = activeFacet.isEmpty()) { onSelectFacet("") }
                data?.chips?.forEach { chip ->
                    FilterChipPill(chip.label, selected = activeFacet == chip.id) { onSelectFacet(chip.id) }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        when {
            loading && (data == null || data.sections.isEmpty()) -> {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 80.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = MystifyPalette.Lavender)
                    }
                }
            }
            data != null && !data.ok -> {
                item {
                    Text(
                        data.error,
                        color = MystifyPalette.Danger,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(18.dp),
                    )
                }
            }
            data != null && data.sections.isNotEmpty() -> {
                // First section as 2-column quick-access frosted glass grid (like Mystify home.webp)
                val first = data.sections.first()
                val quickCards = first.cards.take(8)
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        quickCards.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                pair.forEach { card ->
                                    QuickAccessCard(
                                        card = card,
                                        onClick = { onOpenCard(card) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                }

                // Remaining sections as horizontal carousels
                data.sections.drop(1).forEach { section ->
                    item {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                section.title.ifEmpty { "Mix" },
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = MystifyPalette.TextPrimary,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(section.cards) { card ->
                                    CarouselCard(card = card, onClick = { onOpenCard(card) })
                                }
                            }
                            Spacer(Modifier.height(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterChipPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .glassShape(
                shape = RoundedCornerShape(50.dp),
                fill = if (selected) Color.White.copy(alpha = 0.92f) else MystifyPalette.GlassFill,
                borderColor = if (selected) Color.Transparent else MystifyPalette.GlassBorder,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) Color(0xFF14131E) else MystifyPalette.TextPrimary,
        )
    }
}

@Composable
private fun QuickAccessCard(
    card: HomeCardItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(58.dp)
            .glassSurface(corner = 14.dp, fill = MystifyPalette.GlassFill, borderColor = MystifyPalette.GlassBorder)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp))
                .background(MystifyPalette.GlassFillStrong),
            contentAlignment = Alignment.Center,
        ) {
            if (card.artUrl.isNotEmpty()) {
                AsyncImage(
                    model = card.artUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(Icons.Filled.MusicNote, null, tint = MystifyPalette.TextSecondary, modifier = Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.width(9.dp))
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                card.title,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MystifyPalette.TextPrimary,
                maxLines = 2,
                lineHeight = 14.sp,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CarouselCard(card: HomeCardItem, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(142.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(142.dp)
                .glassShape(
                    shape = if (card.round || card.kind == "artist") CircleShape else RoundedCornerShape(16.dp),
                    fill = MystifyPalette.GlassFillStrong,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (card.artUrl.isNotEmpty()) {
                AsyncImage(
                    model = card.artUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(if (card.round || card.kind == "artist") CircleShape else RoundedCornerShape(16.dp)),
                )
            } else {
                Icon(Icons.Filled.MusicNote, null, tint = MystifyPalette.TextSecondary, modifier = Modifier.size(36.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            card.title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = MystifyPalette.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (card.subtitle.isNotEmpty()) {
            Text(
                card.subtitle,
                fontSize = 12.sp,
                color = MystifyPalette.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LoginScreen(onSignedIn: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var deviceCode by remember { mutableStateOf<DeviceCodeResult?>(null) }
    var statusText by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun beginLogin() {
        scope.launch {
            busy = true
            errorText = null
            statusText = "Requesting sign-in code..."
            val res = withContext(Dispatchers.IO) { MystifyCore.startDeviceLogin() }
            if (!res.ok) {
                errorText = res.error
                busy = false
                statusText = ""
                return@launch
            }
            deviceCode = res
            busy = false
            statusText = "Approve the code in your browser..."

            val url = res.verificationUriComplete.ifEmpty { res.verificationUri }
            if (url.isNotEmpty()) {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            }

            var waitMs = (res.interval.coerceIn(2, 15)) * 1000L
            val deadline = System.currentTimeMillis() + res.expiresIn * 1000L
            while (isActive && System.currentTimeMillis() < deadline) {
                delay(waitMs)
                val poll = withContext(Dispatchers.IO) { MystifyCore.pollDeviceLogin(res.deviceCode) }
                when (poll.status) {
                    "pending" -> Unit
                    "slow_down" -> waitMs += 5000L
                    "approved" -> {
                        onSignedIn(poll.username)
                        return@launch
                    }
                    "expired" -> {
                        errorText = "Code expired. Please try again."
                        deviceCode = null
                        statusText = ""
                        return@launch
                    }
                    "denied" -> {
                        errorText = "Sign-in denied."
                        deviceCode = null
                        statusText = ""
                        return@launch
                    }
                    else -> {
                        errorText = poll.error.ifEmpty { "Sign-in failed" }
                        deviceCode = null
                        statusText = ""
                        return@launch
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF28224A), MystifyPalette.BgBase, MystifyPalette.BgBase))
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_mystify),
            contentDescription = "Mystify",
            modifier = Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(24.dp)),
        )
        Spacer(Modifier.height(20.dp))
        Text("Mystify", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = MystifyPalette.TextPrimary)
        Spacer(Modifier.height(8.dp))
        Text(
            "Native Rust-powered Spotify client for Android",
            fontSize = 14.sp,
            color = MystifyPalette.TextSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(36.dp))

        val activeCode = deviceCode
        if (activeCode != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassSurface(corner = 22.dp, fill = MystifyPalette.GlassFillStrong)
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Your sign-in code:", color = MystifyPalette.TextSecondary, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                Text(
                    activeCode.userCode,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 4.sp,
                    color = MystifyPalette.Lavender,
                )
                Spacer(Modifier.height(14.dp))
                OutlinedButton(
                    onClick = {
                        val url = activeCode.verificationUriComplete.ifEmpty { activeCode.verificationUri }
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    },
                    shape = RoundedCornerShape(50),
                ) {
                    Text("Open browser again", color = MystifyPalette.TextPrimary)
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MystifyPalette.Lavender)
                    Spacer(Modifier.width(10.dp))
                    Text(statusText, color = MystifyPalette.TextSecondary, fontSize = 13.sp)
                }
            }
        } else {
            Button(
                onClick = ::beginLogin,
                enabled = !busy,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MystifyPalette.Lavender,
                    contentColor = Color(0xFF1A1430),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
            ) {
                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color(0xFF1A1430), strokeWidth = 2.dp)
                } else {
                    Text("Sign in with Spotify", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (errorText != null) {
            Spacer(Modifier.height(16.dp))
            Text(errorText!!, color = MystifyPalette.Danger, fontSize = 13.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun LibraryScreen(
    username: String,
    items: List<LibraryItem>,
    filter: String,
    onFilterChange: (String) -> Unit,
    sort: LibrarySort,
    sortAsc: Boolean,
    onSortChange: (LibrarySort, Boolean) -> Unit,
    loading: Boolean,
    error: String?,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onRefresh: () -> Unit,
    onCreatePlaylist: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onLogout: () -> Unit,
    onOpenItem: (LibraryItem) -> Unit,
) {
    var sortMenuOpen by remember { mutableStateOf(false) }

    val filtered = remember(items, filter, sort, sortAsc) {
        val base = when (filter) {
            "playlist" -> items.filter { it.kind == "playlist" || it.kind == "liked" }
            "album" -> items.filter { it.kind == "album" }
            "artist" -> items.filter { it.kind == "artist" }
            else -> items
        }
        val (pinned, rest) = base.partition { it.pinned }
        val sortedRest = when (sort) {
            LibrarySort.CUSTOM -> if (sortAsc) rest else rest.reversed()
            LibrarySort.RECENT -> {
                val c = compareBy<LibraryItem> { it.playedAt.ifEmpty { if (sortAsc) "9999" else "" } }
                rest.sortedWith(if (sortAsc) c else c.reversed())
            }
            LibrarySort.ADDED -> {
                val c = compareBy<LibraryItem> { it.addedAt.ifEmpty { if (sortAsc) "9999" else "" } }
                rest.sortedWith(if (sortAsc) c else c.reversed())
            }
            LibrarySort.ALPHA -> {
                val c = compareBy<LibraryItem> { it.name.lowercase() }
                rest.sortedWith(if (sortAsc) c else c.reversed())
            }
            LibrarySort.CREATOR -> {
                val c = compareBy<LibraryItem>({ it.subtitle.lowercase() }, { it.name.lowercase() })
                rest.sortedWith(if (sortAsc) c else c.reversed())
            }
        }
        pinned + sortedRest
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Library", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = MystifyPalette.TextPrimary)
                if (username.isNotEmpty()) {
                    Text(username, fontSize = 12.sp, color = MystifyPalette.TextSecondary)
                }
            }
            IconButton(onClick = onCreatePlaylist) {
                Icon(Icons.Filled.Add, contentDescription = "New playlist", tint = MystifyPalette.Lavender)
            }
            IconButton(onClick = onOpenEqualizer) {
                Icon(Icons.Filled.Equalizer, contentDescription = "Audio & Equalizer", tint = MystifyPalette.Lavender)
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh", tint = MystifyPalette.TextPrimary)
            }
            IconButton(onClick = onLogout) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Sign out", tint = MystifyPalette.TextSecondary)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChipPill("All", filter == "all") { onFilterChange("all") }
            FilterChipPill("Playlists", filter == "playlist") { onFilterChange("playlist") }
            FilterChipPill("Albums", filter == "album") { onFilterChange("album") }
            FilterChipPill("Artists", filter == "artist") { onFilterChange("artist") }
        }

        // LibrarySort row + ↑/↓ toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box {
                Row(
                    modifier = Modifier
                        .glassSurface(corner = 50.dp, fill = MystifyPalette.GlassFillSubtle)
                        .clickable { sortMenuOpen = true }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Sort, null, tint = MystifyPalette.Lavender, modifier = Modifier.size(16.dp))
                    Text(sort.label, fontSize = 12.sp, color = MystifyPalette.TextPrimary, fontWeight = FontWeight.Medium)
                }
                DropdownMenu(
                    expanded = sortMenuOpen,
                    onDismissRequest = { sortMenuOpen = false },
                    containerColor = Color(0xFF1F1E2A),
                ) {
                    LibrarySort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    option.label,
                                    color = if (option == sort) MystifyPalette.Lavender else MystifyPalette.TextPrimary,
                                    fontWeight = if (option == sort) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            },
                            onClick = {
                                sortMenuOpen = false
                                val defaultAsc = option == LibrarySort.ALPHA || option == LibrarySort.CREATOR || option == LibrarySort.CUSTOM
                                onSortChange(option, if (option == sort) !sortAsc else defaultAsc)
                            },
                        )
                    }
                }
            }
            IconButton(
                onClick = { onSortChange(sort, !sortAsc) },
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    if (sortAsc) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                    contentDescription = "Sort direction",
                    tint = MystifyPalette.Lavender,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        if (error != null) {
            Text(error, color = MystifyPalette.Danger, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp))
        }

        if (loading && items.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MystifyPalette.Lavender)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = bottomPadding),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(filtered, key = { "${it.kind}:${it.uri}" }) { item ->
                    LibraryRow(item = item, onClick = { onOpenItem(item) })
                }
            }
        }
    }
}

@Composable
private fun LibraryRow(item: LibraryItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassSurface(corner = 14.dp, fill = MystifyPalette.GlassFillSubtle, borderColor = Color.White.copy(alpha = 0.08f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(if (item.kind == "artist") CircleShape else RoundedCornerShape(10.dp))
                .background(
                    if (item.kind == "liked") Brush.linearGradient(MystifyPalette.LikedGradient)
                    else Brush.linearGradient(listOf(MystifyPalette.GlassFillStrong, MystifyPalette.GlassFillStrong))
                ),
            contentAlignment = Alignment.Center,
        ) {
            when {
                item.kind == "liked" -> Icon(Icons.Filled.Favorite, null, tint = Color(0xFF2E2258), modifier = Modifier.size(24.dp))
                item.artUrl.isNotEmpty() -> AsyncImage(
                    model = item.artUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                item.kind == "artist" -> Icon(Icons.Filled.Person, null, tint = MystifyPalette.TextSecondary)
                item.kind == "album" -> Icon(Icons.Filled.Album, null, tint = MystifyPalette.TextSecondary)
                else -> Icon(Icons.Filled.MusicNote, null, tint = MystifyPalette.TextSecondary)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                item.name.ifEmpty { "Untitled" },
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MystifyPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = buildString {
                append(
                    when (item.kind) {
                        "liked" -> "Playlist"
                        "playlist" -> "Playlist"
                        "album" -> "Album"
                        "artist" -> "Artist"
                        else -> ""
                    }
                )
                if (item.subtitle.isNotEmpty()) {
                    if (isNotEmpty()) append(" • ")
                    append(item.subtitle)
                } else if (item.count != null) {
                    if (isNotEmpty()) append(" • ")
                    append("${item.count} tracks")
                }
            }
            if (sub.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (item.pinned) {
                        Icon(
                            Icons.Filled.PushPin,
                            contentDescription = "Pinned",
                            tint = MystifyPalette.Lavender,
                            modifier = Modifier.size(12.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(sub, fontSize = 12.sp, color = MystifyPalette.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun TracksPageScreen(
    page: TracksPage,
    currentTrackUri: String,
    likedMap: Map<String, Boolean>,
    sort: PlaylistSort,
    sortAsc: Boolean,
    onSortChange: (PlaylistSort, Boolean) -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onBack: () -> Unit,
    onPlayIndex: (Int, List<String>) -> Unit,
    onToggleLike: (String) -> Unit,
    onAddToPlaylist: (String) -> Unit,
    onRemoveTrack: (TrackItem) -> Unit,
    onEditPlaylist: () -> Unit,
    onDeletePlaylist: () -> Unit,
    onQueueTrack: (String, Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var sortMenuOpen by remember { mutableStateOf(false) }
    var headerMenuOpen by remember { mutableStateOf(false) }

    val sortedTracks = remember(page.tracks, sort, sortAsc) {
        when (sort) {
            PlaylistSort.CUSTOM -> if (sortAsc) page.tracks else page.tracks.reversed()
            PlaylistSort.TITLE -> {
                val c = compareBy<TrackItem> { it.title.lowercase() }
                page.tracks.sortedWith(if (sortAsc) c else c.reversed())
            }
            PlaylistSort.ARTIST -> {
                val c = compareBy<TrackItem>({ it.artist.lowercase() }, { it.title.lowercase() })
                page.tracks.sortedWith(if (sortAsc) c else c.reversed())
            }
            PlaylistSort.ALBUM -> {
                val c = compareBy<TrackItem>({ it.album.lowercase() }, { it.title.lowercase() })
                page.tracks.sortedWith(if (sortAsc) c else c.reversed())
            }
            PlaylistSort.PLAYCOUNT -> {
                val c = compareBy<TrackItem> { it.playcount ?: if (sortAsc) Long.MAX_VALUE else -1L }
                page.tracks.sortedWith(if (sortAsc) c else c.reversed())
            }
            PlaylistSort.ADDED -> {
                val c = compareBy<TrackItem> { it.addedAt.ifEmpty { if (sortAsc) "9999" else "" } }
                page.tracks.sortedWith(if (sortAsc) c else c.reversed())
            }
            PlaylistSort.DURATION -> {
                val c = compareBy<TrackItem> { it.durationMs }
                page.tracks.sortedWith(if (sortAsc) c else c.reversed())
            }
        }
    }
    val orderedUris = remember(sortedTracks) { sortedTracks.map { it.uri } }

    var dlStatus by remember(page.uri) { mutableStateOf(DownloadStatus()) }
    val downloadedMap = remember(page.uri, page.tracks) {
        mutableStateMapOf<String, Boolean>().apply {
            page.tracks.forEach { put(it.uri, it.downloaded) }
        }
    }
    LaunchedEffect(page.uri) {
        dlStatus = withContext(Dispatchers.IO) { MystifyCore.getDownloadStatus(page.uri) }
        while (isActive && dlStatus.running) {
            delay(800)
            dlStatus = withContext(Dispatchers.IO) { MystifyCore.getDownloadStatus(page.uri) }
            val fresh = withContext(Dispatchers.IO) { MystifyCore.checkDownloaded(page.tracks.map { it.uri }) }
            fresh.forEach { (k, v) -> downloadedMap[k] = v }
        }
    }

    val pageTint = ambientColorFromRgb(page.color, MystifyPalette.AmbientDefault)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(pageTint.copy(alpha = 0.5f), Color.Transparent, Color.Transparent)))
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = MystifyPalette.TextPrimary)
            }
            Text(
                page.title,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = MystifyPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = {
                    scope.launch {
                        if (dlStatus.running) {
                            withContext(Dispatchers.IO) { MystifyCore.cancelDownload(page.uri) }
                        } else if (!dlStatus.saved) {
                            withContext(Dispatchers.IO) { MystifyCore.startDownloadPlaylist(page.uri) }
                            dlStatus = dlStatus.copy(
                                running = true,
                                total = if (dlStatus.total > 0) dlStatus.total else page.tracks.count { it.uri.startsWith("spotify:track:") },
                                waitingSec = 0L,
                                error = "",
                            )
                            while (isActive && dlStatus.running) {
                                delay(800)
                                dlStatus = withContext(Dispatchers.IO) { MystifyCore.getDownloadStatus(page.uri) }
                                val fresh = withContext(Dispatchers.IO) { MystifyCore.checkDownloaded(page.tracks.map { it.uri }) }
                                fresh.forEach { (k, v) -> downloadedMap[k] = v }
                            }
                        }
                    }
                }
            ) {
                when {
                    dlStatus.running -> CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MystifyPalette.Lavender,
                    )
                    dlStatus.saved -> Icon(
                        Icons.Filled.CloudDone,
                        contentDescription = "Downloaded offline",
                        tint = Color(0xFF4ADE80),
                    )
                    else -> Icon(
                        Icons.Filled.Download,
                        contentDescription = if (dlStatus.done > 0) "Resume download" else "Download offline",
                        tint = if (dlStatus.done > 0) MystifyPalette.Lavender else MystifyPalette.TextPrimary,
                    )
                }
            }
            if (page.canEdit) {
                Box {
                    IconButton(onClick = { headerMenuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Playlist actions", tint = MystifyPalette.TextPrimary)
                    }
                    DropdownMenu(
                        expanded = headerMenuOpen,
                        onDismissRequest = { headerMenuOpen = false },
                        containerColor = Color(0xFF1F1E2A),
                    ) {
                        DropdownMenuItem(
                            text = { Text("Edit name / description", color = MystifyPalette.TextPrimary) },
                            leadingIcon = { Icon(Icons.Filled.Edit, null, tint = MystifyPalette.Lavender) },
                            onClick = {
                                headerMenuOpen = false
                                onEditPlaylist()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Delete playlist", color = MystifyPalette.Danger) },
                            leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MystifyPalette.Danger) },
                            onClick = {
                                headerMenuOpen = false
                                onDeletePlaylist()
                            },
                        )
                    }
                }
            }
        }
        // Full resumable offline download progress bar & controls
        val realTotal = if (dlStatus.total > 0) dlStatus.total else page.tracks.count { it.uri.startsWith("spotify:track:") }
        val realDone = dlStatus.done
        if (dlStatus.running || realDone > 0 || dlStatus.error.isNotEmpty()) {
            val pct = if (realTotal > 0) (realDone.toFloat() / realTotal.toFloat()).coerceIn(0f, 1f) else 0f
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .glassSurface(corner = 14.dp, fill = MystifyPalette.GlassFill)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        val headline = when {
                            dlStatus.running && dlStatus.waitingSec > 0 ->
                                "Spotify rate limit • retrying in ${dlStatus.waitingSec}s"
                            dlStatus.running ->
                                "Downloading: $realDone / $realTotal"
                            dlStatus.saved ->
                                "Offline: $realDone / $realTotal ✓"
                            else ->
                                "Downloaded: $realDone / $realTotal"
                        }
                        Text(
                            headline,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = when {
                                dlStatus.saved -> Color(0xFF4ADE80)
                                dlStatus.waitingSec > 0 -> MystifyPalette.Lavender
                                else -> MystifyPalette.TextPrimary
                            },
                        )
                        if (dlStatus.error.isNotEmpty() && !dlStatus.running && !dlStatus.saved) {
                            Text(
                                dlStatus.error,
                                fontSize = 11.sp,
                                color = MystifyPalette.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (dlStatus.running) {
                            Text(
                                "Pause",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MystifyPalette.Lavender,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(MystifyPalette.Lavender.copy(alpha = 0.14f))
                                    .clickable {
                                        scope.launch { withContext(Dispatchers.IO) { MystifyCore.cancelDownload(page.uri) } }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                            )
                        } else if (!dlStatus.saved && realTotal > 0) {
                            Text(
                                "Resume",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF1A1430),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(MystifyPalette.Lavender)
                                    .clickable {
                                        scope.launch {
                                            withContext(Dispatchers.IO) { MystifyCore.startDownloadPlaylist(page.uri) }
                                            dlStatus = dlStatus.copy(running = true, waitingSec = 0L, error = "")
                                            while (isActive && dlStatus.running) {
                                                delay(800)
                                                dlStatus = withContext(Dispatchers.IO) { MystifyCore.getDownloadStatus(page.uri) }
                                                val fresh = withContext(Dispatchers.IO) { MystifyCore.checkDownloaded(page.tracks.map { it.uri }) }
                                                fresh.forEach { (k, v) -> downloadedMap[k] = v }
                                            }
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                            )
                        }
                        if (!dlStatus.running && realDone > 0) {
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { MystifyCore.removeOfflinePlaylist(page.uri) }
                                        dlStatus = DownloadStatus(total = realTotal)
                                        page.tracks.forEach { downloadedMap[it.uri] = false }
                                    }
                                },
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = "Remove offline copy",
                                    tint = MystifyPalette.TextSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(7.dp))
                LinearProgressIndicator(
                    progress = { pct },
                    color = if (dlStatus.saved) Color(0xFF4ADE80) else MystifyPalette.Lavender,
                    trackColor = Color.White.copy(alpha = 0.1f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape),
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomPadding),
        ) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (page.artUrl.isNotEmpty()) {
                        AsyncImage(
                            model = page.artUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(184.dp)
                                .clip(RoundedCornerShape(18.dp)),
                        )
                        Spacer(Modifier.height(14.dp))
                    }
                    Text(
                        page.title,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold,
                        color = MystifyPalette.TextPrimary,
                        textAlign = TextAlign.Center,
                    )
                    if (page.subtitle.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(page.subtitle, fontSize = 13.sp, color = MystifyPalette.TextSecondary)
                    }
                    Spacer(Modifier.height(16.dp))
                    if (page.tracks.isNotEmpty()) {
                        Button(
                            onClick = { onPlayIndex(0, orderedUris) },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MystifyPalette.Lavender,
                                contentColor = Color(0xFF1A1430),
                            ),
                            modifier = Modifier.height(46.dp),
                        ) {
                            Icon(Icons.Filled.PlayArrow, null)
                            Spacer(Modifier.width(6.dp))
                            Text("Play", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            if (sortedTracks.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Box {
                            Row(
                                modifier = Modifier
                                    .glassSurface(corner = 50.dp, fill = MystifyPalette.GlassFillSubtle)
                                    .clickable { sortMenuOpen = true }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Sort, null, tint = MystifyPalette.Lavender, modifier = Modifier.size(16.dp))
                                Text(sort.label, fontSize = 12.sp, color = MystifyPalette.TextPrimary, fontWeight = FontWeight.Medium)
                            }
                            DropdownMenu(
                                expanded = sortMenuOpen,
                                onDismissRequest = { sortMenuOpen = false },
                                containerColor = Color(0xFF1F1E2A),
                            ) {
                                PlaylistSort.entries.forEach { option ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                option.label,
                                                color = if (option == sort) MystifyPalette.Lavender else MystifyPalette.TextPrimary,
                                                fontWeight = if (option == sort) FontWeight.SemiBold else FontWeight.Normal,
                                            )
                                        },
                                        onClick = {
                                            sortMenuOpen = false
                                            val defaultAsc = option != PlaylistSort.PLAYCOUNT && option != PlaylistSort.ADDED
                                            onSortChange(option, if (option == sort) !sortAsc else defaultAsc)
                                        },
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = { onSortChange(sort, !sortAsc) },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                if (sortAsc) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                                contentDescription = "Sort direction",
                                tint = MystifyPalette.Lavender,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
            itemsIndexed(sortedTracks) { index, track ->
                TrackRow(
                    track = track,
                    isActive = track.uri == currentTrackUri,
                    isLiked = likedMap[track.uri] == true,
                    onClick = { onPlayIndex(index, orderedUris) },
                    onToggleLike = { onToggleLike(track.uri) },
                    onAddToPlaylist = { onAddToPlaylist(track.uri) },
                    onQueueNext = { onQueueTrack(track.uri, true) },
                    onQueueLast = { onQueueTrack(track.uri, false) },
                    onRemoveFromPlaylist = if (page.canEdit && track.uid.isNotEmpty()) {
                        { onRemoveTrack(track) }
                    } else null,
                    isDownloaded = downloadedMap[track.uri] ?: track.downloaded,
                )
            }
        }
    }
}

@Composable
private fun SearchScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    filter: String,
    onFilterChange: (String) -> Unit,
    onSearch: () -> Unit,
    result: SearchResult?,
    loading: Boolean,
    currentTrackUri: String,
    likedMap: Map<String, Boolean>,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onPlayTrack: (TrackItem) -> Unit,
    onToggleLike: (String) -> Unit,
    onAddToPlaylist: (String) -> Unit,
    onQueueTrack: (String, Boolean) -> Unit,
    onOpenItem: (LibraryItem) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Text(
            "Search",
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = MystifyPalette.TextPrimary,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
        )
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text("Track, artist, album...", color = MystifyPalette.TextSecondary) },
            singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, null, tint = MystifyPalette.TextSecondary) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            shape = RoundedCornerShape(24.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MystifyPalette.GlassFillStrong,
                unfocusedContainerColor = MystifyPalette.GlassFill,
                focusedBorderColor = MystifyPalette.Lavender.copy(alpha = 0.7f),
                unfocusedBorderColor = MystifyPalette.GlassBorder,
                focusedTextColor = MystifyPalette.TextPrimary,
                unfocusedTextColor = MystifyPalette.TextPrimary,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
        )
        Spacer(Modifier.height(10.dp))

        // Search category filter pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChipPill("All", filter == "all") { onFilterChange("all") }
            FilterChipPill("Tracks", filter == "tracks") { onFilterChange("tracks") }
            FilterChipPill("Artists", filter == "artists") { onFilterChange("artists") }
            FilterChipPill("Albums", filter == "albums") { onFilterChange("albums") }
            FilterChipPill("Playlists", filter == "playlists") { onFilterChange("playlists") }
        }
        Spacer(Modifier.height(8.dp))

        when {
            loading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MystifyPalette.Lavender)
            }
            result == null -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Type a query and press Search", color = MystifyPalette.TextSecondary)
            }
            !result.ok -> Text(result.error, color = MystifyPalette.Danger, modifier = Modifier.padding(18.dp))
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomPadding),
            ) {
                if ((filter == "all" || filter == "tracks") && result.tracks.isNotEmpty()) {
                    item { SectionHeader("Tracks") }
                    items(if (filter == "tracks") result.tracks else result.tracks.take(15)) { track ->
                        TrackRow(
                            track = track,
                            isActive = track.uri == currentTrackUri,
                            isLiked = likedMap[track.uri] == true,
                            onClick = { onPlayTrack(track) },
                            onToggleLike = { onToggleLike(track.uri) },
                            onAddToPlaylist = { onAddToPlaylist(track.uri) },
                            onQueueNext = { onQueueTrack(track.uri, true) },
                            onQueueLast = { onQueueTrack(track.uri, false) },
                            onRemoveFromPlaylist = null,
                        )
                    }
                }
                if ((filter == "all" || filter == "artists") && result.artists.isNotEmpty()) {
                    item { SectionHeader("Artists") }
                    items(if (filter == "artists") result.artists else result.artists.take(5)) { item ->
                        Box(Modifier.padding(horizontal = 14.dp, vertical = 3.dp)) {
                            LibraryRow(item = item, onClick = { onOpenItem(item) })
                        }
                    }
                }
                if ((filter == "all" || filter == "albums") && result.albums.isNotEmpty()) {
                    item { SectionHeader("Albums") }
                    items(if (filter == "albums") result.albums else result.albums.take(6)) { item ->
                        Box(Modifier.padding(horizontal = 14.dp, vertical = 3.dp)) {
                            LibraryRow(item = item, onClick = { onOpenItem(item) })
                        }
                    }
                }
                if ((filter == "all" || filter == "playlists") && result.playlists.isNotEmpty()) {
                    item { SectionHeader("Playlists") }
                    items(if (filter == "playlists") result.playlists else result.playlists.take(6)) { item ->
                        Box(Modifier.padding(horizontal = 14.dp, vertical = 3.dp)) {
                            LibraryRow(item = item, onClick = { onOpenItem(item) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        title,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        color = MystifyPalette.TextPrimary,
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
    )
}

@Composable
private fun TrackRow(
    track: TrackItem,
    isActive: Boolean,
    isLiked: Boolean,
    onClick: () -> Unit,
    onToggleLike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onQueueNext: () -> Unit,
    onQueueLast: () -> Unit,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    isDownloaded: Boolean = track.downloaded,
) {
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(MystifyPalette.GlassFillStrong),
            contentAlignment = Alignment.Center,
        ) {
            if (track.artUrl.isNotEmpty()) {
                AsyncImage(
                    model = track.artUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(Icons.Filled.MusicNote, null, tint = MystifyPalette.TextSecondary)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                track.title,
                fontSize = 15.sp,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isActive) MystifyPalette.Lavender else MystifyPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isDownloaded) {
                    Icon(
                        Icons.Filled.ArrowCircleDown,
                        contentDescription = "Downloaded offline",
                        tint = Color(0xFF4ADE80),
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    track.artist,
                    fontSize = 12.sp,
                    color = MystifyPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            formatMs(track.durationMs),
            fontSize = 11.sp,
            color = MystifyPalette.TextSecondary,
        )
        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Filled.MoreVert, contentDescription = "More", tint = MystifyPalette.TextSecondary, modifier = Modifier.size(20.dp))
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = Color(0xFF1F1E2A),
            ) {
                DropdownMenuItem(
                    text = { Text(if (isLiked) "Remove like" else "Like", color = MystifyPalette.TextPrimary) },
                    leadingIcon = {
                        Icon(
                            if (isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            null,
                            tint = if (isLiked) MystifyPalette.Rose else MystifyPalette.TextSecondary,
                        )
                    },
                    onClick = {
                        menuOpen = false
                        onToggleLike()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Add to playlist", color = MystifyPalette.TextPrimary) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, tint = MystifyPalette.Lavender) },
                    onClick = {
                        menuOpen = false
                        onAddToPlaylist()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Play next", color = MystifyPalette.TextPrimary) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistPlay, null, tint = MystifyPalette.TextSecondary) },
                    onClick = {
                        menuOpen = false
                        onQueueNext()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Add to queue", color = MystifyPalette.TextPrimary) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, tint = MystifyPalette.TextSecondary) },
                    onClick = {
                        menuOpen = false
                        onQueueLast()
                    },
                )
                if (onRemoveFromPlaylist != null) {
                    DropdownMenuItem(
                        text = { Text("Remove from playlist", color = MystifyPalette.Danger) },
                        leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MystifyPalette.Danger) },
                        onClick = {
                            menuOpen = false
                            onRemoveFromPlaylist()
                        },
                    )
                }
            }
        }
    }
}
