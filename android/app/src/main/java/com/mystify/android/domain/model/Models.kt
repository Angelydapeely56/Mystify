package com.mystify.android.domain.model

import kotlinx.serialization.Serializable

sealed interface AppResult<out T> {
    data class Success<T>(val value: T) : AppResult<T>
    data class Error(val error: AppError) : AppResult<Nothing>
}

inline fun <T, R> AppResult<T>.map(transform: (T) -> R): AppResult<R> = when (this) {
    is AppResult.Success -> AppResult.Success(transform(value))
    is AppResult.Error -> this
}

fun <T> AppResult<T>.getOrNull(): T? = (this as? AppResult.Success)?.value

sealed class AppError(open val message: String) {
    data class Network(override val message: String = "No internet connection") : AppError(message)
    data class Unauthorized(override val message: String = "Please sign in again") : AppError(message)
    data class Forbidden(override val message: String = "Access denied by Spotify") : AppError(message)
    data class PremiumRequired(
        override val message: String = "Spotify Premium is required for remote playback control"
    ) : AppError(message)
    data class RateLimited(
        val retryAfterSeconds: Long = 2,
        override val message: String = "Rate limited by Spotify. Please try again shortly."
    ) : AppError(message)
    data class NotConfigured(
        override val message: String = "Add your Spotify Client ID in Settings or local.properties"
    ) : AppError(message)
    data class NoActiveDevice(
        override val message: String = "No active Spotify device found. Open Spotify on a device and pick it in Devices."
    ) : AppError(message)
    data class Api(val statusCode: Int, override val message: String) : AppError(message)
    data class Unknown(override val message: String = "Something went wrong") : AppError(message)
}

@Serializable
data class UserProfile(
    val id: String,
    val displayName: String,
    val email: String? = null,
    val imageUrl: String? = null,
    val country: String? = null,
    val product: String? = null
) {
    val isPremium: Boolean
        get() = product.equals("premium", ignoreCase = true)
}

@Serializable
data class StoredAuthSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMs: Long,
    val scope: String? = null,
    val userId: String? = null
)

sealed interface AuthState {
    data object Loading : AuthState
    data object SignedOut : AuthState
    data object AwaitingCallback : AuthState
    data class SignedIn(val profile: UserProfile) : AuthState
    data class Error(val error: AppError) : AuthState
}

@Serializable
data class DeviceAuthPrompt(
    val userCode: String,
    val verificationUri: String,
    val verificationUriComplete: String,
    val expiresInSeconds: Long,
    val intervalSeconds: Long
)

@Serializable
data class ArtistSummary(
    val id: String,
    val name: String,
    val uri: String,
    val imageUrl: String? = null
)

@Serializable
data class AlbumSummary(
    val id: String,
    val name: String,
    val uri: String,
    val artists: List<ArtistSummary> = emptyList(),
    val imageUrl: String? = null,
    val releaseDate: String? = null,
    val albumType: String = "album",
    val totalTracks: Int = 0
) {
    val artistLine: String
        get() = artists.joinToString(", ") { it.name }.ifBlank { "Unknown Artist" }
}

@Serializable
data class Track(
    val id: String,
    val name: String,
    val uri: String,
    val artists: List<ArtistSummary> = emptyList(),
    val albumName: String = "",
    val albumId: String? = null,
    val albumImageUrl: String? = null,
    val durationMs: Long = 0,
    val explicit: Boolean = false,
    val isLocal: Boolean = false,
    val localUri: String? = null,
    val isLiked: Boolean = false,
    val previewUrl: String? = null
) {
    val artistLine: String
        get() = artists.joinToString(", ") { it.name }.ifBlank { "Unknown Artist" }
}

@Serializable
data class AlbumDetail(
    val summary: AlbumSummary,
    val label: String? = null,
    val tracks: List<Track> = emptyList(),
    val isSaved: Boolean = false
)

@Serializable
data class ArtistDetail(
    val id: String,
    val name: String,
    val uri: String,
    val imageUrl: String? = null,
    val followers: Long = 0,
    val genres: List<String> = emptyList(),
    val topTracks: List<Track> = emptyList(),
    val albums: List<AlbumSummary> = emptyList(),
    val isFollowing: Boolean = false
)

@Serializable
data class PlaylistSummary(
    val id: String,
    val name: String,
    val description: String = "",
    val ownerName: String = "",
    val ownerId: String? = null,
    val imageUrl: String? = null,
    val trackCount: Int = 0,
    val isPublic: Boolean = false,
    val isCollaborative: Boolean = false
) {
    val uri: String
        get() = "spotify:playlist:$id"
}

@Serializable
data class PlaylistDetail(
    val summary: PlaylistSummary,
    val tracks: List<Track> = emptyList(),
    val snapshotId: String? = null
)

