package com.borroldan.movefm.data.stats

import android.util.Log
import com.borroldan.movefm.data.history.Play
import com.borroldan.movefm.data.history.readPlay
import com.borroldan.movefm.data.history.thumbnail
import com.borroldan.movefm.data.spotify.SpotifyAccessTokens
import com.borroldan.movefm.data.spotify.SpotifyNotConnectedException
import com.borroldan.movefm.data.spotify.SpotifyWebApi
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.Query
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.IsoFields
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import retrofit2.HttpException

private const val TAG = "MoveFmStats"
private const val DATABASE_TIMEOUT_MS = 30_000L

/** Saved for periods without a share outside the comfort zone (no genre listening, or nothing to compare with). */
private const val NO_VALUE = -1.0

/** Missing summaries more than this far apart are counted from separate history queries. */
private const val MAX_QUERY_GAP_DAYS = 31L

/** How many missing comfort values one step of the background fill computes. */
private const val FILL_STEP = 12

/** Where artist pictures from Spotify are kept, by Spotify artist ID. */
private const val ARTIST_IMAGES = "artistImages"

private val SPOTIFY_ID = Regex("[0-9A-Za-z]{1,40}")

/**
 * Loads what the statistics page needs. Weeks and months are counted from the listening history;
 * once a period is over, every listen in it has its genres and year, and the history sync has run
 * after its end, its summary is saved under [STATS_CACHE] and later read instead of the listens.
 * Years are put together from their months. Each finished period's share outside the comfort zone
 * is saved under [COMFORT_CACHE]; [fillComfortHistory] computes it for the whole history.
 */
