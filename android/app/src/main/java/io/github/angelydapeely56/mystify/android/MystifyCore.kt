package io.github.angelydapeely56.mystify.android

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.TimeZone

data class DeviceCodeResult(
    val ok: Boolean,
    val deviceCode: String = "",
    val userCode: String = "",
    val verificationUri: String = "",
    val verificationUriComplete: String = "",
    val expiresIn: Long = 300,
    val interval: Long = 5,
    val error: String = "",
)

data class PollResult(
    val status: String,
    val username: String = "",
    val error: String = "",
)

data class LibraryItem(
    val uri: String,
    val kind: String,
    val name: String,
    val subtitle: String,
    val artUrl: String,
    val count: Long?,
    val color: Long = 0L,
    val playedAt: String = "",
    val addedAt: String = "",
    val pinned: Boolean = false,
)

data class TrackItem(
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val artUrl: String,
    val durationMs: Long,
    val playable: Boolean,
    val explicit: Boolean,
    val color: Long = 0L,
    val addedAt: String = "",
    val playcount: Long? = null,
    val uid: String = "",
    val downloaded: Boolean = false,
)

enum class LibrarySort(val key: String, val label: String) {
    RECENT("recent", "Recently played"),
    ADDED("added", "Recently added"),
    ALPHA("alpha", "Alphabetical"),
    CREATOR("creator", "Creator"),
    CUSTOM("custom", "Custom order");

    companion object {
        fun fromKey(k: String?): LibrarySort = entries.firstOrNull { it.key == k } ?: CUSTOM
    }
}

enum class PlaylistSort(val key: String, val label: String) {
    CUSTOM("custom", "Custom order"),
    TITLE("title", "Title"),
    ARTIST("artist", "Artist"),
    ALBUM("album", "Album"),
    PLAYCOUNT("playcount", "Plays"),
    ADDED("added", "Date added"),
    DURATION("duration", "Duration");

    companion object {
        fun fromKey(k: String?): PlaylistSort = entries.firstOrNull { it.key == k } ?: CUSTOM
    }
}

data class FriendActivityItem(
    val name: String,
    val avatarUrl: String,
    val trackUri: String,
    val trackTitle: String,
    val artist: String,
    val artUrl: String,
    val contextName: String,
    val contextUri: String,
    val timestampMs: Long,
    val listeningNow: Boolean,
    val age: String,
)

data class TracksPage(
    val ok: Boolean,
    val uri: String = "",
    val title: String = "",
    val subtitle: String = "",
    val description: String = "",
    val artUrl: String = "",
    val color: Long = 0L,
    val canEdit: Boolean = false,
    val tracks: List<TrackItem> = emptyList(),
    val error: String = "",
)

data class ArtistPageData(
    val ok: Boolean,
    val uri: String = "",
    val name: String = "",
    val bio: String = "",
    val monthlyListeners: Long = 0L,
    val followers: Long = 0L,
    val verified: Boolean = false,
    val artUrl: String = "",
    val headerUrl: String = "",
    val color: Long = 0L,
    val topTracks: List<TrackItem> = emptyList(),
    val albums: List<LibraryItem> = emptyList(),
    val singles: List<LibraryItem> = emptyList(),
    val compilations: List<LibraryItem> = emptyList(),
    val appearsOn: List<LibraryItem> = emptyList(),
    val error: String = "",
)

data class DownloadStatus(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val saved: Boolean = false,
    val waitingSec: Long = 0L,
    val error: String = "",
)

data class HomeChipItem(
    val id: String,
    val label: String,
)

data class HomeCardItem(
    val uri: String,
    val kind: String,
    val title: String,
    val subtitle: String,
    val artUrl: String,
    val color: Long = 0L,
    val round: Boolean = false,
    val trackUri: String = "",
)

data class HomeSectionItem(
    val title: String,
    val subtitle: String,
    val cards: List<HomeCardItem>,
)

data class HomeDataResult(
    val ok: Boolean,
    val greeting: String = "",
    val chips: List<HomeChipItem> = emptyList(),
    val sections: List<HomeSectionItem> = emptyList(),
    val error: String = "",
)

data class LyricSyllable(
    val startChar: Int,
    val startMs: Long,
    val endMs: Long?,
)

data class LyricLineItem(
    val startMs: Long,
    val endMs: Long?,
    val words: String,
    val syllables: List<LyricSyllable> = emptyList(),
)

