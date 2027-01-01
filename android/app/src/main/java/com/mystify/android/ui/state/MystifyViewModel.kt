package com.mystify.android.ui.state

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.mystify.android.domain.AppContainer
import com.mystify.android.domain.model.AlbumDetail
import com.mystify.android.domain.model.AlbumSummary
import com.mystify.android.domain.model.AppError
import com.mystify.android.domain.model.AppResult
import com.mystify.android.domain.model.AppSettings
import com.mystify.android.domain.model.ArtistDetail
import com.mystify.android.domain.model.ArtistSummary
import com.mystify.android.domain.model.AuthState
import com.mystify.android.domain.model.Device
import com.mystify.android.domain.model.DeviceAuthPrompt
import com.mystify.android.domain.model.HomeShelf
import com.mystify.android.domain.model.Lyrics
import com.mystify.android.domain.model.PlaybackState
import com.mystify.android.domain.model.PlaylistCustomization
import com.mystify.android.domain.model.PlaylistDetail
import com.mystify.android.domain.model.PlaylistSummary
import com.mystify.android.domain.model.ProfileCustomization
import com.mystify.android.domain.model.QueueState
import com.mystify.android.domain.model.RepeatMode
import com.mystify.android.domain.model.SearchResults
import com.mystify.android.domain.model.Track
import com.mystify.android.domain.model.UserProfile
import com.mystify.android.widget.MystifyWidgetBridge
import com.mystify.android.widget.WidgetCommand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class MystifyUiState(
    val offlineGuestMode: Boolean = false,
    val configuredClientId: String = "",
    val devicePrompt: DeviceAuthPrompt? = null,
    val homeShelves: List<HomeShelf> = emptyList(),
    val newReleases: List<AlbumSummary> = emptyList(),
    val homeLoading: Boolean = false,
    val homeError: String? = null,
    val searchQuery: String = "",
    val searchResults: SearchResults? = null,
    val searchLoading: Boolean = false,
    val searchError: String? = null,
    val playlists: List<PlaylistSummary> = emptyList(),
    val savedAlbums: List<AlbumSummary> = emptyList(),
    val followedArtists: List<ArtistSummary> = emptyList(),
    val likedTracks: List<Track> = emptyList(),
    val libraryLoading: Boolean = false,
    val libraryError: String? = null,
    val activePlaylist: PlaylistDetail? = null,
    val activePlaylistLoading: Boolean = false,
    val activePlaylistError: String? = null,
    val activeAlbum: AlbumDetail? = null,
    val activeAlbumLoading: Boolean = false,
    val activeAlbumError: String? = null,
    val activeArtist: ArtistDetail? = null,
    val activeArtistLoading: Boolean = false,
    val activeArtistError: String? = null,
    val localTracks: List<Track> = emptyList(),
    val localLoading: Boolean = false,
    val localError: String? = null,
    val playback: PlaybackState = PlaybackState(),
    val queue: QueueState = QueueState(),
    val queueLoading: Boolean = false,
    val devices: List<Device> = emptyList(),
    val devicesLoading: Boolean = false,
    val devicesError: String? = null,
    val lyrics: Lyrics? = null,
    val lyricsLoading: Boolean = false,
    val lyricsError: String? = null,
    val lyricOffsetMs: Long = 0L,
    val snackbarMessage: String? = null,
    val pendingAuthorizeUrl: String? = null,
    val pendingSpotifyDeepLink: String? = null
)

