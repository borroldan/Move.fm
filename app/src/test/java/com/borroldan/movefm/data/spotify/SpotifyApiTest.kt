package com.borroldan.movefm.data.spotify

import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/** Checks the HTTP contract of the Spotify calls against a local fake server. */
class SpotifyApiTest {
    private val server = MockWebServer()
    private lateinit var accounts: SpotifyAccountsApi
    private lateinit var web: SpotifyWebApi

    @Before
    fun setUp() {
        server.start()
        val retrofit = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(OkHttpClient())
            .addConverterFactory(SpotifyJson.asConverterFactory("application/json".toMediaType()))
            .build()
        accounts = retrofit.create(SpotifyAccountsApi::class.java)
        web = retrofit.create(SpotifyWebApi::class.java)
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun refreshSendsAPublicClientFormRequest() = runTest {
        server.enqueue(MockResponse().setBody("""{"access_token":"new-access","token_type":"Bearer","expires_in":3600,"scope":"x"}"""))

        val response = accounts.refreshToken("refresh_token", "old-refresh", "client-123")

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/token", request.path)
        assertTrue(request.getHeader("Content-Type")!!.startsWith("application/x-www-form-urlencoded"))
        assertEquals("grant_type=refresh_token&refresh_token=old-refresh&client_id=client-123", request.body.readUtf8())
        // No client secret is ever sent.
        assertNull(request.getHeader("Authorization"))
        assertEquals("new-access", response.accessToken)
        assertEquals(3600L, response.expiresIn)
        assertNull(response.refreshToken)
    }

    @Test
    fun refreshReturnsARotatedRefreshToken() = runTest {
        server.enqueue(MockResponse().setBody("""{"access_token":"a","expires_in":3600,"refresh_token":"rotated"}"""))
        assertEquals("rotated", accounts.refreshToken("refresh_token", "old", "c").refreshToken)
    }

    @Test
    fun rejectedRefreshTokenIsRecognised() = runTest {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"invalid_grant","error_description":"Refresh token revoked"}"""))
        try {
            accounts.refreshToken("refresh_token", "revoked", "c")
            fail("expected an HTTP error")
        } catch (e: HttpException) {
            assertEquals(400, e.code())
            assertEquals("invalid_grant", e.oauthError())
        }
    }

    @Test
    fun recentlyPlayedSendsTheCursorAndToken() = runTest {
        server.enqueue(MockResponse().setBody("""{"items":[],"limit":50}"""))

        web.recentlyPlayed("Bearer token-1", 50, 1709288130123L)

        val request = server.takeRequest()
        assertEquals("/v1/me/player/recently-played?limit=50&after=1709288130123", request.path)
        assertEquals("Bearer token-1", request.getHeader("Authorization"))
    }

    @Test
    fun nothingPlayingIsAnEmptyResponse() = runTest {
        server.enqueue(MockResponse().setResponseCode(204))
        val response = web.currentlyPlaying("Bearer t")
        assertEquals(204, response.code())
        assertNull(response.body())
        assertEquals("/v1/me/player/currently-playing", server.takeRequest().path)
    }

    @Test
    fun currentlyPlayingIsParsed() = runTest {
        server.enqueue(MockResponse().setBody(
            """{"timestamp":1,"progress_ms":42000,"is_playing":true,"currently_playing_type":"track",
               "item":{"id":"abc","name":"Song","duration_ms":200000,"artists":[{"id":"x","name":"Artist"}]}}""",
        ))
        val body = web.currentlyPlaying("Bearer t").body()!!
        assertEquals(42000L, body.progressMs)
        assertTrue(body.isPlaying)
        assertEquals("abc", body.item?.id)
        assertEquals("track", body.type)
    }

    @Test
    fun firstSyncSendsNoCursor() = runTest {
        server.enqueue(MockResponse().setBody("""{"items":[]}"""))
        web.recentlyPlayed("Bearer t", 50, null)
        assertEquals("/v1/me/player/recently-played?limit=50", server.takeRequest().path)
    }
}
