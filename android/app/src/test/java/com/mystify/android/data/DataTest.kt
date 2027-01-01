package com.mystify.android.data

import com.mystify.android.domain.model.*
import com.mystify.android.domain.repository.*
import kotlinx.serialization.json.*
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl

import org.junit.Assert.*
import org.junit.Test

class DataTest {
    @Test fun benchmarkCallbackIsIsolated() {
        val uri = "mystify-benchmark://callback?state=s&code=test"
        assertEquals("test", callbackCode(uri, "s", 0, "mystify-benchmark"))
        assertThrows(Failure::class.java) { callbackCode(uri, "s", 0, "mystify") }
    }
    @Test fun settingsSurviveUpgradesAndMissingValues() {
        assertEquals(AppSettings(), decodeSettings(null))
        assertEquals(AppSettings(), decodeSettings("{"))
        val restored = decodeSettings("""{"customClientId":"test","futureField":42}""")
        assertEquals("test", restored.customClientId)
    }
    @Test fun pollingRespectsLongestRetryAfter() {
        var now=0L
        val gate=RateGate { now }
        gate.checkReady()
        gate.defer(10)
        now=3500
        gate.defer(1)
        val error=assertThrows(Failure::class.java) { gate.checkReady() }.error
        assertEquals(7L,(error as AppError.RateLimited).retryAfterSeconds)
        now=10000
        gate.checkReady()
    }
    @Test fun metadataEditPreservesPrivacyAndAllowsClearingDescription() {
        val changes=playlistChanges("  A & B  ","")
        assertEquals(setOf("name","description"),changes.keys)
        assertEquals("A & B",changes.s("name"))
        assertEquals("",changes.s("description"))
        assertThrows(IllegalArgumentException::class.java) { playlistChanges(" ","") }
    }
    @Test fun callbackDecodesCodeOnce() {
        assertEquals("a+b",callbackCode("mystify://callback?state=s&code=a%2Bb","s",123))
    }
    @Test fun rejectedCallbacksNeverEchoSecrets() {
        val base="mystify://callback?state=s&code=secret"
        listOf(base.replace("callback","other"),base+"&state=s",base+"&code=x",
            base+"&error=access_denied",base.replace("state=s","state=x"),base+"#fragment").forEach {
            val failure=assertThrows(Failure::class.java) { callbackCode(it,"s",0) }
            assertFalse(failure.error.message.contains("secret"))
        }
        assertThrows(Failure::class.java) { callbackCode(base,"s",600001) }
    }
    @Test fun pkceRfc7636() {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }
    @Test fun multipleTimesAndFractions() {
        val lines=parseLines("[00:04.01][00:01.5]one\n[00:02.003]two")
        assertEquals(listOf(1500L,2003L,4010L),lines.map { it.startMs })
        assertEquals(2003L,lines.first().endMs)
        assertNull(lines.last().endMs)
    }
    @Test fun missingAlbumAndNullArtists() {
        val t=Json.parseToJsonElement("""{"name":"test","artists":[null,{"name":"A"}],"album":null,"duration_ms":3500}""").jsonObject.track()
        assertEquals("A",t.artistLine)
        assertEquals(3500L,t.durationMs)
        assertNull(t.albumId)
    }
}