class MystifyViewModel(
    private val appContext: Context,
    private val container: AppContainer
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        MystifyUiState(
            configuredClientId = container.authRepository.configuredClientId()
        )
    )
    val uiState: StateFlow<MystifyUiState> = _uiState.asStateFlow()

    val authState: StateFlow<AuthState> = container.authRepository.authState
    val settings: StateFlow<AppSettings> = container.settingsRepository.settings

    private var searchJob: Job? = null
    private var pollingJob: Job? = null
    private var devicePollJob: Job? = null
    private var lyricsJob: Job? = null
    private var localPlaylist: List<Track> = emptyList()
    private var localIndex: Int = -1
    private var exoPlayer: ExoPlayer? = null

    init {
        MystifyWidgetBridge.commandListener = { command ->
            when (command) {
                WidgetCommand.PLAY_PAUSE -> togglePlayPause()
                WidgetCommand.NEXT -> nextTrack()
                WidgetCommand.PREVIOUS -> previousTrack()
            }
        }
        viewModelScope.launch {
            container.authRepository.restoreSession()
        }
        viewModelScope.launch {
            _uiState
                .map { state ->
                    val track = state.playback.currentTrack ?: return@map null
                    val deviceLabel = if (state.playback.isLocalPlayback) {
                        "Local"
                    } else {
                        state.playback.activeDevice?.name.orEmpty()
                    }
                    val subtitle = if (deviceLabel.isNotBlank()) {
                        "${track.artistLine} · $deviceLabel"
                    } else {
                        track.artistLine
                    }
                    Triple(track.name, subtitle, state.playback.isPlaying)
                }
                .distinctUntilChanged()
                .flowOn(Dispatchers.Default)
                .collect { snapshot ->
                    if (snapshot != null) {
                        launch(Dispatchers.IO) {
                            MystifyWidgetBridge.saveAndUpdate(
                                context = appContext,
                                title = snapshot.first,
                                subtitle = snapshot.second,
                                isPlaying = snapshot.third
                            )
                        }
                    }
                }
        }
        viewModelScope.launch {
            authState.collect { state ->
                if (state is AuthState.SignedIn) {
                    _uiState.update { it.copy(offlineGuestMode = false, devicePrompt = null) }
                    refreshHome()
                    refreshLibrary()
                    refreshDevices()
                    startPlaybackPolling()
                } else if (state is AuthState.SignedOut) {
                    pollingJob?.cancel()
                }
            }
        }
        viewModelScope.launch {
            settings
                .map { it.lyricOffsetMs }
                .distinctUntilChanged()
                .collect { offset ->
                    _uiState.update { it.copy(lyricOffsetMs = offset) }
                }
        }
    }

    private fun ensurePlayer(): ExoPlayer {
        exoPlayer?.let { return it }
        return ExoPlayer.Builder(appContext).build().also { player ->
            player.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (_uiState.value.playback.isLocalPlayback) {
                        _uiState.update {
                            it.copy(playback = it.playback.copy(isPlaying = isPlaying))
                        }
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED && _uiState.value.playback.isLocalPlayback) {
                        nextTrack()
                    }
                }
            })
            exoPlayer = player
        }
    }

    fun consumeAuthorizeUrl() {
        _uiState.update { it.copy(pendingAuthorizeUrl = null) }
    }

    fun consumeSpotifyDeepLink() {
        _uiState.update { it.copy(pendingSpotifyDeepLink = null) }
    }

    fun handleSpotifyUri(uri: String) {
        if (!uri.startsWith("spotify:")) return
        _uiState.update { it.copy(pendingSpotifyDeepLink = uri) }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun enterOfflineGuestMode() {
        _uiState.update { it.copy(offlineGuestMode = true) }
    }

    fun exitOfflineGuestMode() {
        _uiState.update { it.copy(offlineGuestMode = false) }
    }

    fun saveClientId(clientId: String) {
        viewModelScope.launch {
            container.authRepository.setCustomClientId(clientId)
            _uiState.update {
                it.copy(
                    configuredClientId = container.authRepository.configuredClientId(),
                    snackbarMessage = if (clientId.isNotBlank()) "Client ID saved" else "Client ID cleared"
                )
            }
        }
    }

    fun beginPkceLogin() {
        val clientId = _uiState.value.configuredClientId.ifBlank {
            container.authRepository.configuredClientId()
        }
        when (val result = container.authRepository.buildAuthorizeUrl(clientId)) {
            is AppResult.Success -> _uiState.update { it.copy(pendingAuthorizeUrl = result.value) }
            is AppResult.Error -> _uiState.update { it.copy(snackbarMessage = result.error.message) }
        }
    }

    fun handleCallbackUri(uri: String) {
        viewModelScope.launch {
            when (val result = container.authRepository.handleCallbackUri(uri)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(snackbarMessage = "Signed in as ${result.value.displayName}")
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(snackbarMessage = result.error.message)
                }
            }
        }
    }

    fun startDeviceLogin() {
        devicePollJob?.cancel()
        viewModelScope.launch {
            when (val prompt = container.authRepository.startDeviceLogin()) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            devicePrompt = prompt.value,
                            pendingAuthorizeUrl = prompt.value.verificationUriComplete
                        )
                    }
                    devicePollJob = viewModelScope.launch {
                        val intervalMs = (prompt.value.intervalSeconds.coerceAtLeast(3L)) * 1000L
                        val deadline = System.currentTimeMillis() + prompt.value.expiresInSeconds * 1000L
                        while (isActive && System.currentTimeMillis() < deadline) {
                            delay(intervalMs)
                            when (val poll = container.authRepository.pollDeviceLogin()) {
                                is AppResult.Success -> {
                                    _uiState.update {
                                        it.copy(
                                            devicePrompt = null,
                                            snackbarMessage = "Signed in as ${poll.value.displayName}"
                                        )
                                    }
                                    return@launch
                                }
                                is AppResult.Error -> {
                                    if (poll.error !is AppError.Api || poll.error.statusCode != 202) {
                                        // Stop polling only on non-pending errors
                                        if (!poll.error.message.contains("pending", ignoreCase = true) &&
                                            !poll.error.message.contains("slow_down", ignoreCase = true)
                                        ) {
                                            _uiState.update { it.copy(snackbarMessage = poll.error.message) }
                                            return@launch
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(snackbarMessage = prompt.error.message)
                }
            }
        }
    }

    fun signOut() {
        pollingJob?.cancel()
        devicePollJob?.cancel()
        lyricsJob?.cancel()
        exoPlayer?.stop()
        exoPlayer?.clearMediaItems()
        viewModelScope.launch(Dispatchers.IO) {
            MystifyWidgetBridge.clear(appContext)
        }
        viewModelScope.launch {
            container.authRepository.signOut()
            _uiState.update {
                MystifyUiState(
                    configuredClientId = container.authRepository.configuredClientId(),
                    localTracks = it.localTracks
                )
            }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            container.settingsRepository.update(transform)
        }
    }

    fun saveProfileCustomization(customization: ProfileCustomization) {
        updateSettings { it.copy(profileCustomization = customization) }
        _uiState.update { it.copy(snackbarMessage = "Profile saved") }
    }

    fun togglePinPlaylist(playlistId: String) {
        updateSettings { current ->
            val pins = current.profileCustomization.pinnedPlaylistIds
            val nextPins = if (playlistId in pins) pins - playlistId else (pins + playlistId).distinct()
            current.copy(profileCustomization = current.profileCustomization.copy(pinnedPlaylistIds = nextPins))
        }
    }

    fun updatePlaylistDetailsAndCustomization(
        playlistId: String,
        name: String,
        description: String,
        customization: PlaylistCustomization
    ) {
        val previousActive = _uiState.value.activePlaylist
        val previousPlaylists = _uiState.value.playlists
        updateSettings { current ->
            current.copy(
                playlistCustomizations = current.playlistCustomizations + (playlistId to customization)
            )
        }
        _uiState.update { state ->
            state.copy(
                activePlaylist = state.activePlaylist?.let { detail ->
                    if (detail.summary.id == playlistId) {
                        detail.copy(summary = detail.summary.copy(name = name, description = description))
                    } else detail
                },
                playlists = state.playlists.map { pl ->
                    if (pl.id == playlistId) pl.copy(name = name, description = description) else pl
                }
            )
        }
        viewModelScope.launch {
            val res = container.libraryRepository.updatePlaylistDetails(playlistId, name, description)
            _uiState.update { state ->
                when (res) {
                    is AppResult.Success -> state.copy(snackbarMessage = "Playlist updated")
                    is AppResult.Error -> state.copy(
                        activePlaylist = previousActive?.takeIf { it.summary.id == playlistId } ?: state.activePlaylist,
                        playlists = previousPlaylists,
                        snackbarMessage = "Saved local style; Spotify update failed (${res.error.message})"
                    )
                }
            }
        }
    }

    fun refreshHome() {
        if (settings.value.offlineMode) return
        viewModelScope.launch {
            _uiState.update { it.copy(homeLoading = true, homeError = null) }
            val shelvesRes = container.catalogRepository.homeShelves()
            val newRes = container.catalogRepository.newReleases()
            _uiState.update { state ->
                state.copy(
                    homeShelves = (shelvesRes as? AppResult.Success)?.value ?: state.homeShelves,
                    newReleases = (newRes as? AppResult.Success)?.value ?: state.newReleases,
                    homeLoading = false,
                    homeError = (shelvesRes as? AppResult.Error)?.error?.message
                        ?: (newRes as? AppResult.Error)?.error?.message
                )
            }
        }
    }

    fun onSearchQueryChange(query: String) {
        _uiState.update { it.copy(searchQuery = query, searchError = null) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _uiState.update { it.copy(searchResults = null, searchLoading = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(320L)
            _uiState.update { it.copy(searchLoading = true, searchError = null) }
            when (val res = container.catalogRepository.search(query.trim())) {
                is AppResult.Success -> _uiState.update {
                    it.copy(searchResults = res.value, searchLoading = false)
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(searchLoading = false, searchError = res.error.message)
                }
            }
        }
    }

    fun refreshLibrary() {
        if (settings.value.offlineMode) return
        viewModelScope.launch {
            _uiState.update { it.copy(libraryLoading = true, libraryError = null) }
            val plRes = container.libraryRepository.playlists()
            val alRes = container.libraryRepository.savedAlbums()
            val arRes = container.libraryRepository.followedArtists()
            val likedRes = container.libraryRepository.likedTracks()
            _uiState.update { state ->
                state.copy(
                    playlists = (plRes as? AppResult.Success)?.value ?: state.playlists,
                    savedAlbums = (alRes as? AppResult.Success)?.value ?: state.savedAlbums,
                    followedArtists = (arRes as? AppResult.Success)?.value ?: state.followedArtists,
                    likedTracks = (likedRes as? AppResult.Success)?.value ?: state.likedTracks,
                    libraryLoading = false,
                    libraryError = (plRes as? AppResult.Error)?.error?.message
                )
            }
        }
    }

    fun createPlaylist(name: String, description: String) {
        viewModelScope.launch {
            when (val res = container.libraryRepository.createPlaylist(name, description)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            playlists = listOf(res.value) + it.playlists,
                            snackbarMessage = "Created \"${res.value.name}\""
                        )
                    }
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(snackbarMessage = res.error.message)
                }
            }
        }
    }

    fun addTrackToPlaylist(playlistId: String, track: Track) {
        viewModelScope.launch {
            when (val res = container.libraryRepository.addTracksToPlaylist(playlistId, listOf(track.uri))) {
                is AppResult.Success -> _uiState.update {
                    it.copy(snackbarMessage = "Added \"${track.name}\" to playlist")
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(snackbarMessage = res.error.message)
                }
            }
        }
    }

    fun removeTrackFromPlaylist(playlistId: String, track: Track) {
        viewModelScope.launch {
            when (val res = container.libraryRepository.removeTracksFromPlaylist(playlistId, listOf(track.uri))) {
                is AppResult.Success -> {
                    _uiState.update { state ->
                        val updated = state.activePlaylist?.let { detail ->
                            if (detail.summary.id == playlistId) {
                                detail.copy(tracks = detail.tracks.filterNot { it.uri == track.uri })
                            } else detail
                        }
                        state.copy(
                            activePlaylist = updated,
                            snackbarMessage = "Removed \"${track.name}\""
                        )
                    }
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(snackbarMessage = res.error.message)
                }
            }
        }
    }

    fun loadPlaylist(id: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(activePlaylistLoading = true, activePlaylistError = null) }
            when (val res = container.libraryRepository.playlist(id)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(activePlaylist = res.value, activePlaylistLoading = false)
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(activePlaylistLoading = false, activePlaylistError = res.error.message)
                }
            }
        }
    }

    fun loadAlbum(id: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(activeAlbumLoading = true, activeAlbumError = null) }
            when (val res = container.catalogRepository.album(id)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(activeAlbum = res.value, activeAlbumLoading = false)
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(activeAlbumLoading = false, activeAlbumError = res.error.message)
                }
            }
        }
    }

    fun toggleSaveActiveAlbum() {
        val album = _uiState.value.activeAlbum ?: return
        val newSaved = !album.isSaved
        viewModelScope.launch {
            when (val res = container.catalogRepository.saveAlbum(album.summary.id, newSaved)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(activeAlbum = album.copy(isSaved = newSaved))
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(snackbarMessage = res.error.message)
                }
            }
        }
    }

    fun loadArtist(id: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(activeArtistLoading = true, activeArtistError = null) }
            when (val res = container.catalogRepository.artist(id)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(activeArtist = res.value, activeArtistLoading = false)
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(activeArtistLoading = false, activeArtistError = res.error.message)
                }
            }
        }
    }

    fun toggleFollowActiveArtist() {
        val artist = _uiState.value.activeArtist ?: return
        val newFollow = !artist.isFollowing
        viewModelScope.launch {
            when (val res = container.catalogRepository.followArtist(artist.id, newFollow)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(activeArtist = artist.copy(isFollowing = newFollow))
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(snackbarMessage = res.error.message)
                }
            }
        }
    }

    fun scanLocalTracks() {
        viewModelScope.launch {
            _uiState.update { it.copy(localLoading = true, localError = null) }
            when (val res = container.localAudioRepository.scanLocalTracks()) {
                is AppResult.Success -> {
                    localPlaylist = res.value
                    _uiState.update {
                        it.copy(
                            localTracks = res.value,
                            localLoading = false,
                            snackbarMessage = "Found ${res.value.size} local tracks"
                        )
                    }
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(localLoading = false, localError = res.error.message)
                }
            }
        }
    }

    fun playLocalTrack(track: Track) {
        val uri = track.localUri ?: return
        val player = ensurePlayer()
        localPlaylist = _uiState.value.localTracks.ifEmpty { listOf(track) }
        localIndex = localPlaylist.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        player.setMediaItem(MediaItem.fromUri(uri))
        player.prepare()
        player.play()
        _uiState.update {
            it.copy(
                playback = it.playback.copy(
                    isPlaying = true,
                    currentTrack = track,
                    progressMs = 0L,
                    durationMs = track.durationMs,
                    isLocalPlayback = true
                ),
                lyrics = null,
                lyricsError = null,
                lyricsLoading = false
            )
        }
        startPlaybackPolling()
    }

    fun selectLocalPhoneDevice() {
        _uiState.update {
            it.copy(
                playback = it.playback.copy(isLocalPlayback = true),
                snackbarMessage = "Switched to local audio playback"
            )
        }
    }

    fun playRemote(contextUri: String? = null, uris: List<String>? = null, offsetUri: String? = null, shuffle: Boolean = false) {
        exoPlayer?.pause()
        viewModelScope.launch {
            if (shuffle) {
                container.playbackRepository.setShuffle(true)
            }
            when (val res = container.playbackRepository.play(contextUri = contextUri, uris = uris, offsetUri = offsetUri)) {
                is AppResult.Success -> {
                    delay(350L)
                    refreshPlaybackState()
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(snackbarMessage = res.error.message)
                }
            }
        }
    }

    fun playTrack(track: Track, contextUri: String? = null) {
        if (track.isLocal) {
            playLocalTrack(track)
        } else {
            playRemote(
                contextUri = contextUri,
                uris = if (contextUri == null) listOf(track.uri) else null,
                offsetUri = if (contextUri != null) track.uri else null
            )
        }
    }

    fun togglePlayPause() {
        val current = _uiState.value.playback
        if (current.isLocalPlayback) {
            val player = exoPlayer ?: return
            if (player.isPlaying) player.pause() else player.play()
            return
        }
        viewModelScope.launch {
            val res = if (current.isPlaying) {
                container.playbackRepository.pause()
            } else {
                container.playbackRepository.play()
            }
            if (res is AppResult.Error) {
                _uiState.update { it.copy(snackbarMessage = res.error.message) }
            } else {
                _uiState.update { it.copy(playback = it.playback.copy(isPlaying = !current.isPlaying)) }
            }
        }
    }

    fun nextTrack() {
        val current = _uiState.value.playback
        if (current.isLocalPlayback && localPlaylist.isNotEmpty()) {
            localIndex = if (current.shuffleEnabled && localPlaylist.size > 1) {
                localPlaylist.indices.filter { it != localIndex }.random()
            } else {
                (localIndex + 1) % localPlaylist.size
            }
            playLocalTrack(localPlaylist[localIndex])
            return
        }
        viewModelScope.launch {
            when (val res = container.playbackRepository.next()) {
                is AppResult.Success -> {
                    delay(350L)
                    refreshPlaybackState()
                }
                is AppResult.Error -> _uiState.update { it.copy(snackbarMessage = res.error.message) }
            }
        }
    }

    fun previousTrack() {
        val current = _uiState.value.playback
        if (current.isLocalPlayback && localPlaylist.isNotEmpty()) {
            val player = exoPlayer
            if (player != null && player.currentPosition > 3000L) {
                player.seekTo(0L)
                return
            }
            localIndex = if (localIndex - 1 < 0) localPlaylist.lastIndex else localIndex - 1
            playLocalTrack(localPlaylist[localIndex])
            return
        }
        viewModelScope.launch {
            when (val res = container.playbackRepository.previous()) {
                is AppResult.Success -> {
                    delay(350L)
                    refreshPlaybackState()
                }
                is AppResult.Error -> _uiState.update { it.copy(snackbarMessage = res.error.message) }
            }
        }
    }

    fun seekTo(positionMs: Long) {
        val current = _uiState.value.playback
        if (current.isLocalPlayback) {
            exoPlayer?.seekTo(positionMs)
            _uiState.update { it.copy(playback = it.playback.copy(progressMs = positionMs)) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(playback = it.playback.copy(progressMs = positionMs)) }
            val res = container.playbackRepository.seek(positionMs)
            if (res is AppResult.Error) {
                _uiState.update { it.copy(snackbarMessage = res.error.message) }
            }
        }
    }

    fun toggleShuffle() {
        val previous = _uiState.value.playback.shuffleEnabled
        val newValue = !previous
        _uiState.update { it.copy(playback = it.playback.copy(shuffleEnabled = newValue)) }
        if (!_uiState.value.playback.isLocalPlayback) {
            viewModelScope.launch {
                val res = container.playbackRepository.setShuffle(newValue)
                if (res is AppResult.Error) {
                    _uiState.update {
                        it.copy(
                            playback = it.playback.copy(shuffleEnabled = previous),
                            snackbarMessage = res.error.message
                        )
                    }
                }
            }
        }
    }

    fun cycleRepeat() {
        val previous = _uiState.value.playback.repeatMode
        val next = previous.next()
        _uiState.update { it.copy(playback = it.playback.copy(repeatMode = next)) }
        if (!_uiState.value.playback.isLocalPlayback) {
            viewModelScope.launch {
                val res = container.playbackRepository.setRepeat(next)
                if (res is AppResult.Error) {
                    _uiState.update {
                        it.copy(
                            playback = it.playback.copy(repeatMode = previous),
                            snackbarMessage = res.error.message
                        )
                    }
                }
            }
        }
    }

    fun setVolume(percent: Int) {
        val previous = _uiState.value.playback.volumePercent
        _uiState.update { it.copy(playback = it.playback.copy(volumePercent = percent)) }
        viewModelScope.launch {
            val res = container.playbackRepository.setVolume(percent)
            if (res is AppResult.Error) {
                _uiState.update {
                    it.copy(
                        playback = it.playback.copy(volumePercent = previous),
                        snackbarMessage = res.error.message
                    )
                }
            }
        }
    }

    fun addToQueue(track: Track) {
        viewModelScope.launch {
            when (val res = container.playbackRepository.addToQueue(track.uri)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(snackbarMessage = "Queued \"${track.name}\"")
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(snackbarMessage = res.error.message)
                }
            }
        }
    }

    fun toggleLike(track: Track) {
        if (track.isLocal) return
        val newLiked = !track.isLiked
        viewModelScope.launch {
            when (val res = container.libraryRepository.setTrackLiked(track.id, newLiked)) {
                is AppResult.Success -> {
                    _uiState.update { state ->
                        val updatedCurrent = state.playback.currentTrack?.let {
                            if (it.id == track.id) it.copy(isLiked = newLiked) else it
                        }
                        state.copy(
                            playback = state.playback.copy(currentTrack = updatedCurrent),
                            activePlaylist = state.activePlaylist?.let { pl ->
                                pl.copy(tracks = pl.tracks.map { if (it.id == track.id) it.copy(isLiked = newLiked) else it })
                            },
                            activeAlbum = state.activeAlbum?.let { al ->
                                al.copy(tracks = al.tracks.map { if (it.id == track.id) it.copy(isLiked = newLiked) else it })
                            },
                            activeArtist = state.activeArtist?.let { ar ->
                                ar.copy(topTracks = ar.topTracks.map { if (it.id == track.id) it.copy(isLiked = newLiked) else it })
                            },
                            searchResults = state.searchResults?.let { sr ->
                                sr.copy(tracks = sr.tracks.map { if (it.id == track.id) it.copy(isLiked = newLiked) else it })
                            },
                            queue = state.queue.copy(
                                currentlyPlaying = state.queue.currentlyPlaying?.let {
                                    if (it.id == track.id) it.copy(isLiked = newLiked) else it
                                },
                                queue = state.queue.queue.map { if (it.id == track.id) it.copy(isLiked = newLiked) else it }
                            ),
                            likedTracks = if (newLiked) {
                                listOf(track.copy(isLiked = true)) + state.likedTracks.filterNot { it.id == track.id }
                            } else {
                                state.likedTracks.filterNot { it.id == track.id }
                            }
                        )
                    }
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(snackbarMessage = res.error.message)
                }
            }
        }
    }

    fun refreshQueue() {
        viewModelScope.launch {
            _uiState.update { it.copy(queueLoading = true) }
            when (val res = container.playbackRepository.queue()) {
                is AppResult.Success -> _uiState.update { it.copy(queue = res.value, queueLoading = false) }
                is AppResult.Error -> _uiState.update { it.copy(queueLoading = false, snackbarMessage = res.error.message) }
            }
        }
    }

    fun refreshDevices() {
        viewModelScope.launch {
            _uiState.update { it.copy(devicesLoading = true, devicesError = null) }
            when (val res = container.playbackRepository.devices()) {
                is AppResult.Success -> _uiState.update { it.copy(devices = res.value, devicesLoading = false) }
                is AppResult.Error -> _uiState.update { it.copy(devicesLoading = false, devicesError = res.error.message) }
            }
        }
    }

    fun transferToDevice(device: Device) {
        exoPlayer?.pause()
        viewModelScope.launch {
            when (val res = container.playbackRepository.transferPlayback(device.id, play = true)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            playback = it.playback.copy(isLocalPlayback = false, activeDevice = device),
                            snackbarMessage = "Playing on ${device.name}"
                        )
                    }
                    delay(400L)
                    refreshDevices()
                    refreshPlaybackState()
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(snackbarMessage = res.error.message)
                }
            }
        }
    }

    fun loadLyricsForCurrent() {
        val track = _uiState.value.playback.currentTrack ?: return
        loadLyricsFor(track)
    }

    private fun loadLyricsFor(track: Track) {
        lyricsJob?.cancel()
        if (track.isLocal) {
            _uiState.update { it.copy(lyrics = null, lyricsLoading = false, lyricsError = null) }
            return
        }
        lyricsJob = viewModelScope.launch {
            _uiState.update { it.copy(lyricsLoading = true, lyricsError = null) }
            when (val res = container.lyricsRepository.lyrics(track)) {
                is AppResult.Success -> _uiState.update { it.copy(lyrics = res.value, lyricsLoading = false) }
                is AppResult.Error -> _uiState.update { it.copy(lyricsLoading = false, lyricsError = res.error.message) }
            }
        }
    }

    fun adjustLyricOffset(deltaMs: Long) {
        val next = (_uiState.value.lyricOffsetMs + deltaMs).coerceIn(-10_000L, 10_000L)
        _uiState.update { it.copy(lyricOffsetMs = next) }
        updateSettings { it.copy(lyricOffsetMs = next) }
    }

    fun refreshPlaybackState() {
        if (_uiState.value.playback.isLocalPlayback) {
            val player = exoPlayer ?: return
            _uiState.update {
                it.copy(
                    playback = it.playback.copy(
                        isPlaying = player.isPlaying,
                        progressMs = player.currentPosition.coerceAtLeast(0L),
                        durationMs = player.duration.coerceAtLeast(it.playback.durationMs)
                    )
                )
            }
            return
        }
        viewModelScope.launch {
            when (val res = container.playbackRepository.playbackState()) {
                is AppResult.Success -> {
                    if (_uiState.value.playback.isLocalPlayback) return@launch
                    val incoming = res.value ?: return@launch
                    val previousTrackId = _uiState.value.playback.currentTrack?.id
                    _uiState.update { it.copy(playback = incoming) }
                    if (incoming.currentTrack != null && incoming.currentTrack.id != previousTrackId) {
                        loadLyricsFor(incoming.currentTrack)
                    }
                }
                is AppResult.Error -> Unit
            }
        }
    }

    private fun startPlaybackPolling() {
        pollingJob?.cancel()
        pollingJob = viewModelScope.launch {
            while (isActive) {
                refreshPlaybackState()
                delay(if (_uiState.value.playback.isLocalPlayback) 500L else 2500L)
            }
        }
    }

    override fun onCleared() {
        MystifyWidgetBridge.commandListener = null
        pollingJob?.cancel()
        devicePollJob?.cancel()
        lyricsJob?.cancel()
        exoPlayer?.release()
        exoPlayer = null
        super.onCleared()
    }

    class Factory(
        private val appContext: Context,
        private val container: AppContainer
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MystifyViewModel(appContext.applicationContext, container) as T
        }
    }
}
