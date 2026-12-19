package com.borroldan.movefm.data.home

import android.util.Log
import com.borroldan.movefm.data.genre.LbArtistIds
import com.borroldan.movefm.data.genre.ListenBrainzApi
import com.borroldan.movefm.data.genre.WikidataApi
import com.borroldan.movefm.data.history.readPlay
import com.borroldan.movefm.data.history.thumbnail
import com.borroldan.movefm.data.spotify.ArtistObject
import com.borroldan.movefm.data.spotify.FullArtistObject
import com.borroldan.movefm.data.spotify.SpotifyAccessTokens
import com.borroldan.movefm.data.spotify.SpotifyNotConnectedException
import com.borroldan.movefm.data.spotify.SpotifyWebApi
import com.borroldan.movefm.data.stats.PeriodKind
import com.borroldan.movefm.data.stats.StatsData
import com.borroldan.movefm.data.stats.StatsPeriod
import com.borroldan.movefm.data.stats.StatsRepository
import com.borroldan.movefm.data.stats.nameKey
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.Query
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import retrofit2.HttpException

private const val TAG = "MoveFmHome"
private const val DATABASE_TIMEOUT_MS = 30_000L

/** Everything of the home page is kept under Users/{uid}/discovery. */
private const val NODE = "discovery"

/** The same for the simulated days of the developer tools (debug builds only). */
private const val SIMULATED_NODE = "discoverySimulated"

/** Genres tried for one day's pick before giving up. */
private const val GENRE_ATTEMPTS = 6

/** Artists of a genre tried for the featured artist, and for the albums. */
private const val ARTIST_ATTEMPTS = 4
private const val ALBUM_ARTIST_ATTEMPTS = 8
const val ALBUMS = 3

/** A genre offered in this many days is not offered again. */
private const val REPEAT_DAYS = 30L

/** Listens of a pick are counted for at most this many days (and only until the next pick). */
private const val COUNTED_DAYS = 7L
private const val DAY_MS = 24L * 60 * 60 * 1000

/** Genres listened to at least this many times in the last 13 weeks count as known and are not offered. */
private const val KNOWN_GENRE_LISTENS = 3.0

private val SPOTIFY_ID = Regex("[A-Za-z0-9]{22}")
private val WIKIDATA_ITEM = Regex("Q[0-9]+")
private val MBID = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

/** At most this many artists of a genre are read from Wikidata, and sent to ListenBrainz at once. */
private const val ARTISTS_READ = 300
private const val POPULARITY_BATCH = 100

/** Something suggested: an artist, album or playlist, opened in Spotify by [url]. */
data class Suggestion(val name: String, val detail: String? = null, val image: String? = null, val url: String? = null, val listeners: Long? = null)

/**
 * Whether [album] adds something to [shown]: neither the same album nor another one by the same
 * artist. Wikidata may list one artist under two items, and both find the same album.
 */
fun isNewAlbum(shown: List<Suggestion>, album: Suggestion): Boolean =
    shown.none { it.url == album.url || nameKey(it.detail.orEmpty()) == nameKey(album.detail.orEmpty()) }

data class Rediscovery(val artist: Forgotten?, val genre: Forgotten?)

enum class PickStatus {
    READY,

    /** The listens have no genres yet, so there is nothing to measure distance from. */
    NO_GENRES,

    /** No genre near the level had artists to show. */
    NOTHING_FOUND,

    /** MusicBrainz, ListenBrainz or Spotify could not be reached, even after several tries. */
    UNREACHABLE,
}

