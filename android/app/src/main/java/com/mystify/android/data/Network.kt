package com.mystify.android.data

import com.mystify.android.domain.model.*
import com.mystify.android.domain.repository.*
import kotlinx.serialization.json.*
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl

import java.io.IOException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

internal class Failure(val error: AppError): Exception()
internal suspend fun <T> result(block: suspend () -> T): AppResult<T> = withContext(Dispatchers.IO) {
    try { AppResult.Success(block()) }
    catch (e: CancellationException) { throw e }
    catch (e: Failure) { AppResult.Error(e.error) }
    catch (e: IOException) { AppResult.Error(AppError.Network()) }
    catch (e: Exception) { AppResult.Error(AppError.Unknown("Could not process the request")) }
}
internal typealias Obj = JsonObject
internal fun Obj.s(k:String) = (get(k) as? JsonPrimitive)?.contentOrNull
internal fun Obj.n(k:String) = s(k)?.toLongOrNull() ?: 0L
internal fun Obj.o(k:String) = get(k) as? Obj ?: JsonObject(emptyMap())
internal fun Obj.list(k:String="items") = (get(k) as? JsonArray).orEmpty().filterIsInstance<Obj>()
internal fun strings(values:List<String>) = JsonArray(values.map { JsonPrimitive(it) })
internal val http by lazy { OkHttpClient.Builder().followRedirects(false).build() }
internal fun execute(request:Request):JsonElement = http.newCall(request).execute().use {
    if (!it.isSuccessful) throw Failure(when(it.code) {
        401 -> AppError.Unauthorized()
        403 -> AppError.Forbidden()
        429 -> AppError.RateLimited(it.header("Retry-After")?.toLongOrNull() ?: 2)
        404 -> if(request.url.encodedPath.startsWith("/v1/me/player")) AppError.NoActiveDevice()
               else AppError.Api(404,"Item unavailable")
        else -> AppError.Api(it.code,"Request failed (${it.code})")
    })
    val raw = it.body?.string().orEmpty()
    if(raw.isBlank()) JsonNull else Json.parseToJsonElement(raw)
}

internal class RateGate(private val now:()->Long = { System.nanoTime()/1_000_000 }) {
    private var until=Long.MIN_VALUE
    @Synchronized fun defer(seconds:Long) {
        until=maxOf(until,now()+seconds.coerceIn(1,86400)*1000)
    }
    @Synchronized fun checkReady() {
        val time=now()
        if(until>time) throw Failure(AppError.RateLimited((until-time+999)/1000))
    }
}

internal class Api(private val auth:AuthRepository) {
    private val gate=RateGate()
    suspend fun call(path:String, method:String="GET", body:Obj?=null, vararg params:Pair<String,Any?>):JsonElement {
        gate.checkReady()
        val token = when(val r=auth.validAccessToken()){
            is AppResult.Error -> throw Failure(r.error)
            is AppResult.Success -> r.value
        }
        val url = "https://api.spotify.com/v1/".toHttpUrl().newBuilder().addPathSegments(path)
        for((k,v) in params) if(v!=null) url.addQueryParameter(k,v.toString())
        val payload = body?.toString()?.toRequestBody("application/json".toMediaType())
            ?: if(method=="POST" || method=="PUT") ByteArray(0).toRequestBody() else null
        val request=Request.Builder().url(url.build()).method(method,payload).build()
        fun send(value:String) = execute(request.newBuilder().header("Authorization","Bearer $value").build())
        try {
            return try {
                send(token)
            } catch (e:Failure) {
                if(e.error !is AppError.Unauthorized || auth !is Session) throw e
                send(auth.refreshRejected(token))
            }
        } catch(e:Failure) {
            if(e.error is AppError.RateLimited) gate.defer(e.error.retryAfterSeconds)
            throw e
        }
    }
    suspend fun get(path:String,vararg params:Pair<String,Any?>) = call(path,"GET",null,*params).jsonObject
}

internal fun Obj.profile() = UserProfile(s("id").orEmpty(),s("display_name") ?: s("id").orEmpty(),
    s("email"),list("images").firstOrNull()?.s("url"),s("country"),s("product"))
