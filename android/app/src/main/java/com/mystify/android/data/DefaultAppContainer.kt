package com.mystify.android.data

import com.mystify.android.domain.model.*
import com.mystify.android.domain.repository.*
import kotlinx.serialization.json.*
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl

import android.content.Context
import android.content.ContentUris
import android.provider.MediaStore.Audio.Media
import com.mystify.android.domain.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.encodeToString

class DefaultAppContainer(context:Context):AppContainer {
    override val settingsRepository: SettingsRepository by lazy { Preferences(context) }
    override val authRepository: AuthRepository by lazy { Session(context, settingsRepository) }
    private val api by lazy { Api(authRepository) }
    private val catalog by lazy { Catalog(api) }
    override val catalogRepository: CatalogRepository get() = catalog
    override val libraryRepository: LibraryRepository get() = catalog
    override val playbackRepository: PlaybackRepository by lazy { Player(api) }
    override val localAudioRepository: LocalAudioRepository by lazy { LocalAudio(context) }
    override val lyricsRepository: LyricsRepository by lazy { LyricsSource() }
}

private val settingsJson by lazy { Json { ignoreUnknownKeys=true } }

internal fun decodeSettings(raw: String?): AppSettings {
    if (raw == null) return AppSettings()
    return try {
        settingsJson.decodeFromString<AppSettings>(raw)
    } catch (_: IllegalArgumentException) {
        AppSettings()
    }
}

private class Preferences(context:Context):SettingsRepository {
    private val prefs=context.getSharedPreferences("settings",0)
    override val settings = MutableStateFlow(decodeSettings(prefs.getString("app", null)))
    override suspend fun update(transform:(AppSettings)->AppSettings) {
        synchronized(this) {
            settings.update(transform)
            prefs.edit().putString("app",Json.encodeToString(settings.value)).apply()
        }
    }
}

private class LocalAudio(private val context:Context):LocalAudioRepository {
    override suspend fun scanLocalTracks() = result {
        val uri=Media.EXTERNAL_CONTENT_URI
        val fields=arrayOf(Media._ID,Media.TITLE,Media.ARTIST,Media.ALBUM,Media.DURATION)
        buildList {
            context.contentResolver.query(uri,fields,"${Media.IS_MUSIC}!=0",null,Media.TITLE)?.use { c ->
                while(c.moveToNext()) {
                    val path=ContentUris.withAppendedId(uri,c.getLong(0)).toString()
                    add(Track("local:"+c.getLong(0),c.getString(1).orEmpty(),path,
                        listOf(ArtistSummary("",c.getString(2).orEmpty(),"")),c.getString(3).orEmpty(),
                        durationMs=c.getLong(4),isLocal=true,localUri=path))
                }
            }
        }
    }
}

internal fun parseLines(raw:String):List<LyricLine> {
    val stamp=Regex("""\[(\d+):(\d{2})(?:\.(\d{1,3}))?]""")
    val lines=raw.lineSequence().flatMap { line ->
        stamp.findAll(line).map { match ->
            val (_,min,sec,ms)=match.groupValues
            LyricLine(min.toLong()*60000+sec.toLong()*1000+ms.padEnd(3,'0').toLong(),
                text=stamp.replace(line,"").trim())
        }
    }.sortedBy { it.startMs }.toList()
    return lines.mapIndexed { i,line -> line.copy(endMs=lines.getOrNull(i+1)?.startMs) }
}
private class LyricsSource:LyricsRepository {
    override suspend fun lyrics(track:Track) = result {
        if(track.isLocal) throw Failure(AppError.Unknown("Local lyrics unavailable"))
        val url="https://lrclib.net/api/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name",track.name)
            .addQueryParameter("artist_name",track.artists.firstOrNull()?.name ?: track.artistLine)
            .addQueryParameter("album_name",track.albumName)
            .addQueryParameter("duration",(track.durationMs/1000).toString()).build()
        val data=execute(Request.Builder().url(url).header("User-Agent","Mystify Android/0.10.3").build()).jsonObject
        val timed=parseLines(data.s("syncedLyrics").orEmpty())
        if(timed.isNotEmpty()) Lyrics(track.id,LyricsSyncType.LINE_SYNCED,timed,"LRCLIB")
        else Lyrics(track.id,LyricsSyncType.UNSYNCED,data.s("plainLyrics").orEmpty().lines().map {
            LyricLine(0,text=it)
        },"LRCLIB")
    }
}