/** One day's recommendations, saved under discovery/picks/{day}. */
data class DailyPick(
    val day: LocalDate,
    val status: PickStatus,
    val createdAt: Long,
    val genre: String? = null,
    /** Genres from the nearest usual genre to [genre]. */
    val path: List<String> = emptyList(),
    val distance: Double? = null,
    /** The stretch level the pick was made for. */
    val level: Double? = null,
    /** The user's start level the [level] was replayed from (see [personalStart]). */
    val startLevel: Double? = null,
    val artist: Suggestion? = null,
    /** Shown only if there are [ALBUMS] of them. */
    val albums: List<Suggestion> = emptyList(),
    val playlist: Suggestion? = null,
    val rediscover: Rediscovery? = null,
    /** [nameKey]s of the suggested artists, for counting listens of them. */
    val artistKeys: List<String> = emptyList(),
    val feedback: Feedback? = null,
    /** Listens of the suggested artists after the pick was made, until the next one. */
    val listens: Int = 0,
    val exploredInGap: Boolean? = null,
    /** What of the pick was listened to, counted like [listens]. */
    val listened: PickListened = PickListened(),
) {
    fun outcome() = PickOutcome(day, feedback, listens, exploredInGap)

    /** Rated, or anything of it listened to. */
    fun tried(weekArtists: Set<String>): Boolean =
        feedback != null || listens > 0 || listened.any || artistKeys.any { it in weekArtists }
}

internal fun PickListened.toMap(): Map<String, Any> = mapOf("genre" to genre, "artist" to artist, "albums" to albums)

/** The goals of one week: target per goal type, or [skipped] if the user chose none. */
data class WeekGoals(val targets: Map<GoalType, Double>, val skipped: Boolean = false)

