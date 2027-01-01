package com.mystify.android.data

import com.mystify.android.domain.model.*
import com.mystify.android.domain.repository.*
import kotlinx.serialization.json.*
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl

import android.content.Context
import java.net.URI
import java.net.URLDecoder
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties.*
import com.mystify.android.BuildConfig
import java.security.*
import java.util.Base64
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString

private const val redirect = BuildConfig.SPOTIFY_REDIRECT_URI
private const val alias = "mystify.session"
private fun encode(b:ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(b)
private fun nonce() = encode(ByteArray(32).also { SecureRandom().nextBytes(it) })
internal fun challenge(secret:String) = encode(MessageDigest.getInstance("SHA-256").digest(secret.toByteArray()))

private class Vault(context:Context) {
    private val prefs = context.getSharedPreferences(alias,0)
    private val key by lazy {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        store.getKey(alias,null) as? SecretKey ?: KeyGenerator.getInstance("AES","AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias,PURPOSE_ENCRYPT or PURPOSE_DECRYPT)
                .setBlockModes(BLOCK_MODE_GCM).setEncryptionPaddings(ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }
    fun write(value:StoredAuthSession?) {
        val encrypted = value?.let {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE,key)
            encode(cipher.iv + cipher.doFinal(Json.encodeToString(it).toByteArray()))
        }
        check(prefs.edit().putString("tokens",encrypted).commit())
    }
    fun read():StoredAuthSession? = try {
        decrypt()
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
    private fun decrypt():StoredAuthSession? {
        val bytes = Base64.getUrlDecoder().decode(prefs.getString("tokens",null) ?: return null)
        if (bytes.size < 28) return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,bytes,0,12))
        return Json.decodeFromString(cipher.doFinal(bytes,12,bytes.size-12).decodeToString())
    }
}

internal fun callbackCode(uri:String, state:String, age:Long, scheme:String=BuildConfig.OAUTH_SCHEME):String {
    fun reject():Nothing = throw Failure(AppError.Unauthorized("Login cancelled or expired. Please try again."))
    val target = try { URI(uri) } catch (_: java.net.URISyntaxException) { reject() }
    if (target.scheme!=scheme || target.rawAuthority!="callback" || target.rawPath!="" ||
        target.rawFragment!=null || age !in 0..600000L) reject()
    val params = target.rawQuery?.split("&")?.groupBy(
        { URLDecoder.decode(it.substringBefore("="),"UTF-8") },
        { URLDecoder.decode(it.substringAfter("=",""),"UTF-8") }
    ) ?: reject()
    if (params["state"]?.singleOrNull()!=state || "error" in params) reject()
    return params["code"]?.singleOrNull()?.takeIf { it.isNotBlank() } ?: reject()
}

internal class Session(context:Context,private val settings:SettingsRepository):AuthRepository {
    private val vault = Vault(context)
    private val lock = Mutex()
    private data class Pending(val state:String,val secret:String,val client:String,val created:Long)
    @Volatile private var pending:Pending? = null
    override val authState = MutableStateFlow<AuthState>(AuthState.Loading)
    override fun configuredClientId() = settings.settings.value.customClientId.ifBlank { BuildConfig.SPOTIFY_CLIENT_ID }
    override suspend fun setCustomClientId(clientId:String) {
        if(clientId.trim() != configuredClientId()) signOut()
        settings.update { it.copy(customClientId=clientId.trim()) }
    }
    override fun buildAuthorizeUrl(clientId:String):AppResult<String> {
        if(clientId.isBlank()) return AppResult.Error(AppError.NotConfigured())
        val p = Pending(nonce(),nonce(),clientId.trim(),System.currentTimeMillis())
        pending=p
        authState.value=AuthState.AwaitingCallback
        return AppResult.Success("https://accounts.spotify.com/authorize".toHttpUrl().newBuilder()
            .addQueryParameter("client_id",p.client).addQueryParameter("response_type","code")
            .addQueryParameter("redirect_uri",redirect).addQueryParameter("state",p.state)
            .addQueryParameter("code_challenge_method","S256").addQueryParameter("code_challenge",challenge(p.secret))
            .addQueryParameter("scope","user-read-private user-read-playback-state user-modify-playback-state user-read-currently-playing user-library-read user-library-modify playlist-read-private playlist-read-collaborative playlist-modify-private playlist-modify-public user-follow-read user-follow-modify user-top-read user-read-recently-played")
            .build().toString())
    }
    private fun exchange(form:FormBody.Builder,previous:String?=null):StoredAuthSession {
        val obj=execute(Request.Builder().url("https://accounts.spotify.com/api/token").post(form.build()).build()).jsonObject
        return StoredAuthSession(requireNotNull(obj.s("access_token")),requireNotNull(obj.s("refresh_token") ?: previous),
            System.currentTimeMillis()+obj.n("expires_in")*1000,obj.s("scope")).also(vault::write)
    }
    private var generation=0L
    private suspend fun profile(expected:Long):UserProfile {
        val user=Api(this).get("me").profile()
        lock.withLock {
            if(generation!=expected) throw CancellationException("Session changed")
            authState.value=AuthState.SignedIn(user)
        }
        return user
    }
    override suspend fun handleCallbackUri(uri:String) = result {
        val expected=lock.withLock {
            val p=pending ?: throw Failure(AppError.Unauthorized())
            val code=callbackCode(uri,p.state,System.currentTimeMillis()-p.created)
            pending=null
            settings.update { it.copy(customClientId=p.client) }
            exchange(FormBody.Builder().add("client_id",p.client).add("grant_type","authorization_code")
                .add("code",code).add("redirect_uri",redirect).add("code_verifier",p.secret))
            ++generation
        }
        profile(expected)
    }.also { if(it is AppResult.Error && authState.value !is AuthState.SignedIn) authState.value=AuthState.Error(it.error) }
    override suspend fun validAccessToken() = result { access(null) }
    suspend fun refreshRejected(token:String) = access(token)
    private suspend fun access(rejected:String?) = lock.withLock {
        val session=vault.read() ?: throw Failure(AppError.Unauthorized())
        // Never replay a request with another account's credentials.
        if(rejected!=null && session.accessToken!=rejected) throw Failure(AppError.Unauthorized())
        if(rejected==null && session.expiresAtMs > System.currentTimeMillis()+60000) return@withLock session.accessToken
        try {
            exchange(FormBody.Builder().add("client_id",configuredClientId()).add("grant_type","refresh_token")
                .add("refresh_token",session.refreshToken),session.refreshToken).accessToken
        } catch(e:Failure) {
            if(e.error is AppError.Unauthorized || (e.error as? AppError.Api)?.statusCode==400) {
                generation++
                vault.write(null)
                authState.value=AuthState.SignedOut
                throw Failure(AppError.Unauthorized())
            }
            throw e
        }
    }
    override suspend fun restoreSession() = result {
        val expected=lock.withLock {
            if(authState.value !is AuthState.Loading) return@result Unit
            if(vault.read()==null) {
                authState.value=AuthState.SignedOut
                return@result Unit
            }
            generation
        }
        profile(expected)
        Unit
    }.also { if(it is AppResult.Error && authState.value is AuthState.Loading) authState.value=AuthState.Error(it.error) }
    override suspend fun signOut() = withContext(Dispatchers.IO) {
        lock.withLock {
            generation++
            pending=null
            vault.write(null)
            authState.value=AuthState.SignedOut
        }
    }
}
