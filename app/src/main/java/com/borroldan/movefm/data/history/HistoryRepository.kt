package com.borroldan.movefm.data.history

import android.content.ContentResolver
import android.net.Uri
import android.util.Log
import com.borroldan.movefm.data.spotify.SpotifyAccessTokens
import com.borroldan.movefm.data.spotify.SpotifyNotConnectedException
import com.borroldan.movefm.data.spotify.SpotifyWebApi
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import retrofit2.HttpException

private const val TAG = "MoveFmSync"
private const val DATABASE_TIMEOUT_MS = 20_000L
private const val RECENTLY_PLAYED_LIMIT = 50
private const val IMPORT_BATCH_SIZE = 500

/**
 * The listening history of the logged-in user. Spotify cannot push plays anywhere, so the app
 * asks for the recently played tracks regularly and copies the new ones to the database.
 *
 * Database layout under Users/{uid}:
 * - history/{playedAt}: one [Play]
 * - historySync/lastPlayedAt: newest play already copied (the cursor of the next sync)
 * - historySync/firstPlayedAt: oldest play the sync has seen; imports stop before it
 * - historySync/lastRunAt: server time of the last successful sync
 */
@Singleton
class HistoryRepository @Inject constructor(
    private val auth: FirebaseAuth,
    private val api: SpotifyWebApi,
    private val tokens: SpotifyAccessTokens,
) {
    // The background job and a pull-to-refresh may run at the same time.
    private val syncMutex = Mutex()

    /** Copies the plays that are new since the last sync; returns how many were added. */
    suspend fun sync(): Int = syncMutex.withLock {
        val user = userNode()
        val state = withTimeout(DATABASE_TIMEOUT_MS) { user.child("historySync").get().await() }
        val cursor = state.child("lastPlayedAt").getValue(Long::class.java)
        val response = withAccessToken { token -> api.recentlyPlayed("Bearer $token", RECENTLY_PLAYED_LIMIT, cursor) }
        val listed = response.toPlays().filter { cursor == null || it.playedAt > cursor }
        // Listens that live tracking already saved are not saved again under Spotify's time.
        val live = if (listed.isEmpty()) emptyList() else liveAround(user, listed.minOf { it.playedAt - (it.durationMs ?: 0) }, listed.maxOf { it.playedAt })
        val plays = listed.filter { candidate -> live.none { isSameListen(it, candidate) } }
        Log.d(TAG, "Spotify returned ${response.items.size} recent plays, ${plays.size} new")

        val updates = HashMap<String, Any?>()
        plays.forEach { updates["history/${it.key}"] = it.toDatabaseValue() }
        if (listed.isNotEmpty()) {
            // The cursor follows Spotify's list, including listens that were already saved live.
            updates["historySync/lastPlayedAt"] = listed.maxOf { it.playedAt }
            if (!state.hasChild("firstPlayedAt")) updates["historySync/firstPlayedAt"] = listed.minOf { it.playedAt }
        }
        updates["historySync/lastRunAt"] = ServerValue.TIMESTAMP
        // One multi-path write: the plays and the moved cursor are saved together or not at all.
        withTimeout(DATABASE_TIMEOUT_MS) { user.updateChildren(updates).await() }
        plays.size
    }

    /** The newest [limit] plays, newest first, updated live. */
    fun recentPlays(limit: Int): Flow<List<Play>> = callbackFlow {
        val query = userNode().child("history").orderByKey().limitToLast(limit)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                trySend(snapshot.children.mapNotNull(::readPlay).reversed())
            }

            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }
        query.addValueEventListener(listener)
        awaitClose { query.removeEventListener(listener) }
    }

    data class ImportResult(val imported: Int, val skipped: Int, val files: Int)

    /**
     * Imports Spotify's personal data download: the history JSON files, or the ZIP archive as
     * downloaded. [onProgress] receives the number of plays written so far.
     */
    suspend fun import(resolver: ContentResolver, uris: List<Uri>, onProgress: (Int) -> Unit): ImportResult =
        withContext(Dispatchers.IO) {
            val user = userNode()
            suspend fun firstSynced() = withTimeout(DATABASE_TIMEOUT_MS) {
                user.child("historySync/firstPlayedAt").get().await().getValue(Long::class.java)
            }
            // The boundary between imported and synced plays comes from the first sync, so sync
            // first; otherwise the two could store the same listen under slightly different times.
            val before = firstSynced() ?: run { runCatching { sync() }; firstSynced() }
            val parser = StreamingHistoryParser()
            var imported = 0
            var skipped = 0
            var files = 0
            suspend fun importFile(input: InputStream) {
                val result = parser.parse(input, before)
                files++
                skipped += result.skipped
                result.plays.chunked(IMPORT_BATCH_SIZE).forEach { batch ->
                    val updates = batch.associate { "history/${it.key}" to it.toDatabaseValue() }
                    withTimeout(DATABASE_TIMEOUT_MS) { user.updateChildren(updates).await() }
                    imported += batch.size
                    onProgress(imported)
                }
            }
            for (uri in uris) {
                val stream = resolver.openInputStream(uri) ?: continue
                stream.buffered().use { input ->
                    if (isZip(resolver, uri)) {
                        val zip = ZipInputStream(input)
                        generateSequence { zip.nextEntry }.forEach { entry ->
                            // The parser must not close the ZIP stream, only read the current entry.
                            if (!entry.isDirectory && StreamingHistoryParser.isHistoryFile(entry.name)) {
                                importFile(NonClosingInputStream(zip))
                            }
                        }
                    } else {
                        importFile(input)
                    }
                }
            }
            ImportResult(imported, skipped, files)
        }

    /**
     * Saves a listen found by live tracking, unless it is already there, for example because
     * another device tracked it too. Returns whether it was saved.
     */
    suspend fun saveLive(play: Play): Boolean {
        val user = userNode()
        val nearby = withTimeout(DATABASE_TIMEOUT_MS) {
            user.child("history").orderByKey()
                .startAt(Play.keyOf(play.playedAt - LIVE_MATCH_MS)).endAt(Play.keyOf(play.playedAt + LIVE_MATCH_MS))
                .get().await()
        }.children.mapNotNull(::readPlay)
        if (nearby.any { isSameLiveListen(it, play) }) return false
        withTimeout(DATABASE_TIMEOUT_MS) { user.child("history/${play.key}").setValue(play.toDatabaseValue()).await() }
        return true
    }

    /** Live listens that started between [from] (minus a margin) and [to]. */
    private suspend fun liveAround(user: DatabaseReference, from: Long, to: Long): List<Play> =
        withTimeout(DATABASE_TIMEOUT_MS) {
            user.child("history").orderByKey()
                .startAt(Play.keyOf(from - LIVE_MATCH_MS * 2)).endAt(Play.keyOf(to + LIVE_MATCH_MS * 2))
                .get().await()
        }.children.mapNotNull(::readPlay).filter { it.source == Play.SOURCE_LIVE }

    /**
     * Deletes every imported play and keeps the synced ones. Imports only cover the time before the
     * first synced play, so only that part of the history has to be read.
     */
    suspend fun removeImported(): Int = withContext(Dispatchers.IO) {
        val user = userNode()
        val firstSynced = withTimeout(DATABASE_TIMEOUT_MS) {
            user.child("historySync/firstPlayedAt").get().await().getValue(Long::class.java)
        }
        val query = user.child("history").orderByKey()
            .let { q -> firstSynced?.let { q.endBefore(Play.keyOf(it)) } ?: q }
        val imported = withTimeout(DATABASE_TIMEOUT_MS) { query.get().await() }.children
            .filter { it.child("source").getValue(String::class.java) == Play.SOURCE_IMPORT }
            .mapNotNull { it.key }
        imported.chunked(IMPORT_BATCH_SIZE).forEach { keys ->
            val updates = keys.associate { "history/$it" to null }
            withTimeout(DATABASE_TIMEOUT_MS) { user.updateChildren(updates).await() }
        }
        imported.size
    }

    private fun isZip(resolver: ContentResolver, uri: Uri): Boolean =
        resolver.getType(uri)?.contains("zip") == true || uri.lastPathSegment?.endsWith(".zip", ignoreCase = true) == true

    /** On 401 the access token may have been revoked early: refresh once and try again. */
    private suspend fun <T> withAccessToken(call: suspend (String) -> T): T = try {
        call(tokens.accessToken())
    } catch (e: HttpException) {
        if (e.code() != 401) throw e
        call(tokens.accessToken(forceRefresh = true))
    }

    private fun userNode() = FirebaseDatabase.getInstance().getReference("Users")
        .child(auth.currentUser?.uid ?: throw SpotifyNotConnectedException("not logged in"))

    private fun readPlay(snapshot: DataSnapshot): Play? {
        val playedAt = snapshot.child("playedAt").getValue(Long::class.java) ?: snapshot.key?.toLongOrNull() ?: return null
        val title = snapshot.child("title").getValue(String::class.java) ?: return null
        return Play(
            playedAt = playedAt,
            title = title,
            artists = snapshot.child("artists").children.mapNotNull { artist ->
                artist.child("name").getValue(String::class.java)?.let { ArtistRef(artist.child("id").getValue(String::class.java), it) }
            },
            trackId = snapshot.child("trackId").getValue(String::class.java),
            album = snapshot.child("album").getValue(String::class.java),
            imageUrl = snapshot.child("imageUrl").getValue(String::class.java),
            durationMs = snapshot.child("durationMs").getValue(Long::class.java),
            source = snapshot.child("source").getValue(String::class.java) ?: Play.SOURCE_SPOTIFY_API,
        )
    }
}

private class NonClosingInputStream(private val input: InputStream) : InputStream() {
    override fun read() = input.read()
    override fun read(b: ByteArray, off: Int, len: Int) = input.read(b, off, len)
    override fun close() = Unit
}
