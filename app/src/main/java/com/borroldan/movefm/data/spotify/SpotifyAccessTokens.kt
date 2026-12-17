package com.borroldan.movefm.data.spotify

import com.borroldan.movefm.BuildConfig
import com.borroldan.movefm.data.SpotifyAuthRepository
import com.borroldan.movefm.data.SpotifyTokenStore
import com.borroldan.movefm.data.SpotifyTokens
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException

/** Thrown when there is no usable Spotify connection; the user has to connect again. */
class SpotifyNotConnectedException(message: String) : Exception(message)

private const val EXPIRY_MARGIN_MS = 60_000L

/**
 * Hands out a valid access token, refreshing it with the refresh token when it has expired
 * (access tokens live for one hour).
 */
@Singleton
class SpotifyAccessTokens @Inject constructor(
    private val store: SpotifyTokenStore,
    private val accounts: SpotifyAccountsApi,
    private val pairing: SpotifyAuthRepository,
) {
    // Only one refresh at a time, so parallel callers do not use up a rotated refresh token twice.
    private val mutex = Mutex()

    suspend fun accessToken(forceRefresh: Boolean = false): String = mutex.withLock {
        var tokens = store.tokens.first() ?: throw SpotifyNotConnectedException("no Spotify connection")
        if (tokens.pendingUpload) tokens = uploadRotated(tokens)
        val accessToken = tokens.accessToken
        if (!forceRefresh && accessToken != null && tokens.expiresAtMs - EXPIRY_MARGIN_MS > System.currentTimeMillis()) {
            return accessToken
        }
        refresh(tokens.refreshToken, retryWithStored = true)
    }

    private suspend fun refresh(refreshToken: String, retryWithStored: Boolean): String {
        val response = try {
            accounts.refreshToken("refresh_token", refreshToken, BuildConfig.SPOTIFY_CLIENT_ID)
        } catch (e: HttpException) {
            if (e.oauthError() != "invalid_grant") throw e
            // Another device may have rotated the token already: try the one stored with the account.
            val stored = pairing.storedRefreshToken()
            if (retryWithStored && stored != null && stored != refreshToken) return refresh(stored, retryWithStored = false)
            // Revoked by the user, expired (180 days) or replaced: the pairing is useless now.
            runCatching { pairing.disconnect() }.onFailure { pairing.clearLocal() }
            throw SpotifyNotConnectedException("Spotify rejected the refresh token")
        }
        val newRefreshToken = response.refreshToken ?: refreshToken
        val tokens = SpotifyTokens(
            refreshToken = newRefreshToken,
            accessToken = response.accessToken,
            expiresAtMs = System.currentTimeMillis() + response.expiresIn * 1000L,
            pendingUpload = newRefreshToken != refreshToken,
        )
        // Saved first: the old refresh token no longer works, so the new one must not be lost.
        store.save(tokens)
        if (tokens.pendingUpload) uploadRotated(tokens)
        return response.accessToken
    }

    /** If the upload fails, it is retried on the next call; until then the database copy is stale. */
    private suspend fun uploadRotated(tokens: SpotifyTokens): SpotifyTokens =
        runCatching { pairing.storeRotatedRefreshToken(tokens.refreshToken) }.fold(
            onSuccess = { tokens.copy(pendingUpload = false).also { store.save(it) } },
            onFailure = { tokens },
        )
}
