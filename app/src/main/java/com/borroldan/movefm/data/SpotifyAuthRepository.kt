package com.borroldan.movefm.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.borroldan.movefm.BuildConfig
import com.spotify.sdk.android.auth.AuthorizationRequest
import com.spotify.sdk.android.auth.AuthorizationResponse
import com.spotify.sdk.android.auth.PKCEInformation
import com.spotify.sdk.android.auth.TokenExchangeRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

// Kept in the app's private storage, separate from the user settings. The file is excluded from
// backups in res/xml/backup_rules.xml and data_extraction_rules.xml; keep the name in sync.
private val Context.spotifyStore by preferencesDataStore(name = "spotify_auth")

/** Read access needed to build the listening history and statistics. */
private val SCOPES = arrayOf("user-read-recently-played", "user-top-read")

class SpotifyAuthException(message: String) : Exception(message)

/**
 * Connects the user's Spotify account with the Authorization Code flow and PKCE, so the app
 * needs no client secret. The Spotify auth library signs in through the installed Spotify app,
 * or falls back to the browser when the app is missing.
 */
@Singleton
class SpotifyAuthRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private val accessTokenKey = stringPreferencesKey("access_token")
    private val refreshTokenKey = stringPreferencesKey("refresh_token")
    private val expiresAtKey = longPreferencesKey("expires_at_ms")

    val isConfigured: Boolean get() = BuildConfig.SPOTIFY_CLIENT_ID.isNotBlank()

    /** The refresh token is what lets the app keep access, so it marks the account as connected. */
    val isConnected: Flow<Boolean> = context.spotifyStore.data.map { !it[refreshTokenKey].isNullOrEmpty() }

    fun authorizationRequest(pkce: PKCEInformation, state: String): AuthorizationRequest =
        AuthorizationRequest.Builder(
            BuildConfig.SPOTIFY_CLIENT_ID,
            AuthorizationResponse.Type.CODE,
            BuildConfig.SPOTIFY_REDIRECT_URI,
        )
            .setScopes(SCOPES)
            .setState(state)
            .setPkceInformation(pkce)
            .build()

    /** Exchanges the authorization code for tokens and stores them. */
    suspend fun completeAuthorization(code: String, codeVerifier: String) {
        val response = withContext(Dispatchers.IO) {
            TokenExchangeRequest.Builder()
                .setClientId(BuildConfig.SPOTIFY_CLIENT_ID)
                .setCode(code)
                .setRedirectUri(BuildConfig.SPOTIFY_REDIRECT_URI)
                .setCodeVerifier(codeVerifier)
                .build()
                .execute()
        }
        val accessToken = response.accessToken
        val refreshToken = response.refreshToken
        if (!response.isSuccess || accessToken.isNullOrEmpty() || refreshToken.isNullOrEmpty()) {
            throw SpotifyAuthException(response.errorDescription ?: response.error ?: "token exchange failed")
        }
        context.spotifyStore.edit {
            it[accessTokenKey] = accessToken
            it[refreshTokenKey] = refreshToken
            it[expiresAtKey] = System.currentTimeMillis() + response.expiresIn * 1000L
        }
    }

    suspend fun disconnect() {
        context.spotifyStore.edit { it.clear() }
    }
}
