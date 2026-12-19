package com.borroldan.movefm.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.json.JSONObject

// The file is excluded from backups in res/xml/backup_rules.xml and data_extraction_rules.xml;
// keep the name in sync.
private val Context.spotifyTokenStore by preferencesDataStore(name = "spotify_tokens")

data class SpotifyTokens(
    val refreshToken: String,
    val accessToken: String? = null,
    val expiresAtMs: Long = 0,
    /** True while a refresh token rotated by Spotify has not reached the database yet. */
    val pendingUpload: Boolean = false,
    /**
     * The Move.fm account (Firebase user ID) these tokens belong to, so they are never used for or
     * uploaded to another account logged in on the same phone. Null for tokens saved by older builds.
     */
    val ownerUid: String? = null,
)

/** Device-local copy of the Spotify tokens, encrypted with a Keystore key. */
@Singleton
class SpotifyTokenStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cipher: TokenCipher,
) {
    private val tokensKey = stringPreferencesKey("tokens")

    init {
        // Earlier builds kept the tokens unencrypted in this file.
        File(context.filesDir, "datastore/spotify_auth.preferences_pb").delete()
    }

    /** Null when nothing is stored or the stored data can no longer be decrypted. */
    val tokens: Flow<SpotifyTokens?> = context.spotifyTokenStore.data
        .map { prefs -> prefs[tokensKey]?.let { runCatching { decode(cipher.decrypt(it)) }.getOrNull() } }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    suspend fun save(tokens: SpotifyTokens) {
        val encrypted = cipher.encrypt(encode(tokens))
        context.spotifyTokenStore.edit { it[tokensKey] = encrypted }
    }

    suspend fun clear() {
        context.spotifyTokenStore.edit { it.clear() }
    }

    private fun encode(tokens: SpotifyTokens) = JSONObject()
        .put("refresh_token", tokens.refreshToken)
        .put("access_token", tokens.accessToken)
        .put("expires_at_ms", tokens.expiresAtMs)
        .put("pending_upload", tokens.pendingUpload)
        .put("owner_uid", tokens.ownerUid)
        .toString()

    private fun decode(json: String) = JSONObject(json).let {
        SpotifyTokens(
            refreshToken = it.getString("refresh_token"),
            accessToken = it.optString("access_token").ifEmpty { null },
            expiresAtMs = it.optLong("expires_at_ms"),
            pendingUpload = it.optBoolean("pending_upload"),
            ownerUid = it.optString("owner_uid").ifEmpty { null },
        )
    }
}