@Singleton
class HomeRepository @Inject constructor(
    private val auth: FirebaseAuth,
    private val stats: StatsRepository,
    private val graphs: GenreGraphStore,
    private val wikidata: WikidataApi,
    private val listenBrainz: ListenBrainzApi,
    private val spotify: SpotifyWebApi,
    private val tokens: SpotifyAccessTokens,
    private val clock: DiscoveryClock,
) {
    fun pick(day: LocalDate): Flow<DailyPick?> = listen(userNode().child("${node()}/picks/$day")) { pickFrom(it) }

    /** The picks of the last [days] days, oldest first. */
    suspend fun recentPicks(days: Long, zone: ZoneId = ZoneId.systemDefault()): List<DailyPick> = withContext(Dispatchers.IO) {
        val from = clock.today(zone).minusDays(days).toString()
        read(userNode().child("${node()}/picks").orderByKey().startAt(from)).children.mapNotNull(::pickFrom)
    }

    /** Stores the rating with the time it was given; null removes both. */
    suspend fun setFeedback(day: LocalDate, feedback: Feedback?) {
        val values = mapOf("feedback" to feedback?.name, "feedbackAt" to feedback?.let { ServerValue.TIMESTAMP })
        withTimeout(DATABASE_TIMEOUT_MS) { userNode().child("${node()}/picks/$day").updateChildren(values).await() }
    }

    /**
     * Deletes the picks, ratings and goals made on simulated days (see [node]); for the developer
     * tools of debug builds. The real ones are never touched.
     */
    suspend fun deleteSimulated() {
        withTimeout(DATABASE_TIMEOUT_MS) { userNode().child(SIMULATED_NODE).removeValue().await() }
    }

    /**
     * Where the home page's data is kept: [NODE], or while the developer tools move the date,
     * [SIMULATED_NODE], so that trying days ahead never changes the real picks.
     */
    private fun node() = if (clock.offsetDays.value == 0) NODE else SIMULATED_NODE

    /**
     * Counts what was listened to of the picks of the last [COUNTED_DAYS] days, each from its
     * creation until the next pick (at most [COUNTED_DAYS] days), and stores it with the pick where
     * it changed. Reads only the listens since the oldest of these picks.
     */
    suspend fun updateListened(zone: ZoneId = ZoneId.systemDefault()) = withContext(Dispatchers.IO) {
        val user = userNode()
        val today = clock.today(zone)
        val picks = read(user.child("${node()}/picks").orderByKey().startAt(today.minusDays(COUNTED_DAYS).toString()).endAt(today.toString()))
            .children.mapNotNull(::pickFrom).filter { it.status == PickStatus.READY && it.createdAt > 0 }
        if (picks.isEmpty()) return@withContext
        val graph = graphs.get()
        val plays = read(user.child("history").orderByKey().startAt(picks.minOf { it.createdAt }.toString())).children.mapNotNull(::readPlay)
        val updates = HashMap<String, Any?>()
        for ((i, pick) in picks.withIndex()) {
            val until = minOf(picks.getOrNull(i + 1)?.createdAt ?: Long.MAX_VALUE, pick.createdAt + COUNTED_DAYS * DAY_MS)
            val target = pick.genre?.let(graph::exact)
            val wanted = GenreGraph.norm(pick.genre.orEmpty())
            val (listened, listens) = listenedTo(pick, plays, until) { g ->
                (target != null && graph.exact(g) == target) || GenreGraph.norm(g) == wanted
            }
            if (listened != pick.listened) updates["${node()}/picks/${pick.day}/listened"] = listened.toMap()
            if (listens != pick.listens) updates["${node()}/picks/${pick.day}/listens"] = listens
        }
        if (updates.isNotEmpty()) withTimeout(DATABASE_TIMEOUT_MS) { user.updateChildren(updates).await() }
    }

    fun goals(week: StatsPeriod): Flow<WeekGoals?> = listen(userNode().child("${node()}/goals/${week.id}")) { goalsFrom(it) }

    suspend fun setGoals(week: StatsPeriod, goals: WeekGoals) {
        val value = mapOf("skipped" to goals.skipped, "targets" to goals.targets.mapKeys { it.key.name })
        withTimeout(DATABASE_TIMEOUT_MS) { userNode().child("${node()}/goals/${week.id}").setValue(value).await() }
    }

    /** Records that today's pick could not be made, so the page stops waiting and offers to try again. */
    suspend fun markUnreachable(zone: ZoneId = ZoneId.systemDefault()) {
        val today = clock.today(zone)
        val node = userNode().child("${node()}/picks/$today")
        if (pickFrom(read(node)) != null) return
        val pick = DailyPick(today, PickStatus.UNREACHABLE, System.currentTimeMillis())
        withTimeout(DATABASE_TIMEOUT_MS) { node.setValue(pick.toMap()).await() }
    }

    suspend fun goalsOf(week: StatsPeriod): WeekGoals? = withContext(Dispatchers.IO) { goalsFrom(read(userNode().child("${node()}/goals/${week.id}"))) }

    /**
     * Prepares today's pick unless it exists (or, with [again] or when no genres were known, unless
     * it is ready). Throws if a source could not be reached, so the worker tries again later.
     */
    suspend fun prepare(again: Boolean = false, zone: ZoneId = ZoneId.systemDefault()) = withContext(Dispatchers.IO) {
        val user = userNode()
        val picks = user.child("${node()}/picks")
        val today = clock.today(zone)
        val existing = pickFrom(read(picks.child(today.toString())))
        // A day without known genres is tried again when the app is next opened: the genres may be known by then.
        if (existing != null && (existing.status == PickStatus.READY || (!again && existing.status != PickStatus.NO_GENRES))) return@withContext
        val started = System.currentTimeMillis()
        // The listens decide the implicit ratings of the earlier picks, so they are counted first.
        updateListened(zone)
        val history = read(picks.orderByKey().endBefore(today.toString())).children.mapNotNull(::pickFrom)
        // Listening is real: with the developer tools' later date, the statistics are this week's.
        val data = stats.load(StatsPeriod.containing(PeriodKind.WEEK, minOf(today, LocalDate.now(zone))), zone)
        val explored = history.lastOrNull()?.let { last ->
            if (ChronoUnit.DAYS.between(last.day, today) > GRACE_DAYS) exploredSince(data, last.day, today) else null
        }
        val start = startLevel(data, history)
        val level = stretchLevel(history.map { it.outcome() }, today, explored, start)
        val random = Random(today.toEpochDay() * 31 + (auth.currentUser?.uid?.hashCode() ?: 0))
        val rediscover = runCatching { rediscover(data, today, random) }
            .onFailure { if (it is CancellationException) throw it; Log.w(TAG, "No rediscovery", it) }.getOrNull()
        val pick = choose(data, history, today, level, random)
            .copy(createdAt = System.currentTimeMillis(), rediscover = rediscover, exploredInGap = explored, startLevel = start)
        withTimeout(DATABASE_TIMEOUT_MS) { picks.child(today.toString()).setValue(pick.toMap()).await() }
        Log.i(TAG, "Pick for $today: ${pick.status} ${pick.genre} at level ${"%.2f".format(level)} (start ${"%.2f".format(start)}) in ${System.currentTimeMillis() - started} ms")
    }

    /** Genres the user knows: listened to at least a few times in the last 13 weeks. */
    private fun knownGenres(data: StatsData): Set<String> = genreTotals(data).filterValues { it >= KNOWN_GENRE_LISTENS }.keys

    /** Genre listens of the last 13 weeks and this week. */
    private fun genreTotals(data: StatsData): Map<String, Double> {
        val totals = HashMap<String, Double>()
        (data.usual.map { it.second } + data.current).forEach { s -> s.genres.forEach { (g, w) -> totals.merge(g, w, Double::plus) } }
        return totals
    }

    private fun usualGenres(data: StatsData): Set<String> = coreGenres(data.comfort.map { it.second.genres }).ifEmpty { topGenres(data) }

    /**
     * The level the staircase starts from. Estimated from the user's own listening each day until a
     * pick is first rated or listened to; from then on the start the rated pick was made with (the
     * baseline for picks from before start levels were stored), so the replay stays the same.
     */
    private suspend fun startLevel(data: StatsData, history: List<DailyPick>): Double {
        history.firstOrNull { it.outcome().result() != null }?.let { return it.startLevel ?: BASELINE_LEVEL }
        val graph = graphs.get()
        val sources = usualGenres(data).mapNotNull(graph::find).toSet()
        if (sources.isEmpty()) return BASELINE_LEVEL
        val distances = graph.distances(sources)
        return personalStart(genreTotals(data)) { genre -> graph.find(genre)?.let { distances[it] } }
    }

    private suspend fun choose(data: StatsData, history: List<DailyPick>, today: LocalDate, level: Double, random: Random): DailyPick {
        val empty = DailyPick(today, PickStatus.NO_GENRES, 0L, level = level)
        val graph = graphs.get()
        val sources = usualGenres(data).mapNotNull(graph::find).toSet()
        if (sources.isEmpty()) return empty
        val distances = graph.distances(sources)
        val excluded = sources + knownGenres(data).mapNotNull(graph::find) +
            history.filter { it.day >= today.minusDays(REPEAT_DAYS) || it.feedback == Feedback.DISLIKE }.mapNotNull { it.genre?.let(graph::find) }
        val candidates = genreCandidates(graph, distances, level, excluded).toMutableList()
        val heard = { name: String -> nameKey(name) in data.firstArtists }
        var unreachable: Exception? = null
        repeat(GENRE_ATTEMPTS) {
            val genre = chooseGenre(graph, candidates, random) ?: return@repeat
            candidates.remove(genre)
            val found = try {
                suggest(graph.names[genre], graph.items[genre], heard, random)
            } catch (e: Exception) {
                if (e is CancellationException || (e !is IOException && e !is HttpException)) throw e
                val failed = (e as? HttpException)?.response()?.raw()?.request?.url
                Log.w(TAG, "Genre ${graph.names[genre]} not finished: ${(e as? HttpException)?.code() ?: e.javaClass.simpleName} ${failed?.host.orEmpty()}${failed?.encodedPath.orEmpty()}")
                unreachable = e
                null
            } ?: return@repeat
            return found.copy(
                day = today,
                level = level,
                genre = graph.names[genre],
                path = distances.path(genre).map { graph.names[it] },
                distance = distances[genre],
            )
        }
        // Nothing found because a source could not be reached: worth trying again soon.
        unreachable?.let { throw it }
        return empty.copy(status = PickStatus.NOTHING_FOUND)
    }

    private fun topGenres(data: StatsData): Set<String> {
        val totals = HashMap<String, Double>()
        (data.usual.map { it.second } + data.current).forEach { s -> s.genres.forEach { (g, w) -> totals.merge(g, w, Double::plus) } }
        return totals.entries.sortedByDescending { it.value }.take(5).map { it.key }.toSet()
    }

    /**
     * An unheard artist of [genre] (Wikidata [items]), albums and a playlist; null if the genre has
     * too few artists to choose from.
     */
    private suspend fun suggest(genre: String, items: List<String>, heard: (String) -> Boolean, random: Random): DailyPick? {
        val own = genreArtists(items)
        if (own.size < MIN_KNOWN_ARTISTS) return null
        val known = own.values.chunked(POPULARITY_BATCH).flatMap { batch ->
            listenBrainz.artistPopularity(LbArtistIds(batch.map { it.mbid }))
                .mapNotNull { p -> own[p.mbid]?.copy(listeners = p.listeners ?: 0) }
        }.filter { it.listeners > 0 }
        if (known.size < MIN_KNOWN_ARTISTS) return null
        val band = middleBand(known, heard).shuffled(random)
        var artist: Pair<ArtistCandidate, FullArtistObject>? = null
        for (candidate in band.take(ARTIST_ATTEMPTS)) {
            artist = spotifyArtist(candidate)?.let { candidate to it } ?: continue
            break
        }
        val (found, onSpotify) = artist ?: return null
        val chosen = found.copy(spotifyId = onSpotify.id)
        val albums = ArrayList<Suggestion>()
        for (candidate in (listOf(chosen) + band.filter { it.mbid != chosen.mbid }).take(ALBUM_ARTIST_ATTEMPTS)) {
            if (albums.size == ALBUMS) break
            topAlbum(candidate)?.takeIf { isNewAlbum(albums, it) }?.let { albums += it }
        }
        val shownAlbums = if (albums.size == ALBUMS) albums else emptyList()
        return DailyPick(
            day = LocalDate.MIN,
            status = PickStatus.READY,
            createdAt = 0L,
            artist = Suggestion(
                name = onSpotify.name ?: chosen.name,
                image = thumbnail(onSpotify.images),
                url = "https://open.spotify.com/artist/${onSpotify.id}",
                listeners = chosen.listeners,
            ),
            albums = shownAlbums,
            playlist = playlist(genre),
            artistKeys = (listOf(chosen.name) + shownAlbums.mapNotNull { it.detail }).map(::nameKey).distinct(),
        )
    }

    /**
     * Artists Wikidata lists with the genre, by MusicBrainz ID: their name and, if known, Spotify ID.
     * Only IDs of the expected form are used, as they go into a query.
     */
    private suspend fun genreArtists(items: List<String>): Map<String, ArtistCandidate> {
        val values = items.filter { WIKIDATA_ITEM.matches(it) }.joinToString(" ") { "wd:$it" }
        if (values.isEmpty()) return emptyMap()
        val query = """SELECT ?mbid ?spotify ?aLabel WHERE {
            |  VALUES ?g { $values }
            |  ?a wdt:P136 ?g ; wdt:P434 ?mbid .
            |  OPTIONAL { ?a wdt:P1902 ?spotify }
            |  SERVICE wikibase:label { bd:serviceParam wikibase:language "en,mul" }
            |} LIMIT $ARTISTS_READ""".trimMargin()
        val result = LinkedHashMap<String, ArtistCandidate>()
        for (row in wikidata.query(query).results.bindings) {
            val mbid = row["mbid"]?.value?.takeIf { MBID.matches(it) } ?: continue
            // Without a label the service gives the item's ID, which is no name.
            val name = row["aLabel"]?.value?.takeIf { !WIKIDATA_ITEM.matches(it) } ?: continue
            val spotifyId = row["spotify"]?.value?.takeIf { SPOTIFY_ID.matches(it) }
            val old = result[mbid]
            if (old == null || (old.spotifyId == null && spotifyId != null)) result[mbid] = ArtistCandidate(mbid, name, 0, spotifyId)
        }
        return result
    }

    /** The artist on Spotify: by the ID Wikidata gives, or else by an exact name match in Spotify's search. */
    private suspend fun spotifyArtist(artist: ArtistCandidate): FullArtistObject? {
        artist.spotifyId?.let { id -> return withAccessToken { spotify.artist("Bearer $it", id) } }
        val wanted = GenreGraph.norm(artist.name)
        return withAccessToken { spotify.search("Bearer $it", artist.name, "artist") }.artists?.items.orEmpty()
            .firstOrNull { it.id != null && GenreGraph.norm(it.name.orEmpty()) == wanted }
    }

    /**
     * The first album (not a single or compilation) by the artist in Spotify's search for their
     * name. (ListenBrainz's list of an artist's most listened albums now asks for a user token.)
     */
    private suspend fun topAlbum(artist: ArtistCandidate): Suggestion? {
        val name = GenreGraph.norm(artist.name)
        val byArtist = { a: ArtistObject ->
            if (artist.spotifyId != null) a.id == artist.spotifyId else GenreGraph.norm(a.name) == name
        }
        val phrase = artist.name.replace("\"", "")
        val match = withAccessToken { spotify.search("Bearer $it", "artist:\"$phrase\"", "album") }.albums?.items.orEmpty()
            .firstOrNull { a -> a.albumType.equals("album", ignoreCase = true) && a.artists.any(byArtist) }
            ?: return null
        return Suggestion(match.name, artist.name, match.images?.let(::thumbnail), "https://open.spotify.com/album/${match.id}")
    }

    /** A playlist named after the genre, Spotify's own if there is one. */
    private suspend fun playlist(genre: String): Suggestion? {
        val wanted = GenreGraph.norm(genre)
        val found = withAccessToken { spotify.search("Bearer $it", genre, "playlist") }.playlists?.items.orEmpty().filterNotNull()
            .filter { GenreGraph.norm(it.name).contains(wanted) }
        val chosen = found.firstOrNull { it.owner?.id == "spotify" } ?: found.firstOrNull() ?: return null
        return Suggestion(chosen.name, chosen.owner?.displayName, chosen.images?.let(::thumbnail), "https://open.spotify.com/playlist/${chosen.id}")
    }

    /**
     * Whether the user explored on their own between [from] and [today]: their weekly share outside
     * the comfort zone in that time against the 13 weeks before.
     */
    private fun exploredSince(data: StatsData, from: LocalDate, today: LocalDate): Boolean? {
        val weeks = data.comfortHistory.filter { it.first.kind == PeriodKind.WEEK }
        val gap = weeks.filter { !it.first.start.isBefore(from) && !it.first.end.isAfter(today) }.map { it.second }
        val before = weeks.filter { !it.first.end.isAfter(from) && it.first.start.isAfter(from.minusWeeks(StatsPeriod.USUAL_WEEKS)) }.map { it.second }
        return exploredDuring(gap, before)
    }

    /** An artist and a genre listened to a lot that have not been played for about two months. */
    private suspend fun rediscover(data: StatsData, today: LocalDate, random: Random): Rediscovery? {
        val first = stats.firstListenAt() ?: return null
        val firstDay = java.time.Instant.ofEpochMilli(first).atZone(data.zone).toLocalDate()
        val months = generateSequence(StatsPeriod.containing(PeriodKind.MONTH, firstDay)) { it.next() }
            .takeWhile { !it.start.isAfter(today) }.toList()
        val summaries = stats.summariesOf(months, data.zone)
        val quietFrom = today.minusDays(REDISCOVER_QUIET_DAYS)
        val recent = (data.usual + (data.period to data.current)).filter { it.first.end.isAfter(quietFrom) }.map { it.second }
        val inOrder = months.map { it to (summaries[it] ?: return null) }
        val artist = forgottenArtist(inOrder, recent.flatMap { it.artists.keys }.toSet(), random)
        val picture = artist?.artistId?.let { id -> runCatching { stats.artistImages(listOf(id))[id] }.getOrNull() }
        val genre = forgottenGenre(inOrder, recent.flatMap { it.genres.keys }.toSet(), random)
        if (artist == null && genre == null) return null
        return Rediscovery(artist?.copy(image = picture ?: artist.image), genre)
    }

    /** Counts listens of the artists of recent picks (without feedback) since each was made. */
    private suspend fun <T> withAccessToken(call: suspend (String) -> T): T = try {
        call(tokens.accessToken())
    } catch (e: HttpException) {
        if (e.code() != 401) throw e
        call(tokens.accessToken(forceRefresh = true))
    }

    private suspend fun read(query: Query): DataSnapshot = withTimeout(DATABASE_TIMEOUT_MS) { query.get().await() }

    private fun <T> listen(query: Query, read: (DataSnapshot) -> T): Flow<T> = callbackFlow {
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                trySend(read(snapshot))
            }

            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }
        query.addValueEventListener(listener)
        awaitClose { query.removeEventListener(listener) }
    }

    private fun userNode() = FirebaseDatabase.getInstance().getReference("Users")
        .child(auth.currentUser?.uid ?: throw SpotifyNotConnectedException("not logged in"))
}

