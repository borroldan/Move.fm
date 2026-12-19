package com.borroldan.movefm.data

import com.borroldan.movefm.BuildConfig
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import com.spotify.sdk.android.auth.AuthorizationRequest
import com.spotify.sdk.android.auth.AuthorizationResponse
import com.spotify.sdk.android.auth.PKCEInformation
import com.spotify.sdk.android.auth.TokenExchangeRequest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/** Read access needed to build the listening history and statistics. */
private val SCOPES = arrayOf("user-read-recently-played", "user-top-read", "user-read-currently-playing")

private const val DATABASE_TIMEOUT_MS = 10_000L
private const val CONNECTION_WAIT_MS = 3_000L

private val CLIENT_ID_FORMAT = Regex("[0-9a-fA-F]{32}")

class SpotifyAuthException(message: String) : Exception(message)

/**
 * The tokens this device should keep while [uid] is logged in (null: nobody is), given the local
 * copy and the refresh token stored with the account ([stored]); null means none. Tokens of another
 * account are dropped. After logging out, only a rotated token that has not reached its owner's
 * account yet is kept, bound to that owner.
 */
internal fun syncedTokens(uid: String?, local: SpotifyTokens?, stored: String?): SpotifyTokens? {
    if (uid == null) return local?.takeIf { it.pendingUpload && it.ownerUid != null }
    // Tokens from older builds have no owner: they belong to whoever is logged in now.
    val mine = local?.takeIf { it.ownerUid == null || it.ownerUid == uid }?.copy(ownerUid = uid)
    return when {
        // This device holds a newer, rotated token that it could not upload yet.
        mine?.pendingUpload == true -> mine
        stored == null -> null
        stored == mine?.refreshToken -> mine
        else -> SpotifyTokens(stored, ownerUid = uid)
    }
}

/**
 * Pairs the Move.fm account with one Spotify account, using the Authorization Code flow with
 * PKCE, so the app needs no client secret. The Spotify auth library signs in through the
 * installed Spotify app, or falls back to the browser when the app is missing.
 *
 * The pairing (the refresh token) is stored under the user's Firebase node, so it follows the
 * Move.fm account to other devices. Each device keeps an encrypted local copy that is kept in sync
 * with the database and works offline.
 */
