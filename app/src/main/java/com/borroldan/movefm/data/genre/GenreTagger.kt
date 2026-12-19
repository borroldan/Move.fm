package com.borroldan.movefm.data.genre

import android.util.Log
import com.borroldan.movefm.data.history.HistoryRepository
import com.borroldan.movefm.data.history.Play
import com.borroldan.movefm.data.history.readPlay
import com.borroldan.movefm.data.spotify.SpotifyNotConnectedException
import com.borroldan.movefm.data.stats.FirstSeenIndex
import com.borroldan.movefm.data.stats.STATS_CACHE
import com.borroldan.movefm.data.stats.summaryPathsAt
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseException
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private const val DATABASE_TIMEOUT_MS = 20_000L
private const val PAGE_SIZE = 50
private const val QUEUE_VERSION = 2

/** Raise when the rules for original years change, so that the stored years are found again. */
private const val YEARS_VERSION = 2

/** Raise when the first-seen index changes form, so that it is rebuilt. */
private const val FIRST_SEEN_VERSION = 1

/**
 * Raise when the way genres are found changes, so that every listen is tagged again. 2: all sources
 * are combined, and names take the genre map's spelling.
 */
private const val GENRES_VERSION = 2

/**
 * Stores the genres of each listen and counts them per month, for the statistics.
 *
 * Database layout under Users/{uid}:
 * - history/{playedAt}/genres, genresAt: the listen's genres and when they were added (written once,
 *   except that a listen without genres may be looked up again after [UNKNOWN_RETRY_MS])
 * - trackGenres/{trackKey}: genres of a song already looked up, so repeated listens need no lookup
 * - genreCounts/{yyyy-MM}/{genre}: how many listens of that month had the genre
 * - genreUnknown/{playedAt}: the retry queue of listens without genres: when to try next, and how
 *   many times they had none
 * - genreSync/cursor: the last listen the background pass has dealt with
 * - genreSync/retryBudget: how many listens were tried again today (the daily limit)
 * - genreSync/queueVersion: the form of the retry queue, so that older forms are rebuilt once
 * - history/{playedAt}/originalYear: the year the song first came out, 0 if unknown
 * - trackGenres/{trackKey}/year: the earliest year Discogs knows for the song, 0 if none
 * - genreSync/yearsVersion: the rules the stored years were found with; older ones are found again
 * - genreSync/genresVersion: the rules the stored genres were found with ([GENRES_VERSION]); older
 *   ones are cleared with everything counted from them, and found again
 * - firstSeen/artists/{name}, firstSeen/genres/{genre}: the first listen of each (see [FirstSeenIndex]),
 *   updated as the pass walks the history; genreSync/firstSeenVersion rebuilds it when raised
 *
 * Saved statistics summaries ([STATS_CACHE]) of periods whose data changes here are dropped.
 */