@Singleton
class StatsRepository @Inject constructor(
    private val auth: FirebaseAuth,
    private val api: SpotifyWebApi,
    private val tokens: SpotifyAccessTokens,
) {

    suspend fun load(period: StatsPeriod, zone: ZoneId = ZoneId.systemDefault()): StatsData = withContext(Dispatchers.IO) {
        val user = userNode()
        val today = LocalDate.now(zone)
        val needed: List<StatsPeriod> = when (period.kind) {
            PeriodKind.YEAR -> period.months() + period.previous().months()
            else -> (period.trendPeriods() + period.usualPeriods()).distinct()
        }
        val (loaded, seen, stored) = coroutineScope {
            val summaries = async { summaries(user, needed, zone, today) }
            val seen = async { read(user.child(FirstSeenIndex.PATH)).value }
            val stored = async { storedComfort(user, zone) }
            Triple(summaries.await(), seen.await(), stored.await())
        }
        // The usual periods' own values, computed now if the background fill has not reached them yet.
        val usual = if (period.kind == PeriodKind.YEAR) listOf(period.previous()) else period.usualPeriods()
        val known = stored[period.kind].orEmpty()
        val missing = usual.filter { it.end <= today && comfortKey(it) !in known }
        val computed = if (missing.isEmpty()) emptyMap() else computeComfort(user, missing, zone, today)
        val history = (known + computed.mapKeys { comfortKey(it.key) })
            .mapNotNull { (key, value) -> periodOf(period.kind, key)?.let { it to value } }
            .filter { it.second >= 0.0 }
            .sortedBy { it.first.start }

        fun of(p: StatsPeriod) = loaded.summaries[p] ?: PeriodSummary()
        fun ofYear(p: StatsPeriod) = mergeMonths(p.months().map(::of))
        fun withListens(list: List<Pair<StatsPeriod, PeriodSummary>>) = list.filter { it.second.listens > 0 }

        val node = seen as? Map<*, *>
        val isCurrent = today in period
        val isYear = period.kind == PeriodKind.YEAR
        StatsData(
            period = period,
            current = if (isYear) ofYear(period) else of(period),
            usual = withListens(if (isYear) listOf(period.previous() to ofYear(period.previous())) else period.usualPeriods().map { it to of(it) }),
            trend = (if (isYear) period.months() else period.trendPeriods()).map { it to of(it) },
            comfort = withListens(period.comfortPeriods().map { it to of(it) }),
            comfortHistory = history,
            firstArtists = FirstSeenIndex.times(node?.get("artists")),
            firstGenres = FirstSeenIndex.times(node?.get("genres")),
            zone = zone,
            isCurrent = isCurrent,
            elapsedBuckets = if (!isCurrent) null else if (isYear) today.monthValue else of(period).days,
        )
    }

    /** Summaries of [periods] (weeks or months): saved ones where possible, the rest counted from the history. */
    suspend fun summariesOf(periods: List<StatsPeriod>, zone: ZoneId = ZoneId.systemDefault()): Map<StatsPeriod, PeriodSummary> =
        withContext(Dispatchers.IO) { summaries(userNode(), periods, zone, LocalDate.now(zone)).summaries }

    /** The time of the first listen, or null if there is none. */
    suspend fun firstListenAt(): Long? = withContext(Dispatchers.IO) {
        read(userNode().child("history").orderByKey().limitToFirst(1)).children.firstOrNull()?.key?.toLongOrNull()
    }

    /**
     * Saves the share outside the comfort zone of every finished week, month and year since the
     * first listen, so the page can show the whole way from the start. Runs in the background
     * after the genre pass; stops at [deadline] and continues next time. Returns false if it did.
     */
    suspend fun fillComfortHistory(deadline: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean = withContext(Dispatchers.IO) {
        val user = userNode()
        val today = LocalDate.now(zone)
        val first = read(user.child("history").orderByKey().limitToFirst(1)).children.firstOrNull()?.key?.toLongOrNull()
            ?: return@withContext true
        val firstDay = Instant.ofEpochMilli(first).atZone(zone).toLocalDate()
        val syncedUntil = read(user.child("historySync/lastRunAt")).getValue(Long::class.java) ?: 0L
        val stored = storedComfort(user, zone)
        var filled = 0
        for (kind in listOf(PeriodKind.WEEK, PeriodKind.MONTH, PeriodKind.YEAR)) {
            val known = stored[kind].orEmpty()
            val missing = generateSequence(StatsPeriod.containing(kind, firstDay)) { it.next() }
                .takeWhile { it.end <= today && it.endMillis(zone) <= syncedUntil }
                .filter { comfortKey(it) !in known }
                .toList()
            for (step in missing.chunked(FILL_STEP)) {
                if (System.currentTimeMillis() > deadline) {
                    Log.i(TAG, "Comfort history: $filled periods done, the rest next time")
                    return@withContext false
                }
                filled += computeComfort(user, step, zone, today).size
            }
        }
        if (filled > 0) Log.i(TAG, "Comfort history: $filled periods done")
        true
    }

    /**
     * The shares outside the comfort zone of finished [periods], each against its own comfort
     * periods. A value is saved once every summary it was computed from is saved, so final.
     */
    private suspend fun computeComfort(
        user: DatabaseReference,
        periods: List<StatsPeriod>,
        zone: ZoneId,
        today: LocalDate,
    ): Map<StatsPeriod, Double> {
        fun parts(p: StatsPeriod): List<StatsPeriod> =
            (if (p.kind == PeriodKind.YEAR) p.months() else listOf(p)) + p.comfortPeriods()
        val loaded = summaries(user, periods.flatMap(::parts).distinct(), zone, today)
        fun of(p: StatsPeriod) = loaded.summaries[p] ?: PeriodSummary()
        val result = HashMap<StatsPeriod, Double>()
        val updates = HashMap<String, Any?>()
        for (p in periods) {
            val current = if (p.kind == PeriodKind.YEAR) mergeMonths(p.months().map(::of)) else of(p)
            val past = p.comfortPeriods().map(::of).filter { it.listens > 0 }.map { it.genres }
            val value = outsideCore(current.genres, past) ?: NO_VALUE
            result[p] = value
            if (parts(p).all { it in loaded.final || it.start < earliest(loaded) }) updates[comfortPath(p)] = value
        }
        if (updates.isNotEmpty()) {
            updates["$COMFORT_CACHE/v"] = SUMMARY_FORMAT
            updates["$COMFORT_CACHE/z"] = zone.id
            save(user, updates, "Comfort zone values")
        }
        return result
    }

    /** Periods before the first listen have nothing to change; they count as final. */
    private fun earliest(loaded: Loaded): LocalDate = loaded.firstListen ?: LocalDate.MIN

    /** The saved comfort values by kind and [comfortKey]; dropped if counted in another form or zone. */
    private suspend fun storedComfort(user: DatabaseReference, zone: ZoneId): Map<PeriodKind, Map<String, Double>> {
        val node = read(user.child(COMFORT_CACHE)).value as? Map<*, *> ?: return emptyMap()
        if ((node["v"] as? Number)?.toInt() != SUMMARY_FORMAT || node["z"] != zone.id) {
            try {
                withTimeout(DATABASE_TIMEOUT_MS) { user.child(COMFORT_CACHE).removeValue().await() }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w(TAG, "Old comfort zone values were not removed", e)
            }
            return emptyMap()
        }
        return PeriodKind.entries.associateWith { kind ->
            (node[kind.name.lowercase()] as? Map<*, *>).orEmpty().mapNotNull { (k, v) ->
                val value = (v as? Number)?.toDouble() ?: return@mapNotNull null
                (k as? String)?.let { it to value }
            }.toMap()
        }
    }

    private class Loaded(
        val summaries: Map<StatsPeriod, PeriodSummary>,
        /** Periods whose summary is saved, so will not change any more. */
        val final: Set<StatsPeriod>,
        /** The day of the earliest listen read, if any listens were read. */
        val firstListen: LocalDate?,
    )

    /** Summaries of weeks or months: saved ones where possible, the rest counted from the history. */
    private suspend fun summaries(
        user: DatabaseReference,
        periods: List<StatsPeriod>,
        zone: ZoneId,
        today: LocalDate,
    ): Loaded = coroutineScope {
        // Periods that have not begun have nothing to count.
        val started = periods.filter { !it.start.isAfter(today) }
        val lastSync = async { read(user.child("historySync/lastRunAt")).getValue(Long::class.java) ?: 0L }
        val firstKey = async { read(user.child("history").orderByKey().limitToFirst(1)).children.firstOrNull()?.key?.toLongOrNull() }
        val saved = started.map { p ->
            async { p to read(user.child(summaryPath(p))).value?.let { it as? Map<*, *> }?.let { summaryFromMap(it, zone) } }
        }.awaitAll()
        val result = HashMap<StatsPeriod, PeriodSummary>()
        val final = HashSet<StatsPeriod>()
        saved.forEach { (p, s) -> if (s != null) { result[p] = s; final += p } }
        val firstListen = firstKey.await()?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        val missing = saved.filter { it.second == null }.map { it.first }.sortedBy { it.start }
        if (missing.isEmpty()) return@coroutineScope Loaded(result, final, firstListen)

        val syncedUntil = lastSync.await()
        val updates = HashMap<String, Any?>()
        var listens = 0
        // Periods close together share one query; far apart ones get their own.
        for (group in groupsOf(missing)) {
            val plays = read(
                user.child("history").orderByKey()
                    .startAt(Play.keyOf(group.minOf { it.startMillis(zone) }))
                    .endBefore(Play.keyOf(group.maxOf { it.endMillis(zone) })),
            ).children.mapNotNull(::readPlay)
            listens += plays.size
            for (p in group) {
                val summary = summarize(plays, p, zone, today)
                result[p] = summary
                // Saved only when it can no longer change: over, synced past its end, and fully looked up.
                if (p.end <= today && p.endMillis(zone) <= syncedUntil && summary.complete) {
                    updates[summaryPath(p)] = summaryToMap(summary, zone)
                    final += p
                }
            }
        }
        if (updates.isNotEmpty()) save(user, updates, "Summaries")
        Log.i(TAG, "Counted ${missing.size} periods from $listens listens, saved ${updates.size}, read ${result.size - missing.size}")
        Loaded(result, final, firstListen)
    }

    private fun groupsOf(sorted: List<StatsPeriod>): List<List<StatsPeriod>> {
        val groups = mutableListOf<MutableList<StatsPeriod>>()
        for (p in sorted) {
            val last = groups.lastOrNull()
            if (last != null && !p.start.isAfter(last.maxOf { it.end }.plusDays(MAX_QUERY_GAP_DAYS))) last += p
            else groups += mutableListOf(p)
        }
        return groups
    }

    private fun periodOf(kind: PeriodKind, key: String): StatsPeriod? = runCatching {
        val day = when (kind) {
            PeriodKind.YEAR -> LocalDate.of(key.removePrefix("y").toInt(), 1, 1)
            PeriodKind.MONTH -> LocalDate.parse("$key-01")
            PeriodKind.WEEK -> {
                val (year, week) = key.split("-W").map { it.toInt() }
                LocalDate.of(year, 1, 4).with(IsoFields.WEEK_OF_WEEK_BASED_YEAR, week.toLong())
            }
        }
        StatsPeriod.containing(kind, day)
    }.getOrNull()

    /** Saved values are only a shortcut for next time; the page works without them. */
    private suspend fun save(user: DatabaseReference, updates: Map<String, Any?>, what: String) {
        try {
            withTimeout(DATABASE_TIMEOUT_MS) { user.updateChildren(updates).await() }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "$what were not saved", e)
        }
    }

    /**
     * Pictures of the artists with these Spotify IDs: saved ones, the rest asked from Spotify and
     * saved. Artists without a picture are left out; their album covers stay in place.
     */
    suspend fun artistImages(ids: List<String>): Map<String, String> = withContext(Dispatchers.IO) {
        val node = userNode().child(ARTIST_IMAGES)
        // Spotify IDs are base-62 text, safe as database keys; anything else is skipped.
        val valid = ids.distinct().filter { it.matches(SPOTIFY_ID) }
        val saved = valid.map { id -> async { id to runCatching { read(node.child(id)).getValue(String::class.java) }.getOrNull() } }
            .awaitAll()
        val result = HashMap<String, String>()
        for ((id, url) in saved) {
            if (url != null) {
                result[id] = url
                continue
            }
            try {
                val image = withAccessToken { token -> api.artist("Bearer $token", id) }.images.let(::thumbnail) ?: continue
                result[id] = image
                save(node, mapOf(id to image), "Artist pictures")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w(TAG, "No artist picture: ${(e as? HttpException)?.code() ?: e.javaClass.simpleName}")
                // Refused or rate limited: no use asking for the others now.
                if (e is HttpException && e.code() in listOf(403, 429)) break
            }
        }
        result
    }

    /** On 401 the access token may have been revoked early: refresh once and try again. */
    private suspend fun <T> withAccessToken(call: suspend (String) -> T): T = try {
        call(tokens.accessToken())
    } catch (e: HttpException) {
        if (e.code() != 401) throw e
        call(tokens.accessToken(forceRefresh = true))
    }

    private suspend fun read(query: Query): DataSnapshot = withTimeout(DATABASE_TIMEOUT_MS) { query.get().await() }

    private fun userNode() = FirebaseDatabase.getInstance().getReference("Users")
        .child(auth.currentUser?.uid ?: throw SpotifyNotConnectedException("not logged in"))
}
