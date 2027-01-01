package com.mystify.android.data

import com.mystify.android.domain.model.*
import com.mystify.android.domain.repository.*
import kotlinx.serialization.json.*
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl

private const val player="me/player"
private fun Obj.device() = Device(s("id").orEmpty(),s("name").orEmpty(),s("type").orEmpty(),
    s("is_active").toBoolean(),s("is_restricted").toBoolean(),s("volume_percent")?.toIntOrNull(),
    s("supports_volume")!="false")

internal class Player(private val api:Api):PlaybackRepository {
    override suspend fun playbackState() = result {
        val p=api.call(player) as? Obj ?: return@result null
        val track=(p["item"] as? Obj)?.track()
        val device=(p["device"] as? Obj)?.device()
        PlaybackState(p.s("is_playing").toBoolean(),track,p.n("progress_ms"),track?.durationMs ?: 0L,
            p.s("shuffle_state").toBoolean(),RepeatMode.entries.find { it.name.equals(p.s("repeat_state"),true) }
                ?: RepeatMode.OFF,device?.volumePercent,device,p.o("context").s("uri"))
    }
    override suspend fun queue() = result {
        val q=api.get("$player/queue")
        QueueState((q["currently_playing"] as? Obj)?.track(),q.list("queue").map { it.track() })
    }
    override suspend fun devices() = result { api.get("$player/devices").list("devices").map { it.device() } }
    private suspend fun send(path:String,id:String?,method:String="PUT",body:Obj?=null,
                             vararg query:Pair<String,Any>) = result {
        api.call(player+path,method,body,"device_id" to id,*query)
        Unit
    }
    override suspend fun transferPlayback(deviceId:String,play:Boolean)=send("",null,body=buildJsonObject {
        put("device_ids",strings(listOf(deviceId)))
        put("play",play)
    })
    override suspend fun play(contextUri:String?,uris:List<String>?,offsetUri:String?,positionMs:Long,deviceId:String?) =
        send("/play",deviceId,body=buildJsonObject {
            if(contextUri!=null) put("context_uri",contextUri) else if(!uris.isNullOrEmpty()) put("uris",strings(uris))
            if(offsetUri!=null) put("offset",buildJsonObject { put("uri",offsetUri) })
            if(positionMs>0) put("position_ms",positionMs)
        })
    override suspend fun pause(deviceId:String?)=send("/pause",deviceId)
    override suspend fun next(deviceId:String?)=send("/next",deviceId,"POST")
    override suspend fun previous(deviceId:String?)=send("/previous",deviceId,"POST")
    override suspend fun seek(positionMs:Long,deviceId:String?)=send("/seek",deviceId,"PUT",null,"position_ms" to positionMs)
    override suspend fun setShuffle(enabled:Boolean,deviceId:String?)=send("/shuffle",deviceId,"PUT",null,"state" to enabled)
    override suspend fun setRepeat(mode:RepeatMode,deviceId:String?)=send("/repeat",deviceId,"PUT",null,"state" to mode.name.lowercase())
    override suspend fun setVolume(percent:Int,deviceId:String?)=send("/volume",deviceId,"PUT",null,"volume_percent" to percent.coerceIn(0,100))
    override suspend fun addToQueue(uri:String,deviceId:String?)=send("/queue",deviceId,"POST",null,"uri" to uri)
}