private fun Suggestion.toMap() = mapOf("name" to name, "detail" to detail, "image" to image, "url" to url, "listeners" to listeners)

private fun Forgotten.toMap() = mapOf(
    "name" to name, "listens" to listens, "lastMonth" to lastMonth, "image" to image, "artistId" to artistId, "album" to album,
)

internal fun DailyPick.toMap(): Map<String, Any?> = mapOf(
    "status" to status.name,
    "createdAt" to createdAt,
    "genre" to genre,
    "path" to path.takeIf { it.isNotEmpty() },
    "distance" to distance,
    "level" to level,
    "startLevel" to startLevel,
    "artist" to artist?.toMap(),
    "albums" to albums.map { it.toMap() }.takeIf { it.isNotEmpty() },
    "playlist" to playlist?.toMap(),
    "rediscover" to rediscover?.let { mapOf("artist" to it.artist?.toMap(), "genre" to it.genre?.toMap()) },
    "artistKeys" to artistKeys.takeIf { it.isNotEmpty() },
    "feedback" to feedback?.name,
    "listens" to listens,
    "exploredInGap" to exploredInGap,
    "listened" to listened.toMap(),
)

private fun DataSnapshot.text(name: String): String? = child(name).getValue(String::class.java)

private fun DataSnapshot.number(name: String): Number? = child(name).value as? Number