@Singleton
class GenreTagger @Inject constructor(
    private val auth: FirebaseAuth,
    private val lookup: GenreLookup,
    private val history: HistoryRepository,
) {
    // The background pass and the details view may tag the same listen at the same time.
    private val mutex = Mutex()

    /** The listen's genres: the stored ones, or a lookup that is stored right away. */
    suspend fun genresOf(play: Play): GenreResult {
        play.genres?.let { return resultOf(it) }
        return mutex.withLock { tag(userNode(), play, cursor = null) }
    }

    /** The song's original year (0 if unknown): the stored one, or found and stored now; null if a source failed. */
    // Songs settled in the running genre pass (used only by it, under the mutex); the song list in the database stays the source.
    private val songGenres = HashMap<String, GenreResult>()
    private val songYears = HashMap<String, Int>()

    suspend fun originalYearOf(play: Play): Int? {
        play.originalYear?.let { return it }
        return mutex.withLock { addYear(userNode(), play) }
    }

    /**
     * Walks the listens oldest first, continuing from the saved cursor: tags those without genres,
     * adds missing years, and keeps the first-seen index up to date. Returns false if it stopped
     * early, at [deadline] or because no source could be reached.
     */
    suspend fun tagPending(deadline: Long): Boolean {
        val user = userNode()
        if (read(user.child("genreSync/yearsVersion")).getValue(Int::class.java) != YEARS_VERSION) resetYears(user)
        if (read(user.child("genreSync/genresVersion")).getValue(Int::class.java) != GENRES_VERSION) resetGenres(user)
        if (read(user.child("genreSync/firstSeenVersion")).getValue(Int::class.java) != FIRST_SEEN_VERSION) {
            // Rebuilt by one more walk through the whole history.
            val reset = mapOf(FirstSeenIndex.PATH to null, "genreSync/cursor" to null, "genreSync/firstSeenVersion" to FIRST_SEEN_VERSION)
            withTimeout(DATABASE_TIMEOUT_MS) { user.updateChildren(reset).await() }
        }
        val seen = FirstSeenIndex.fromValue(read(user.child(FirstSeenIndex.PATH)).value)
        var cursor = read(user.child("genreSync/cursor")).getValue(String::class.java)
        // Songs already settled in this pass: a big import repeats the same songs many times.
        songGenres.clear()
        songYears.clear()
        var done = 0
        var tagged = 0
        var dated = 0
        Log.i(GENRE_TAG, "Genre pass starts ${if (cursor == null) "from the beginning" else "after the saved cursor"}")
        while (true) {
            val query = user.child("history").orderByKey().let { q -> cursor?.let { q.startAfter(it) } ?: q }
            val page = read(query.limitToFirst(PAGE_SIZE)).children.toList()
            if (page.isEmpty()) {
                Log.i(GENRE_TAG, "Genre pass finished: $tagged listens tagged, $done already had genres, $dated got their year")
                return try {
                    retryUnknown(user, deadline)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // For example, the database rules with the queue's index are not published yet.
                    // New listens are tagged regardless, so this must not make the whole job fail.
                    Log.w(GENRE_TAG, "Retrying unknown listens failed", e)
                    true
                }
            }
            for (snapshot in page) {
                val key = snapshot.key ?: continue
                val play = readPlay(snapshot)
                if (play?.genres != null) done++
                var genres = play?.genres
                if (play != null && play.genres == null) {
                    tagged++
                    if (System.currentTimeMillis() > deadline) return stopAt(user, cursor, seen)
                    val result = mutex.withLock { tag(user, play, cursor = key, fresh = snapshot) }
                    if (result is GenreResult.Failed) return stopAt(user, cursor, seen)
                    genres = (result as? GenreResult.Found)?.genres.orEmpty()
                }
                if (play != null && play.originalYear == null) {
                    dated++
                    if (System.currentTimeMillis() > deadline) return stopAt(user, cursor, seen)
                    if (mutex.withLock { addYear(user, play, fresh = snapshot) } == null) return stopAt(user, cursor, seen)
                }
                if (play != null) seen.note(play.playedAt, play.artists.firstOrNull()?.name, genres.orEmpty())
                cursor = key
            }
            val updates = HashMap<String, Any?>(seen.drain()).apply { put("genreSync/cursor", cursor) }
            withTimeout(DATABASE_TIMEOUT_MS) { user.updateChildren(updates).await() }
        }
    }

    /**
     * Looks up again the listens whose turn in the retry queue has come, at most [DAILY_RETRY_LIMIT]
     * per day across the user's devices.
     */
    private suspend fun retryUnknown(user: DatabaseReference, deadline: Long): Boolean {
        migrateQueue(user)
        val today = dayOf(System.currentTimeMillis())
        val budget = read(user.child("genreSync/retryBudget"))
        var used = if (budget.child("day").getValue(String::class.java) == today) budget.child("used").getValue(Int::class.java) ?: 0 else 0
        val usedBefore = used
        val attempted = HashSet<String>()
        var found = 0
        try {
            while (used < DAILY_RETRY_LIMIT) {
                val due = user.child("genreUnknown").orderByChild("next").endAt(System.currentTimeMillis().toDouble())
                // Keys already tried in this run are skipped, for example if the database refused the write.
                val entries = read(due.limitToFirst(PAGE_SIZE)).children.filter { it.key?.let(attempted::add) == true }
                if (entries.isEmpty()) break
                for (entry in entries) {
                    if (used >= DAILY_RETRY_LIMIT) break
                    if (System.currentTimeMillis() > deadline) return false
                    val key = entry.key ?: continue
                    val play = readPlay(read(user.child("history/$key")))
                    if (play == null || !play.genres.isNullOrEmpty()) {
                        // The listen was deleted, or another device found its genres; drop it from the queue.
                        withTimeout(DATABASE_TIMEOUT_MS) { user.child("genreUnknown/$key").removeValue().await() }
                        continue
                    }
                    used++
                    val tries = entry.child("tries").getValue(Int::class.java) ?: 1
                    when (val result = mutex.withLock { tag(user, play, cursor = null, retryTries = tries) }) {
                        is GenreResult.Failed -> return false
                        is GenreResult.Found -> {
                            found++
                            afterLateGenres(user, play, result.genres)
                        }
                        GenreResult.Unknown -> Unit
                    }
                }
            }
            return true
        } finally {
            if (used > usedBefore) {
                Log.i(GENRE_TAG, "Genre retry: ${used - usedBefore} listens tried again, $found found; $used of $DAILY_RETRY_LIMIT used today")
                withContext(NonCancellable) {
                    withTimeout(DATABASE_TIMEOUT_MS) { user.child("genreSync/retryBudget").setValue(mapOf("day" to today, "used" to used)).await() }
                }
            }
        }
    }

    /**
     * Rebuilds the retry queue from the history once per user, in its current form: for listens that
     * were tagged without genres before the queue existed, or before it had retry counts.
     */
    private suspend fun migrateQueue(user: DatabaseReference) {
        if (read(user.child("genreSync/queueVersion")).getValue(Int::class.java) == QUEUE_VERSION) return
        withTimeout(DATABASE_TIMEOUT_MS) {
            user.updateChildren(mapOf("genreUnknown" to null, "genreSync/unknownIndexed" to null)).await()
        }
        var cursor: String? = null
        while (true) {
            val query = user.child("history").orderByKey().let { q -> cursor?.let { q.startAfter(it) } ?: q }
            val page = read(query.limitToFirst(PAGE_SIZE * 10)).children.toList()
            if (page.isEmpty()) break
            val updates = HashMap<String, Any?>()
            page.filter { it.hasChild("genresAt") && !it.hasChild("genres") }.forEach {
                val taggedAt = it.child("genresAt").getValue(Long::class.java) ?: System.currentTimeMillis()
                updates["genreUnknown/${it.key}"] = mapOf("next" to nextGenreRetry(taggedAt, 1), "tries" to 1)
            }
            if (updates.isNotEmpty()) withTimeout(DATABASE_TIMEOUT_MS) { user.updateChildren(updates).await() }
            cursor = page.last().key
        }
        withTimeout(DATABASE_TIMEOUT_MS) { user.child("genreSync/queueVersion").setValue(QUEUE_VERSION).await() }
    }

    /**
     * Finds and stores the listen's original year; returns it (0 if unknown), or null if Discogs or
     * the database could not be reached. Songs are looked up once; repeated listens use the stored year.
     */
    private suspend fun addYear(user: DatabaseReference, play: Play, fresh: DataSnapshot? = null): Int? {
        val node = user.child("history/${play.key}")
        // The genre pass has just read the listen; elsewhere it is read again.
        val current = fresh ?: read(node)
        // Deleted meanwhile: nothing to store.
        if (!current.hasChild("title")) return 0
        current.child("originalYear").getValue(Int::class.java)?.let { return it }

        val key = trackKey(play.trackId, play.artists.firstOrNull()?.name, play.title)
        val known = (if (fresh != null) songYears[key] else null) ?: read(user.child("trackGenres/$key/year")).getValue(Int::class.java)
        val discogsYear = known ?: try {
            lookup.firstYear(play) ?: 0
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(GENRE_TAG, "The release year could not be looked up", e)
            return null
        }
        var albumDate = play.releaseDate ?: current.child("releaseDate").getValue(String::class.java)
        // Older listens have no album date yet; it only matters if Discogs does not know the song.
        if (discogsYear == 0 && albumDate == null) albumDate = history.releaseDateOf(play)
        val year = originalYear(discogsYear, albumDate)

        val updates = HashMap<String, Any?>()
        updates["history/${play.key}/originalYear"] = year
        if (known == null && lookup.findsYears) updates["trackGenres/$key/year"] = discogsYear
        withTimeout(DATABASE_TIMEOUT_MS) { user.updateChildren(updates).await() }
        if (fresh != null && (known != null || lookup.findsYears)) songYears[key] = discogsYear
        return year
    }

    /**
     * Clears the stored years, so that one more walk through the whole history finds them again
     * under the current rules ([YEARS_VERSION]). The first time, it adds years to older listens.
     */
    private suspend fun resetYears(user: DatabaseReference) {
        for ((list, field) in listOf("history" to "originalYear", "trackGenres" to "year")) {
            var cursor: String? = null
            while (true) {
                val query = user.child(list).orderByKey().let { q -> cursor?.let { q.startAfter(it) } ?: q }
                val page = read(query.limitToFirst(PAGE_SIZE * 10)).children.toList()
                if (page.isEmpty()) break
                val updates = page.filter { it.hasChild(field) }.associate { "$list/${it.key}/$field" to null }
                if (updates.isNotEmpty()) withTimeout(DATABASE_TIMEOUT_MS) { user.updateChildren(updates).await() }
                cursor = page.last().key
            }
        }
        val done = mapOf(
            "genreSync/cursor" to null,
            "genreSync/yearsVersion" to YEARS_VERSION,
            "genreSync/yearsAdded" to null,
            // The saved summaries count decades by the old years.
            STATS_CACHE to null,
        )
        withTimeout(DATABASE_TIMEOUT_MS) { user.updateChildren(done).await() }
        Log.i(GENRE_TAG, "Stored release years were cleared to be found again")
    }

    /**
     * Clears the stored genres and everything counted from them, so that one more walk through the
     * whole history tags every listen again under the current rules ([GENRES_VERSION]). The database
     * rules accept new genres on a listen whose genres were removed. Release years stay.
     */
    private suspend fun resetGenres(user: DatabaseReference) {
        for ((list, fields) in listOf("history" to listOf("genres", "genresAt"), "trackGenres" to listOf("genres", "at"))) {
            var cursor: String? = null
            var cleared = 0
            while (true) {
                val query = user.child(list).orderByKey().let { q -> cursor?.let { q.startAfter(it) } ?: q }
                val page = read(query.limitToFirst(PAGE_SIZE * 10)).children.toList()
                if (page.isEmpty()) break
                val updates = HashMap<String, Any?>()
                for (item in page) for (field in fields) if (item.hasChild(field)) updates["$list/${item.key}/$field"] = null
                if (updates.isNotEmpty()) withTimeout(DATABASE_TIMEOUT_MS) { user.updateChildren(updates).await() }
                cleared += updates.size
                cursor = page.last().key
            }
            Log.i(GENRE_TAG, "Genres cleared in $list: $cleared fields")
        }
        val done = mapOf(
            "genreCounts" to null,
            "genreUnknown" to null,
            "genreSync/retryBudget" to null,
            "genreSync/cursor" to null,
            // Rebuilt by the same walk, with the new genre names.
            FirstSeenIndex.PATH to null,
            STATS_CACHE to null,
            "genreSync/genresVersion" to GENRES_VERSION,
        )
        withTimeout(DATABASE_TIMEOUT_MS) { user.updateChildren(done).await() }
        Log.i(GENRE_TAG, "Stored genres were cleared to be found again")
    }

    /** Saves where the pass stopped, with the first-seen changes of the listens before it. */
    private suspend fun stopAt(user: DatabaseReference, cursor: String?, seen: FirstSeenIndex): Boolean {
        val updates = HashMap<String, Any?>(seen.drain()).apply { put("genreSync/cursor", cursor) }
        withTimeout(DATABASE_TIMEOUT_MS) { user.updateChildren(updates).await() }
        return false
    }

    /**
     * A listen that got genres long after it was played, on a retry: its genres may be heard
     * earlier than the index knew, and the saved summaries of its week and month are out of date.
     */
    private suspend fun afterLateGenres(user: DatabaseReference, play: Play, genres: List<String>) {
        val updates = HashMap<String, Any?>()
        for (genre in genres) {
            val path = "${FirstSeenIndex.PATH}/genres/${genreKey(genre)}"
            val known = read(user.child(path)).getValue(Long::class.java)
            if (known == null || known > play.playedAt) updates[path] = play.playedAt
        }
        summaryPathsAt(play.playedAt, ZoneId.systemDefault()).forEach { updates[it] = null }
        withTimeout(DATABASE_TIMEOUT_MS) { user.updateChildren(updates).await() }
    }

    /**
     * [retryTries] is 0 for a first lookup. Otherwise it is how many times the listen has had no
     * genres, and a listen stored without genres is looked up again once [UNKNOWN_RETRY_MS] has passed.
     */
    private suspend fun tag(
        user: DatabaseReference,
        play: Play,
        cursor: String?,
        retryTries: Int = 0,
        fresh: DataSnapshot? = null,
    ): GenreResult {
        val node = user.child("history/${play.key}")
        // A listen tagged meanwhile by another device is caught by the database rules below.
        val current = fresh ?: read(node)
        if (current.hasChild("genresAt")) {
            val stored = genresIn(current)
            val taggedAt = current.child("genresAt").getValue(Long::class.java) ?: 0L
            val due = retryTries > 0 && stored.isEmpty() && System.currentTimeMillis() - taggedAt >= UNKNOWN_RETRY_MS
            if (!due) return resultOf(stored)
        }

        val key = trackKey(play.trackId, play.artists.firstOrNull()?.name, play.title)
        val cached = if (fresh != null) songGenres[key] else null
        val known = cached ?: knownSong(read(user.child("trackGenres/$key")))
        if (known != null && cached == null) Log.i(GENRE_TAG, "Genres from the saved song list: ${if (known is GenreResult.Found) "found" else "unknown"}")
        val result = known ?: lookup.lookUp(play)
        if (result is GenreResult.Failed) return result
        val genres = (result as? GenreResult.Found)?.genres.orEmpty()

        // One multi-path write: the listen's genres, the song cache and the counts change together.
        val updates = HashMap<String, Any?>()
        updates["history/${play.key}/genresAt"] = ServerValue.TIMESTAMP
        updates["history/${play.key}/genres"] = genres.ifEmpty { null }
        if (known == null) {
            updates["trackGenres/$key/genres"] = genres.ifEmpty { null }
            updates["trackGenres/$key/at"] = ServerValue.TIMESTAMP
        }
        countChanges(listOf(play.playedAt to genres), sign = 1).forEach { (path, n) -> updates[path] = ServerValue.increment(n) }
        // Listens without genres wait in the retry queue, each time longer; found ones leave it.
        val nextRetry = if (genres.isEmpty()) nextGenreRetry(System.currentTimeMillis(), retryTries + 1) else null
        updates["genreUnknown/${play.key}"] = nextRetry?.let { mapOf("next" to it, "tries" to retryTries + 1) }
        cursor?.let { updates["genreSync/cursor"] = it }
        try {
            withTimeout(DATABASE_TIMEOUT_MS) { user.updateChildren(updates).await() }
            if (fresh != null) songGenres[key] = result
        } catch (e: DatabaseException) {
            // The database rules accept genres only once per listen (or again for an unknown listen
            // after the retry time), and only for a listen that still exists: another device was
            // faster, or the listen was deleted meanwhile.
            Log.i(GENRE_TAG, "Genres were not saved: ${e.message}")
            return storedOn(node) ?: GenreResult.Unknown
        }
        return result
    }

    private suspend fun storedOn(node: DatabaseReference): GenreResult? {
        val snapshot = read(node)
        if (!snapshot.hasChild("genresAt")) return null
        return resultOf(genresIn(snapshot))
    }

    private fun genresIn(play: DataSnapshot) = play.child("genres").children.mapNotNull { it.getValue(String::class.java) }

    /** A song looked up before; one that no source knew is tried again after a while. */
    private fun knownSong(snapshot: DataSnapshot): GenreResult? {
        if (!snapshot.exists()) return null
        val genres = snapshot.child("genres").children.mapNotNull { it.getValue(String::class.java) }
        if (genres.isNotEmpty()) return GenreResult.Found(genres, "stored")
        val at = snapshot.child("at").getValue(Long::class.java) ?: return null
        return if (System.currentTimeMillis() - at < UNKNOWN_RETRY_MS) GenreResult.Unknown else null
    }

    private fun resultOf(genres: List<String>) = if (genres.isEmpty()) GenreResult.Unknown else GenreResult.Found(genres)

    private suspend fun read(query: com.google.firebase.database.Query): DataSnapshot =
        withTimeout(DATABASE_TIMEOUT_MS) { query.get().await() }

    private fun userNode() = FirebaseDatabase.getInstance().getReference("Users")
        .child(auth.currentUser?.uid ?: throw SpotifyNotConnectedException("not logged in"))
}