data class LyricsResult(
    val ok: Boolean,
    val syncType: String = "",
    val provider: String = "",
    val lines: List<LyricLineItem> = emptyList(),
    val error: String = "",
)

data class QueueItem(
    val index: Int,
    val source: String,
    val uri: String,
    val title: String,
    val artist: String,
    val artUrl: String,
    val durationMs: Long,
)

data class QueueResult(
    val ok: Boolean,
    val contextLabel: String = "",
    val items: List<QueueItem> = emptyList(),
    val error: String = "",
)

data class SearchResult(
    val ok: Boolean,
    val tracks: List<TrackItem> = emptyList(),
    val playlists: List<LibraryItem> = emptyList(),
    val albums: List<LibraryItem> = emptyList(),
    val artists: List<LibraryItem> = emptyList(),
    val error: String = "",
)

data class PlaybackState(
    val hasTrack: Boolean = false,
    val uri: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artUrl: String = "",
    val color: Long = 0L,
    val formatLabel: String = "",
    val downloaded: Boolean = false,
    val queuedCount: Int = 0,
    val playing: Boolean = false,
    val paused: Boolean = false,
    val loading: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val volume: Float = 0.8f,
    val shuffle: Boolean = false,
    val repeat: String = "off",
    val abState: String = "off",
    val abStartMs: Long = 0L,
    val abEndMs: Long = 0L,
    val error: String = "",
)

data class AudioSettingsState(
    val qualityIndex: Int = 0,
    val normalization: Boolean = false,
    val gapless: Boolean = true,
    val crossfadeSec: Int = 0,
    val eqEnabled: Boolean = false,
    val eqProMode: Boolean = false,
    val eqGains: List<Float> = List(12) { 0f },
    val effectIndex: Int = 0,
    val pitchSemitones: Float = 0f,
)

object MystifyCore {
    init {
        System.loadLibrary("mystify_android")
    }

    private external fun nativeInit(dataDir: String, appContext: Context)
    private external fun nativeHasSession(): Boolean
    private external fun nativeGetUsername(): String
    private external fun nativeLogout()
    private external fun nativeStartDeviceLogin(): String
    private external fun nativePollDeviceLogin(deviceCode: String): String
    private external fun nativeLoadHome(facet: String, timeZone: String): String
    private external fun nativeLoadLibrary(): String
    private external fun nativeLoadTracks(uri: String): String
    private external fun nativeLoadArtist(uri: String): String
    private external fun nativeSearch(query: String): String
    private external fun nativeLoadLyrics(trackUri: String): String
    private external fun nativeAreLiked(urisJson: String): String
    private external fun nativeSetLiked(trackUri: String, liked: Boolean): String
    private external fun nativeAddToPlaylist(playlistUri: String, trackUri: String): String
    private external fun nativeRemoveFromPlaylist(playlistUri: String, uid: String): String
    private external fun nativeCreatePlaylist(name: String): String
    private external fun nativeRenamePlaylist(playlistUri: String, name: String, description: String): String
    private external fun nativeDeletePlaylist(playlistUri: String): String
    private external fun nativePlayContext(contextUri: String, label: String, startIndex: Int, orderedUrisJson: String): String
    private external fun nativeLoadFriends(): String
    private external fun nativeLoadNewReleases(sinceIso: String): String
    private external fun nativePlayTrack(trackUri: String): String
    private external fun nativeQueueTrack(trackUri: String, playNext: Boolean): String
    private external fun nativeGetQueue(): String
    private external fun nativePlayUpcoming(index: Int)
    private external fun nativeRemoveUpcoming(index: Int)
    private external fun nativeSetAudioQuality(index: Int)
    private external fun nativeSetNormalization(enabled: Boolean)
    private external fun nativeSetTransitions(gapless: Boolean, crossfadeMs: Long)
    private external fun nativeSetEq(enabled: Boolean, gainsJson: String, effectIndex: Int, pitchSemitones: Float)
    private external fun nativeSetAbRepeat(action: Int)
    private external fun nativeSleepAtEnd(enabled: Boolean)
    private external fun nativeStartDownloadPlaylist(uri: String): String
    private external fun nativeCancelDownload(uri: String)
    private external fun nativeGetDownloadStatus(uri: String): String
    private external fun nativeCheckDownloaded(urisJson: String): String
    private external fun nativeRemoveOfflinePlaylist(uri: String)
    private external fun nativeTogglePause()
    private external fun nativeSetPaused(paused: Boolean)
    private external fun nativeNext()
    private external fun nativePrev()
    private external fun nativeSeekMs(posMs: Long)
    private external fun nativeSetVolume(vol: Float)
    private external fun nativeToggleShuffle()
    private external fun nativeCycleRepeat()
    private external fun nativeGetPlaybackState(): String

