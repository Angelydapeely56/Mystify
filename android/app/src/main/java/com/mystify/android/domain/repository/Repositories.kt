package com.mystify.android.domain.repository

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
import com.mystify.android.domain.model.PlaylistDetail
import com.mystify.android.domain.model.PlaylistSummary
import com.mystify.android.domain.model.QueueState
import com.mystify.android.domain.model.RepeatMode
import com.mystify.android.domain.model.SearchResults
import com.mystify.android.domain.model.Track
import com.mystify.android.domain.model.UserProfile
import kotlinx.coroutines.flow.StateFlow

interface AuthRepository {
    val authState: StateFlow<AuthState>
    suspend fun restoreSession(): AppResult<Unit>
    fun buildAuthorizeUrl(clientId: String): AppResult<String>
    suspend fun handleCallbackUri(uri: String): AppResult<UserProfile>
    suspend fun startDeviceLogin(): AppResult<DeviceAuthPrompt> =
        AppResult.Error(AppError.Unknown("Device login is not supported in this build"))
    suspend fun pollDeviceLogin(): AppResult<UserProfile> =
        AppResult.Error(AppError.Unknown("Device login is not supported in this build"))
    suspend fun validAccessToken(): AppResult<String>
    suspend fun signOut()
    fun configuredClientId(): String
    suspend fun setCustomClientId(clientId: String)
}

interface CatalogRepository {
    suspend fun currentUser(): AppResult<UserProfile>
    suspend fun homeShelves(): AppResult<List<HomeShelf>>
    suspend fun newReleases(): AppResult<List<AlbumSummary>>
    suspend fun search(query: String, limit: Int = 20): AppResult<SearchResults>
    suspend fun album(id: String): AppResult<AlbumDetail>
    suspend fun artist(id: String): AppResult<ArtistDetail>
    suspend fun followArtist(id: String, follow: Boolean): AppResult<Unit>
    suspend fun saveAlbum(id: String, save: Boolean): AppResult<Unit>
}

interface LibraryRepository {
    suspend fun playlists(limit: Int = 50, offset: Int = 0): AppResult<List<PlaylistSummary>>
    suspend fun playlist(id: String): AppResult<PlaylistDetail>
    suspend fun createPlaylist(
        name: String,
        description: String = "",
        isPublic: Boolean = false
    ): AppResult<PlaylistSummary>
    suspend fun updatePlaylistDetails(
        playlistId: String,
        name: String,
        description: String
    ): AppResult<Unit> = AppResult.Error(AppError.Unknown("Playlist editing is unavailable"))
    suspend fun addTracksToPlaylist(playlistId: String, trackUris: List<String>): AppResult<Unit>
    suspend fun removeTracksFromPlaylist(playlistId: String, trackUris: List<String>): AppResult<Unit>
    suspend fun likedTracks(limit: Int = 50, offset: Int = 0): AppResult<List<Track>>
    suspend fun savedAlbums(limit: Int = 50, offset: Int = 0): AppResult<List<AlbumSummary>>
    suspend fun followedArtists(limit: Int = 50): AppResult<List<ArtistSummary>>
    suspend fun areTracksLiked(trackIds: List<String>): AppResult<Map<String, Boolean>>
    suspend fun setTrackLiked(trackId: String, liked: Boolean): AppResult<Unit>
}

interface PlaybackRepository {
    suspend fun playbackState(): AppResult<PlaybackState?>
    suspend fun queue(): AppResult<QueueState>
    suspend fun devices(): AppResult<List<Device>>
    suspend fun transferPlayback(deviceId: String, play: Boolean = true): AppResult<Unit>
    suspend fun play(
        contextUri: String? = null,
        uris: List<String>? = null,
        offsetUri: String? = null,
        positionMs: Long = 0L,
        deviceId: String? = null
    ): AppResult<Unit>
    suspend fun pause(deviceId: String? = null): AppResult<Unit>
    suspend fun next(deviceId: String? = null): AppResult<Unit>
    suspend fun previous(deviceId: String? = null): AppResult<Unit>
    suspend fun seek(positionMs: Long, deviceId: String? = null): AppResult<Unit>
    suspend fun setShuffle(enabled: Boolean, deviceId: String? = null): AppResult<Unit>
    suspend fun setRepeat(mode: RepeatMode, deviceId: String? = null): AppResult<Unit>
    suspend fun setVolume(percent: Int, deviceId: String? = null): AppResult<Unit>
    suspend fun addToQueue(uri: String, deviceId: String? = null): AppResult<Unit>
}

interface LyricsRepository {
    suspend fun lyrics(track: Track): AppResult<Lyrics>
}

interface LocalAudioRepository {
    suspend fun scanLocalTracks(): AppResult<List<Track>>
}

interface SettingsRepository {
    val settings: StateFlow<AppSettings>
    suspend fun update(transform: (AppSettings) -> AppSettings)
}