@Singleton
class SpotifyAuthRepository @Inject constructor(
    private val auth: FirebaseAuth,
    private val tokenStore: SpotifyTokenStore,
) {
    /** Spotify client IDs are 32 hex digits; this also rejects placeholders such as YOUR_CLIENT_ID. */
    val isConfigured: Boolean get() = CLIENT_ID_FORMAT.matches(BuildConfig.SPOTIFY_CLIENT_ID)

    /**
     * The refresh token is what lets the app keep access, so it marks the account as connected; only
     * tokens of the logged-in account count.
     */
    val isConnected: Flow<Boolean> = combine(tokenStore.tokens, loggedInUid()) { tokens, uid ->
        tokens != null && uid != null && (tokens.ownerUid == null || tokens.ownerUid == uid)
    }.distinctUntilChanged()

    /** The logged-in Move.fm account, null if nobody is logged in. */
    val currentUid: String? get() = auth.currentUser?.uid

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

    /** Exchanges the authorization code for tokens and pairs them with the Move.fm account. */
    suspend fun completeAuthorization(code: String, codeVerifier: String) {
        val uid = auth.currentUser?.uid ?: throw SpotifyAuthException("not logged in")
        val response = withContext(Dispatchers.IO) {
            TokenExchangeRequest.Builder()
                .setClientId(BuildConfig.SPOTIFY_CLIENT_ID)
                .setCode(code)
                .setRedirectUri(BuildConfig.SPOTIFY_REDIRECT_URI)
                .setCodeVerifier(codeVerifier)
                .build()
                .execute()
        }
        val refreshToken = response.refreshToken
        if (!response.isSuccess || response.accessToken.isNullOrEmpty() || refreshToken.isNullOrEmpty()) {
            throw SpotifyAuthException(response.errorDescription ?: response.error ?: "token exchange failed")
        }
        // Saved locally first, so the database echo of the same token is a no-op.
        tokenStore.save(
            SpotifyTokens(refreshToken, response.accessToken, System.currentTimeMillis() + response.expiresIn * 1000L, ownerUid = uid),
        )
        try {
            withTimeout(DATABASE_TIMEOUT_MS) {
                spotifyNode(uid).setValue(mapOf("refreshToken" to refreshToken, "connectedAt" to ServerValue.TIMESTAMP)).await()
            }
        } catch (e: Exception) {
            tokenStore.clear()
            throw e
        }
    }

    /** Removes the pairing from the account, so no device of this user can read Spotify data any more. */
    suspend fun disconnect() {
        val uid = auth.currentUser?.uid ?: return tokenStore.clear()
        // Offline, the database applies the removal locally at once and sends it later, so the app
        // would look disconnected without the server knowing. Refuse instead, so the user can retry.
        if (!isDatabaseConnected()) throw SpotifyAuthException("database not reachable")
        withTimeout(DATABASE_TIMEOUT_MS) { spotifyNode(uid).removeValue().await() }
        tokenStore.clear()
    }

    /** The refresh token stored with the account, read from the server. */
    suspend fun storedRefreshToken(): String? {
        val uid = auth.currentUser?.uid ?: return null
        return withTimeout(DATABASE_TIMEOUT_MS) {
            spotifyNode(uid).child("refreshToken").get().await().getValue(String::class.java)
        }
    }

    /**
     * Spotify may replace the refresh token on refresh; the new one must reach the other devices. It
     * is stored only with the account it belongs to ([ownerUid]); otherwise this fails and it waits.
     */
    suspend fun storeRotatedRefreshToken(refreshToken: String, ownerUid: String?) {
        val uid = auth.currentUser?.uid ?: throw SpotifyAuthException("not logged in")
        if (ownerUid != null && ownerUid != uid) throw SpotifyAuthException("the token belongs to another account")
        withTimeout(DATABASE_TIMEOUT_MS) { spotifyNode(uid).child("refreshToken").setValue(refreshToken).await() }
    }

    /** Forgets the tokens on this device only; the account stays paired. */
    suspend fun clearLocal() = tokenStore.clear()

    /**
     * Mirrors the pairing of the logged-in user into the local store until cancelled: a connection
     * or disconnection made on another device shows up here, and logging out clears the local copy.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun keepInSync() {
        loggedInUid()
            .flatMapLatest { uid -> if (uid == null) flowOf(null to null) else storedRefreshToken(uid).map { uid to it } }
            .collectLatest { (uid, refreshToken) ->
                val local = tokenStore.tokens.first()
                val wanted = syncedTokens(uid, local, refreshToken)
                when {
                    wanted == null -> if (local != null) tokenStore.clear()
                    wanted != local -> tokenStore.save(wanted)
                }
            }
    }

    /** Waits briefly, because the connection may still be starting up right after launch. */
    private suspend fun isDatabaseConnected(): Boolean = withTimeoutOrNull(CONNECTION_WAIT_MS) {
        callbackFlow {
            val node = FirebaseDatabase.getInstance().getReference(".info/connected")
            val listener = object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    trySend(snapshot.getValue(Boolean::class.java) == true)
                }

                override fun onCancelled(error: DatabaseError) {
                    trySend(false)
                }
            }
            node.addValueEventListener(listener)
            awaitClose { node.removeEventListener(listener) }
        }.first { it }
    } ?: false

    private fun loggedInUid(): Flow<String?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser?.uid) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }.distinctUntilChanged()

    /** Emits nothing while the database is unreachable, so the local copy keeps working offline. */
    private fun storedRefreshToken(uid: String): Flow<String?> = flow {
        // Looked up when collected, so that a missing database URL is caught below as well.
        emitAll(spotifyNode(uid).child("refreshToken").values { it.getValue(String::class.java) })
    }.catch { /* Leave the local copy as it is if the database refuses access. */ }

    private fun spotifyNode(uid: String) = userNode(uid).child("spotify")
}