private fun suggestionFrom(s: DataSnapshot): Suggestion? {
    val name = s.text("name") ?: return null
    return Suggestion(name, s.text("detail"), s.text("image"), s.text("url"), s.number("listeners")?.toLong())
}

private fun forgottenFrom(s: DataSnapshot): Forgotten? {
    val name = s.text("name") ?: return null
    return Forgotten(name, s.number("listens")?.toInt() ?: 0, s.text("lastMonth").orEmpty(), s.text("image"), s.text("artistId"), s.text("album"))
}

internal fun pickFrom(s: DataSnapshot): DailyPick? {
    val day = s.key?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
    val status = s.text("status")?.let { runCatching { PickStatus.valueOf(it) }.getOrNull() } ?: return null
    return DailyPick(
        day = day,
        status = status,
        createdAt = s.number("createdAt")?.toLong() ?: 0L,
        genre = s.text("genre"),
        path = s.child("path").children.mapNotNull { it.getValue(String::class.java) },
        distance = s.number("distance")?.toDouble(),
        level = s.number("level")?.toDouble(),
        startLevel = s.number("startLevel")?.toDouble(),
        artist = suggestionFrom(s.child("artist")),
        albums = s.child("albums").children.mapNotNull(::suggestionFrom),
        playlist = suggestionFrom(s.child("playlist")),
        rediscover = s.child("rediscover").takeIf { it.exists() }?.let { Rediscovery(forgottenFrom(it.child("artist")), forgottenFrom(it.child("genre"))) },
        artistKeys = s.child("artistKeys").children.mapNotNull { it.getValue(String::class.java) },
        feedback = s.text("feedback")?.let { runCatching { Feedback.valueOf(it) }.getOrNull() },
        listens = s.number("listens")?.toInt() ?: 0,
        exploredInGap = s.child("exploredInGap").getValue(Boolean::class.java),
        listened = s.child("listened").let { l ->
            PickListened(
                genre = l.number("genre")?.toInt() ?: 0,
                artist = l.number("artist")?.toInt() ?: 0,
                albums = l.child("albums").children.map { (it.value as? Number)?.toInt() ?: 0 },
            )
        },
    )
}

private fun goalsFrom(s: DataSnapshot): WeekGoals? {
    if (!s.exists()) return null
    val targets = s.child("targets").children.mapNotNull { c ->
        val type = runCatching { GoalType.valueOf(c.key.orEmpty()) }.getOrNull() ?: return@mapNotNull null
        (c.value as? Number)?.toDouble()?.let { type to it }
    }.toMap()
    return WeekGoals(targets, s.child("skipped").getValue(Boolean::class.java) ?: false)
}