    @Volatile
    private var initialized = false

    fun ensureInit(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (!initialized) {
                val appCtx = context.applicationContext
                nativeInit(appCtx.filesDir.absolutePath, appCtx)
                initialized = true
                applyAudioSettings(loadAudioSettings(appCtx))
            }
        }
    }

    fun loadAudioSettings(context: Context): AudioSettingsState {
        val sp = context.getSharedPreferences("mystify_audio_prefs", Context.MODE_PRIVATE)
        val rawGains = sp.getString("eq_gains", null)
        val gains = MutableList(12) { 0f }
        if (rawGains != null) {
            runCatching {
                val arr = JSONArray(rawGains)
                for (i in 0 until minOf(12, arr.length())) {
                    gains[i] = arr.optDouble(i, 0.0).toFloat()
                }
            }
        }
        return AudioSettingsState(
            qualityIndex = sp.getInt("quality", 0),
            normalization = sp.getBoolean("normalization", false),
            gapless = sp.getBoolean("gapless", true),
            crossfadeSec = sp.getInt("crossfade_sec", 0),
            eqEnabled = sp.getBoolean("eq_enabled", false),
            eqProMode = sp.getBoolean("eq_pro", false),
            eqGains = gains,
            effectIndex = sp.getInt("effect", 0),
            pitchSemitones = sp.getFloat("pitch", 0f),
        )
    }

    fun saveAudioSettings(context: Context, s: AudioSettingsState) {
        val arr = JSONArray()
        s.eqGains.forEach { arr.put(it.toDouble()) }
        context.getSharedPreferences("mystify_audio_prefs", Context.MODE_PRIVATE)
            .edit()
            .putInt("quality", s.qualityIndex)
            .putBoolean("normalization", s.normalization)
            .putBoolean("gapless", s.gapless)
            .putInt("crossfade_sec", s.crossfadeSec)
            .putBoolean("eq_enabled", s.eqEnabled)
            .putBoolean("eq_pro", s.eqProMode)
            .putString("eq_gains", arr.toString())
            .putInt("effect", s.effectIndex)
            .putFloat("pitch", s.pitchSemitones)
            .apply()
        applyAudioSettings(s)
    }

    fun applyAudioSettings(s: AudioSettingsState) {
        val arr = JSONArray()
        s.eqGains.forEach { arr.put(it.toDouble()) }
        nativeSetAudioQuality(s.qualityIndex)
        nativeSetNormalization(s.normalization)
        nativeSetTransitions(s.gapless, s.crossfadeSec * 1000L)
        nativeSetEq(s.eqEnabled, arr.toString(), s.effectIndex, s.pitchSemitones)
    }

    fun hasSession(): Boolean = nativeHasSession()
    fun getUsername(): String = nativeGetUsername()
    fun logout() = nativeLogout()

    fun startDeviceLogin(): DeviceCodeResult {
        val obj = JSONObject(nativeStartDeviceLogin())
        if (!obj.optBoolean("ok", false)) {
            return DeviceCodeResult(ok = false, error = obj.optString("error", "Unknown error"))
        }
        return DeviceCodeResult(
            ok = true,
            deviceCode = obj.optString("device_code"),
            userCode = obj.optString("user_code"),
            verificationUri = obj.optString("verification_uri"),
            verificationUriComplete = obj.optString("verification_uri_complete"),
            expiresIn = obj.optLong("expires_in", 300),
            interval = obj.optLong("interval", 5),
        )
    }

    fun pollDeviceLogin(deviceCode: String): PollResult {
        val obj = JSONObject(nativePollDeviceLogin(deviceCode))
        return PollResult(
            status = obj.optString("status", "error"),
            username = obj.optString("username"),
            error = obj.optString("error"),
        )
    }

    fun loadHome(facet: String = ""): HomeDataResult {
        val tz = TimeZone.getDefault().id.ifEmpty { "UTC" }
        val obj = JSONObject(nativeLoadHome(facet, tz))
        if (!obj.optBoolean("ok", false)) {
            return HomeDataResult(ok = false, error = obj.optString("error", "Failed to load home"))
        }
        val chipsArr = obj.optJSONArray("chips")
        val chips = buildList {
            if (chipsArr != null) {
                for (i in 0 until chipsArr.length()) {
                    val o = chipsArr.optJSONObject(i) ?: continue
                    add(HomeChipItem(o.optString("id"), o.optString("label")))
                }
            }
        }
        val secArr = obj.optJSONArray("sections")
        val sections = buildList {
            if (secArr != null) {
                for (i in 0 until secArr.length()) {
                    val s = secArr.optJSONObject(i) ?: continue
                    val cardsArr = s.optJSONArray("cards")
                    val cards = buildList {
                        if (cardsArr != null) {
                            for (j in 0 until cardsArr.length()) {
                                val c = cardsArr.optJSONObject(j) ?: continue
                                add(
                                    HomeCardItem(
                                        uri = c.optString("uri"),
                                        kind = c.optString("kind"),
                                        title = c.optString("title"),
                                        subtitle = c.optString("subtitle"),
                                        artUrl = c.optString("art_url"),
                                        color = c.optLong("color", 0L),
                                        round = c.optBoolean("round", false),
                                        trackUri = c.optString("track_uri"),
                                    )
                                )
                            }
                        }
                    }
                    if (cards.isNotEmpty()) {
                        add(HomeSectionItem(s.optString("title"), s.optString("subtitle"), cards))
                    }
                }
            }
        }
        return HomeDataResult(ok = true, greeting = obj.optString("greeting"), chips = chips, sections = sections)
    }

    fun loadLibrary(): Pair<List<LibraryItem>, String?> {
        val obj = JSONObject(nativeLoadLibrary())
        if (!obj.optBoolean("ok", false)) {
            return emptyList<LibraryItem>() to obj.optString("error", "Failed to load library")
        }
        return parseItems(obj.optJSONArray("items")) to null
    }

    fun loadTracks(uri: String): TracksPage {
        val obj = JSONObject(nativeLoadTracks(uri))
        if (!obj.optBoolean("ok", false)) {
            return TracksPage(ok = false, error = obj.optString("error", "Failed to load tracks"))
        }
        return TracksPage(
            ok = true,
            uri = obj.optString("uri"),
            title = obj.optString("title"),
            subtitle = obj.optString("subtitle"),
            description = obj.optString("description"),
            artUrl = obj.optString("art_url"),
            color = obj.optLong("color", 0L),
            canEdit = obj.optBoolean("can_edit", false),
            tracks = parseTracks(obj.optJSONArray("tracks")),
        )
    }

    fun loadArtist(uri: String): ArtistPageData {
        val obj = JSONObject(nativeLoadArtist(uri))
        if (!obj.optBoolean("ok", false)) {
            return ArtistPageData(ok = false, error = obj.optString("error", "Failed to load artist"))
        }
        return ArtistPageData(
            ok = true,
            uri = obj.optString("uri"),
            name = obj.optString("name"),
            bio = obj.optString("bio"),
            monthlyListeners = obj.optLong("monthly_listeners", 0L),
            followers = obj.optLong("followers", 0L),
            verified = obj.optBoolean("verified", false),
            artUrl = obj.optString("art_url"),
            headerUrl = obj.optString("header_url"),
            color = obj.optLong("color", 0L),
            topTracks = parseTracks(obj.optJSONArray("top_tracks")),
            albums = parseItems(obj.optJSONArray("albums")),
            singles = parseItems(obj.optJSONArray("singles")),
            compilations = parseItems(obj.optJSONArray("compilations")),
            appearsOn = parseItems(obj.optJSONArray("appears_on")),
        )
    }

    fun search(query: String): SearchResult {
        val obj = JSONObject(nativeSearch(query))
        if (!obj.optBoolean("ok", false)) {
            return SearchResult(ok = false, error = obj.optString("error", "Search failed"))
        }
        return SearchResult(
            ok = true,
            tracks = parseTracks(obj.optJSONArray("tracks")),
            playlists = parseItems(obj.optJSONArray("playlists")),
            albums = parseItems(obj.optJSONArray("albums")),
            artists = parseItems(obj.optJSONArray("artists")),
        )
    }

    fun loadLyrics(trackUri: String): LyricsResult {
        val obj = JSONObject(nativeLoadLyrics(trackUri))
        if (!obj.optBoolean("ok", false)) {
            return LyricsResult(ok = false, error = obj.optString("error", "No lyrics"))
        }
        val arr = obj.optJSONArray("lines")
        val lines = buildList {
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val sylArr = o.optJSONArray("syllables")
                    val syls = buildList {
                        if (sylArr != null) {
                            for (j in 0 until sylArr.length()) {
                                val s = sylArr.optJSONObject(j) ?: continue
                                add(
                                    LyricSyllable(
                                        startChar = s.optInt("start_char", 0),
                                        startMs = s.optLong("start_ms", 0L),
                                        endMs = if (s.isNull("end_ms")) null else s.optLong("end_ms"),
                                    )
                                )
                            }
                        }
                    }
                    add(
                        LyricLineItem(
                            startMs = o.optLong("start_ms", 0L),
                            endMs = if (o.isNull("end_ms")) null else o.optLong("end_ms"),
                            words = o.optString("words"),
                            syllables = syls,
                        )
                    )
                }
            }
        }
        return LyricsResult(ok = true, syncType = obj.optString("sync_type"), provider = obj.optString("provider"), lines = lines)
    }

    fun areLiked(uris: List<String>): Map<String, Boolean> {
        if (uris.isEmpty()) return emptyMap()
        val arr = JSONArray(uris)
        val obj = JSONObject(nativeAreLiked(arr.toString()))
        if (!obj.optBoolean("ok", false)) return emptyMap()
        val mapObj = obj.optJSONObject("map") ?: return emptyMap()
        val out = HashMap<String, Boolean>()
        val keys = mapObj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = mapObj.optBoolean(k, false)
        }
        return out
    }

    fun setLiked(trackUri: String, liked: Boolean): Boolean {
        val obj = JSONObject(nativeSetLiked(trackUri, liked))
        return obj.optBoolean("ok", false)
    }

    fun addToPlaylist(playlistUri: String, trackUri: String): String? {
        val obj = JSONObject(nativeAddToPlaylist(playlistUri, trackUri))
        return if (obj.optBoolean("ok", false)) null else obj.optString("error", "Failed to add track")
    }

    fun removeFromPlaylist(playlistUri: String, uid: String): String? {
        val obj = JSONObject(nativeRemoveFromPlaylist(playlistUri, uid))
        return if (obj.optBoolean("ok", false)) null else obj.optString("error", "Failed to remove track")
    }

    fun createPlaylist(name: String): Pair<String?, String?> {
        val obj = JSONObject(nativeCreatePlaylist(name))
        return if (obj.optBoolean("ok", false)) {
            obj.optString("uri") to null
        } else {
            null to obj.optString("error", "Failed to create playlist")
        }
    }

    fun renamePlaylist(playlistUri: String, name: String, description: String): String? {
        val obj = JSONObject(nativeRenamePlaylist(playlistUri, name, description))
        return if (obj.optBoolean("ok", false)) null else obj.optString("error", "Failed to save")
    }

    fun deletePlaylist(playlistUri: String): String? {
        val obj = JSONObject(nativeDeletePlaylist(playlistUri))
        return if (obj.optBoolean("ok", false)) null else obj.optString("error", "Failed to delete playlist")
    }

    fun playContext(
        contextUri: String,
        label: String,
        startIndex: Int,
        orderedUris: List<String> = emptyList(),
    ): String? {
        val json = if (orderedUris.isEmpty()) "" else JSONArray(orderedUris).toString()
        val obj = JSONObject(nativePlayContext(contextUri, label, startIndex, json))
        return if (obj.optBoolean("ok", false)) null else obj.optString("error", "Playback failed")
    }

    fun loadFriends(): Pair<List<FriendActivityItem>, String?> {
        val obj = JSONObject(nativeLoadFriends())
        if (!obj.optBoolean("ok", false)) {
            return emptyList<FriendActivityItem>() to obj.optString("error", "Failed to load friend activity")
        }
        val arr = obj.optJSONArray("friends") ?: return emptyList<FriendActivityItem>() to null
        val out = buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    FriendActivityItem(
                        name = o.optString("name"),
                        avatarUrl = o.optString("avatar_url"),
                        trackUri = o.optString("track_uri"),
                        trackTitle = o.optString("track_title"),
                        artist = o.optString("artist"),
                        artUrl = o.optString("art_url"),
                        contextName = o.optString("context_name"),
                        contextUri = o.optString("context_uri"),
                        timestampMs = o.optLong("timestamp_ms", 0L),
                        listeningNow = o.optBoolean("listening_now", false),
                        age = o.optString("age"),
                    )
                )
            }
        }
        return out to null
    }

    fun loadNewReleases(): Pair<List<LibraryItem>, String?> {
        val cal = java.util.Calendar.getInstance()
        cal.add(java.util.Calendar.DAY_OF_YEAR, -90)
        val since = "%04d-%02d-%02d".format(
            cal.get(java.util.Calendar.YEAR),
            cal.get(java.util.Calendar.MONTH) + 1,
            cal.get(java.util.Calendar.DAY_OF_MONTH),
        )
        val obj = JSONObject(nativeLoadNewReleases(since))
        if (!obj.optBoolean("ok", false)) {
            return emptyList<LibraryItem>() to obj.optString("error", "Failed to load new releases")
        }
        return parseItems(obj.optJSONArray("items")) to null
    }

    fun loadLibrarySort(context: Context): Pair<LibrarySort, Boolean> {
        val sp = context.getSharedPreferences("mystify_sort_prefs", Context.MODE_PRIVATE)
        return LibrarySort.fromKey(sp.getString("lib_sort", null)) to sp.getBoolean("lib_asc", false)
    }

    fun saveLibrarySort(context: Context, sort: LibrarySort, asc: Boolean) {
        context.getSharedPreferences("mystify_sort_prefs", Context.MODE_PRIVATE)
            .edit().putString("lib_sort", sort.key).putBoolean("lib_asc", asc).apply()
    }

    fun loadPlaylistSort(context: Context): Pair<PlaylistSort, Boolean> {
        val sp = context.getSharedPreferences("mystify_sort_prefs", Context.MODE_PRIVATE)
        return PlaylistSort.fromKey(sp.getString("pl_sort", null)) to sp.getBoolean("pl_asc", true)
    }

    fun savePlaylistSort(context: Context, sort: PlaylistSort, asc: Boolean) {
        context.getSharedPreferences("mystify_sort_prefs", Context.MODE_PRIVATE)
            .edit().putString("pl_sort", sort.key).putBoolean("pl_asc", asc).apply()
    }

    fun playTrack(trackUri: String): String? {
        val obj = JSONObject(nativePlayTrack(trackUri))
        return if (obj.optBoolean("ok", false)) null else obj.optString("error", "Playback failed")
    }

    fun queueTrack(trackUri: String, playNext: Boolean): Boolean {
        val obj = JSONObject(nativeQueueTrack(trackUri, playNext))
        return obj.optBoolean("ok", false)
    }

    fun getQueue(): QueueResult {
        val obj = JSONObject(nativeGetQueue())
        if (!obj.optBoolean("ok", false)) return QueueResult(ok = false, error = obj.optString("error"))
        val arr = obj.optJSONArray("items")
        val items = buildList {
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        QueueItem(
                            index = o.optInt("index", i),
                            source = o.optString("source"),
                            uri = o.optString("uri"),
                            title = o.optString("title"),
                            artist = o.optString("artist"),
                            artUrl = o.optString("art_url"),
                            durationMs = o.optLong("duration_ms", 0L),
                        )
                    )
                }
            }
        }
        return QueueResult(ok = true, contextLabel = obj.optString("context_label"), items = items)
    }

    fun startDownloadPlaylist(uri: String): Boolean {
        val obj = JSONObject(nativeStartDownloadPlaylist(uri))
        return obj.optBoolean("ok", false)
    }

    fun cancelDownload(uri: String) = nativeCancelDownload(uri)

    fun getDownloadStatus(uri: String): DownloadStatus {
        val obj = JSONObject(nativeGetDownloadStatus(uri))
        return DownloadStatus(
            running = obj.optBoolean("running", false),
            done = obj.optInt("done", 0),
            total = obj.optInt("total", 0),
            saved = obj.optBoolean("saved", false),
            waitingSec = obj.optLong("waiting_sec", 0L),
            error = obj.optString("error"),
        )
    }

    fun checkDownloaded(uris: List<String>): Map<String, Boolean> {
        if (uris.isEmpty()) return emptyMap()
        val obj = JSONObject(nativeCheckDownloaded(JSONArray(uris).toString()))
        if (!obj.optBoolean("ok", false)) return emptyMap()
        val mapObj = obj.optJSONObject("map") ?: return emptyMap()
        val out = HashMap<String, Boolean>()
        val keys = mapObj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = mapObj.optBoolean(k, false)
        }
        return out
    }

    fun removeOfflinePlaylist(uri: String) = nativeRemoveOfflinePlaylist(uri)
    fun setAbRepeat(action: Int) = nativeSetAbRepeat(action)
    fun sleepAtEnd(enabled: Boolean) = nativeSleepAtEnd(enabled)
    fun playUpcoming(index: Int) = nativePlayUpcoming(index)
    fun removeUpcoming(index: Int) = nativeRemoveUpcoming(index)
    fun togglePause() = nativeTogglePause()
    fun setPaused(paused: Boolean) = nativeSetPaused(paused)
    fun next() = nativeNext()
    fun prev() = nativePrev()
    fun seekMs(posMs: Long) = nativeSeekMs(posMs)
    fun setVolume(vol: Float) = nativeSetVolume(vol)
    fun toggleShuffle() = nativeToggleShuffle()
    fun cycleRepeat() = nativeCycleRepeat()

    fun getPlaybackState(): PlaybackState {
        val obj = JSONObject(nativeGetPlaybackState())
        return PlaybackState(
            hasTrack = obj.optBoolean("has_track", false),
            uri = obj.optString("uri"),
            title = obj.optString("title"),
            artist = obj.optString("artist"),
            album = obj.optString("album"),
            artUrl = obj.optString("art_url"),
            color = obj.optLong("color", 0L),
            formatLabel = obj.optString("format_label"),
            downloaded = obj.optBoolean("downloaded", false),
            queuedCount = obj.optInt("queued_count", 0),
            playing = obj.optBoolean("playing", false),
            paused = obj.optBoolean("paused", false),
            loading = obj.optBoolean("loading", false),
            positionMs = obj.optLong("position_ms", 0),
            durationMs = obj.optLong("duration_ms", 0),
            volume = obj.optDouble("volume", 0.8).toFloat(),
            shuffle = obj.optBoolean("shuffle", false),
            repeat = obj.optString("repeat", "off"),
            abState = obj.optString("ab_state", "off"),
            abStartMs = obj.optLong("ab_start_ms", 0L),
            abEndMs = obj.optLong("ab_end_ms", 0L),
            error = obj.optString("error"),
        )
    }

    private fun parseItems(arr: JSONArray?): List<LibraryItem> {
        if (arr == null) return emptyList()
        val list = ArrayList<LibraryItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            list.add(
                LibraryItem(
                    uri = o.optString("uri"),
                    kind = o.optString("kind"),
                    name = o.optString("name"),
                    subtitle = o.optString("subtitle"),
                    artUrl = o.optString("art_url"),
                    count = if (o.isNull("count")) null else o.optLong("count"),
                    color = o.optLong("color", 0L),
                    playedAt = o.optString("played_at"),
                    addedAt = o.optString("added_at"),
                    pinned = o.optBoolean("pinned", false),
                )
            )
        }
        return list
    }

    private fun parseTracks(arr: JSONArray?): List<TrackItem> {
        if (arr == null) return emptyList()
        val list = ArrayList<TrackItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            list.add(
                TrackItem(
                    uri = o.optString("uri"),
                    title = o.optString("title"),
                    artist = o.optString("artist"),
                    album = o.optString("album"),
                    artUrl = o.optString("art_url"),
                    durationMs = o.optLong("duration_ms", 0),
                    playable = o.optBoolean("playable", true),
                    explicit = o.optBoolean("explicit", false),
                    color = o.optLong("color", 0L),
                    addedAt = o.optString("added_at"),
                    playcount = if (o.isNull("playcount")) null else o.optLong("playcount"),
                    uid = o.optString("uid"),
                    downloaded = o.optBoolean("downloaded", false),
                )
            )
        }
        return list
    }
}