sealed interface ShelfItem {
    val id: String
    val title: String
    val subtitle: String
    val imageUrl: String?

    data class PlaylistItem(val playlist: PlaylistSummary) : ShelfItem {
        override val id: String get() = "playlist:${playlist.id}"
        override val title: String get() = playlist.name
        override val subtitle: String get() = playlist.ownerName.ifBlank { "${playlist.trackCount} songs" }
        override val imageUrl: String? get() = playlist.imageUrl
    }

    data class AlbumItem(val album: AlbumSummary) : ShelfItem {
        override val id: String get() = "album:${album.id}"
        override val title: String get() = album.name
        override val subtitle: String get() = album.artistLine
        override val imageUrl: String? get() = album.imageUrl
    }

    data class ArtistItem(val artist: ArtistSummary) : ShelfItem {
        override val id: String get() = "artist:${artist.id}"
        override val title: String get() = artist.name
        override val subtitle: String get() = "Artist"
        override val imageUrl: String? get() = artist.imageUrl
    }

    data class TrackItem(val track: Track) : ShelfItem {
        override val id: String get() = "track:${track.id}"
        override val title: String get() = track.name
        override val subtitle: String get() = track.artistLine
        override val imageUrl: String? get() = track.albumImageUrl
    }
}

data class HomeShelf(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val items: List<ShelfItem>
)

data class SearchResults(
    val query: String,
    val tracks: List<Track> = emptyList(),
    val artists: List<ArtistSummary> = emptyList(),
    val albums: List<AlbumSummary> = emptyList(),
    val playlists: List<PlaylistSummary> = emptyList()
) {
    val isEmpty: Boolean
        get() = tracks.isEmpty() && artists.isEmpty() && albums.isEmpty() && playlists.isEmpty()
}

@Serializable
enum class RepeatMode {
    OFF,
    CONTEXT,
    TRACK;

    fun next(): RepeatMode = when (this) {
        OFF -> CONTEXT
        CONTEXT -> TRACK
        TRACK -> OFF
    }
}

@Serializable
data class Device(
    val id: String,
    val name: String,
    val type: String,
    val isActive: Boolean = false,
    val isRestricted: Boolean = false,
    val volumePercent: Int? = null,
    val supportsVolume: Boolean = true
)

@Serializable
data class PlaybackState(
    val isPlaying: Boolean = false,
    val currentTrack: Track? = null,
    val progressMs: Long = 0,
    val durationMs: Long = 0,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val volumePercent: Int? = null,
    val activeDevice: Device? = null,
    val contextUri: String? = null,
    val isLocalPlayback: Boolean = false
)

@Serializable
data class QueueState(
    val currentlyPlaying: Track? = null,
    val queue: List<Track> = emptyList()
)

@Serializable
data class LyricSyllable(
    val startCharIndex: Int,
    val startMs: Long,
    val endMs: Long? = null
)

@Serializable
data class LyricLine(
    val startMs: Long,
    val endMs: Long? = null,
    val text: String,
    val syllables: List<LyricSyllable> = emptyList(),
    val isBackground: Boolean = false
)

@Serializable
enum class LyricsSyncType {
    WORD_SYNCED,
    LINE_SYNCED,
    UNSYNCED
}

@Serializable
data class Lyrics(
    val trackId: String,
    val syncType: LyricsSyncType,
    val lines: List<LyricLine>,
    val provider: String? = null,
    val isRtl: Boolean = false
)

@Serializable
enum class Skin {
    SPOTIFY,
    GLASS
}

@Serializable
enum class AudioQuality {
    AUTO,
    LOW,
    NORMAL,
    HIGH,
    VERY_HIGH,
    LOSSLESS
}

@Serializable
data class ProfileCustomization(
    val customDisplayName: String = "",
    val bio: String = "",
    val accentHex: String = "",
    val avatarUri: String = "",
    val pinnedPlaylistIds: List<String> = emptyList()
)

@Serializable
data class PlaylistCustomization(
    val accentHex: String = "",
    val moodTag: String = "",
    val bannerNote: String = ""
)

@Serializable
data class AppSettings(
    val skin: Skin = Skin.GLASS,
    val presetId: String = "default",
    val dynamicAccent: Boolean = true,
    val glassOpacity: Float = 0.72f,
    val lyricOffsetMs: Long = 0L,
    val audioQuality: AudioQuality = AudioQuality.AUTO,
    val keepQueueOnSwitch: Boolean = false,
    val offlineMode: Boolean = false,
    val customClientId: String = "",
    val profileCustomization: ProfileCustomization = ProfileCustomization(),
    val playlistCustomizations: Map<String, PlaylistCustomization> = emptyMap()
)
