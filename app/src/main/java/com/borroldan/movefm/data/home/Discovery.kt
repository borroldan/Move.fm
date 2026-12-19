package com.borroldan.movefm.data.home

import com.borroldan.movefm.data.history.Play
import com.borroldan.movefm.data.stats.PeriodSummary
import com.borroldan.movefm.data.stats.StatsPeriod
import com.borroldan.movefm.data.stats.nameKey
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.random.Random

enum class Feedback { LIKE, NEUTRAL, DISLIKE }

/*
 * The stretch level: how far (in genre map distance) the daily genre is from the user's usual
 * genres. A weighted up-down staircase (Kaernbach 1991): a liked pick moves the level up by
 * STEP_UP, a disliked one down by STEP_DOWN. Where the level settles, a share p of picks is liked,
 * with p · STEP_UP = (1 − p) · STEP_DOWN; for p = 70% (the author's choice) the down step is 7/3
 * of the up step. Neutral feedback leaves the level as it is.
 */
const val TARGET_LIKED = 0.7
const val STEP_UP = 0.3
const val STEP_DOWN = STEP_UP * TARGET_LIKED / (1 - TARGET_LIKED)
const val BASELINE_LEVEL = 2.0
const val MIN_LEVEL = 1.0
const val MAX_LEVEL = 6.0

/** Without feedback, this many listens of a pick's artists count as liking it. */
const val IMPLICIT_LISTENS = 3

/** After this many days without opening the app, the level starts returning to the user's start level... */
const val GRACE_DAYS = 14L

/** ...halving its distance from it every this many days. */
const val HALF_LIFE_DAYS = 7.0

/** Until the first disliked pick, the steps are this many times larger, so the level finds the user sooner. */
const val FAST_START_FACTOR = 2.0

/*
 * The start level: how far the user's own listening already reaches beyond their usual genres,
 * the listen-weighted median distance of the other genres they listened to in the last 13 weeks.
 * Needs PERSONAL_START_LISTENS genre listens in all, else (a new user) the baseline is used; with
 * fewer than PERSONAL_START_OUTSIDE of them outside the usual genres, the user stays close to home.
 */
const val PERSONAL_START_LISTENS = 100.0
const val PERSONAL_START_OUTSIDE = 20.0
const val PERSONAL_START_MIN = 1.5
const val PERSONAL_START_MAX = 4.0

/** One earlier daily pick, as the level needs it. [exploredInGap] is null if there was no long gap before it. */
data class PickOutcome(val day: LocalDate, val feedback: Feedback?, val listens: Int, val exploredInGap: Boolean? = null)

/** Explicit feedback wins; otherwise listening to the pick counts as liking it, and not listening says nothing. */
fun PickOutcome.result(): Feedback? = feedback ?: if (listens >= IMPLICIT_LISTENS) Feedback.LIKE else null

fun step(level: Double, result: Feedback?, fast: Boolean = false): Double {
    val factor = if (fast) FAST_START_FACTOR else 1.0
    return when (result) {
        Feedback.LIKE -> level + STEP_UP * factor
        Feedback.DISLIKE -> level - STEP_DOWN * factor
        Feedback.NEUTRAL, null -> level
    }.coerceIn(MIN_LEVEL, MAX_LEVEL)
}

/**
 * The start level from the user's genre listens of the last weeks ([listened], genre to weight) and
 * each genre's distance from their usual genres ([distanceOf]: 0 for a usual genre, null if the
 * genre is not on the map). See [PERSONAL_START_LISTENS].
 */
fun personalStart(listened: Map<String, Double>, distanceOf: (String) -> Double?): Double {
    if (listened.values.sum() < PERSONAL_START_LISTENS) return BASELINE_LEVEL
    val outside = listened.mapNotNull { (genre, weight) -> distanceOf(genre)?.takeIf { it > 0 && it.isFinite() }?.let { it to weight } }
        .sortedBy { it.first }
    val total = outside.sumOf { it.second }
    if (total < PERSONAL_START_OUTSIDE) return PERSONAL_START_MIN
    var counted = 0.0
    val median = outside.first { (_, weight) -> counted += weight; counted >= total / 2 }.first
    return median.coerceIn(PERSONAL_START_MIN, PERSONAL_START_MAX)
}

/**
 * The level after [gapDays] days without opening the app. If the user did not explore on their own
 * in that time ([explored] false or unknown), it returns towards the [start] level once the grace period
 * is over, so that coming back is not a big jump.
 */
fun decayed(level: Double, gapDays: Long, explored: Boolean?, start: Double = BASELINE_LEVEL): Double {
    if (gapDays <= GRACE_DAYS || explored == true) return level
    val keep = 0.5.pow((gapDays - GRACE_DAYS) / HALF_LIFE_DAYS)
    return start + (level - start) * keep
}

/**
 * The level for a pick on [today]: the earlier picks replayed in order from the user's [start]
 * level, with larger steps until the first dislike ([FAST_START_FACTOR]) and the return towards the
 * start over long gaps. Computed from the picks each time, so a changed feedback is simply counted
 * again.
 */
fun stretchLevel(history: List<PickOutcome>, today: LocalDate, exploredSinceLast: Boolean?, start: Double = BASELINE_LEVEL): Double {
    var level = start
    var last: LocalDate? = null
    var fast = true
    for (pick in history.filter { it.day < today }.sortedBy { it.day }) {
        last?.let { level = decayed(level, ChronoUnit.DAYS.between(it, pick.day), pick.exploredInGap, start) }
        val result = pick.result()
        level = step(level, result, fast)
        if (result == Feedback.DISLIKE) fast = false
        last = pick.day
    }
    last?.let { level = decayed(level, ChronoUnit.DAYS.between(it, today), exploredSinceLast, start) }
    return level
}

/**
 * The usual genres (the comfort zone): those listened to in at least half of the [past] periods
 * that had listening, as on the statistics page.
 */
fun coreGenres(past: List<Map<String, Double>>): Set<String> {
    val withListening = past.filter { it.isNotEmpty() }
    if (withListening.isEmpty()) return emptySet()
    val needed = (withListening.size + 1) / 2
    return withListening.flatMap { it.keys }.groupingBy { it }.eachCount().filterValues { it >= needed }.keys
}

/** Genres must have at least this many artists in Wikidata, so that there is likely something to recommend. */
const val MIN_GENRE_ARTISTS = 10

/** The band of distances first tried around the level, and how far it may grow. */
const val BAND = 0.5
const val MAX_BAND = 2.0

/** Enough genres to choose from before the band stops growing. */
const val ENOUGH_GENRES = 5

/**
 * Genres to recommend at [level]: those whose distance is within [BAND] of it, the band growing
 * until there are [ENOUGH_GENRES]; closest to the level first. [excluded] are genres the user
 * already knows, was recently offered, or disliked.
 */
fun genreCandidates(graph: GenreGraph, distances: GenreGraph.Distances, level: Double, excluded: Set<Int>): List<Int> {
    val usable = (0 until graph.size).filter {
        it !in excluded && graph.artistCounts[it] >= MIN_GENRE_ARTISTS && distances[it] > 0.0 && distances[it].isFinite()
    }
    var band = BAND
    while (true) {
        val inBand = usable.filter { kotlin.math.abs(distances[it] - level) <= band }
        if (inBand.size >= ENOUGH_GENRES || band >= MAX_BAND) return inBand.sortedBy { kotlin.math.abs(distances[it] - level) }
        band += BAND
    }
}

/** Picks one genre, genres with more artists more often, as they are easier to get into. */
fun chooseGenre(graph: GenreGraph, candidates: List<Int>, random: Random): Int? {
    if (candidates.isEmpty()) return null
    val weights = candidates.map { ln(graph.artistCounts[it].toDouble().coerceAtLeast(2.0)) }
    var r = random.nextDouble() * weights.sum()
    for ((i, w) in weights.withIndex()) {
        r -= w
        if (r <= 0) return candidates[i]
    }
    return candidates.last()
}

/** An artist found for a genre, with how many ListenBrainz users listened to them, and their Spotify ID if Wikidata has it. */
data class ArtistCandidate(val mbid: String, val name: String, val listeners: Long, val spotifyId: String? = null)

/**
 * Artists neither among the best known nor among the least known of a genre: the middle 30–70% of
 * [artists] by listeners, without those [heard] already. If that leaves none, 15–85%.
 */
fun middleBand(artists: List<ArtistCandidate>, heard: (String) -> Boolean): List<ArtistCandidate> {
    val sorted = artists.filter { it.listeners > 0 }.sortedByDescending { it.listeners }
    fun band(from: Double, to: Double) =
        sorted.subList(floor(sorted.size * from).toInt(), ceil(sorted.size * to).toInt().coerceAtMost(sorted.size)).filterNot { heard(it.name) }
    return band(0.3, 0.7).ifEmpty { band(0.15, 0.85) }
}

/** Genres with fewer known artists than this are skipped for another one. */
const val MIN_KNOWN_ARTISTS = 8

enum class GoalType { NEW_GENRES, NEW_ARTISTS, VARIETY, OUTSIDE_COMFORT, DAILY_PICKS }

/** Percent goals are stored as percents (25 for 25%). */
fun GoalType.step(): Double = when (this) {
    GoalType.VARIETY -> 0.5
    GoalType.OUTSIDE_COMFORT -> 5.0
    else -> 1.0
}

/**
 * A target a little above the user's weekly average ([average], null if unknown): 20% more,
 * rounded up to the goal's step, at least one step. Without an average: a small default.
 */
fun suggestedTarget(type: GoalType, average: Double?): Double {
    val step = type.step()
    val default = when (type) {
        GoalType.NEW_GENRES -> 2.0
        GoalType.NEW_ARTISTS -> 5.0
        GoalType.VARIETY -> 4.0
        GoalType.OUTSIDE_COMFORT -> 20.0
        GoalType.DAILY_PICKS -> 3.0
    }
    if (average == null) return default
    val raised = ceil(average * 1.2 / step - 1e-9) * step
    val upper = when (type) {
        GoalType.OUTSIDE_COMFORT -> 90.0
        GoalType.DAILY_PICKS -> 7.0
        else -> Double.MAX_VALUE
    }
    return raised.coerceIn(step, upper)
}

/** Listened to a lot before (at least this many listens)... */
const val REDISCOVER_MIN_ARTIST_LISTENS = 15
const val REDISCOVER_MIN_GENRE_LISTENS = 30

/** ...but not in this many days. */
const val REDISCOVER_QUIET_DAYS = 60L

/** An artist or genre to listen to again, with the month of its last listen ("2026-03"). */
data class Forgotten(val name: String, val listens: Int, val lastMonth: String, val image: String? = null, val artistId: String? = null, val album: String? = null)

/**
 * Something listened to a lot that has not been played for [REDISCOVER_QUIET_DAYS] days: among the
 * ten most listened such artists (or genres), one chosen by [random], so it changes daily.
 * [months] are the summaries of every month so far, [recentArtists] and [recentGenres] what was
 * listened to recently (keys as in the summaries).
 */
fun forgottenArtist(months: List<Pair<StatsPeriod, PeriodSummary>>, recentArtists: Set<String>, random: Random): Forgotten? {
    val totals = HashMap<String, Int>()
    val last = HashMap<String, StatsPeriod>()
    for ((period, summary) in months) for ((key, ranked) in summary.artists) {
        if (key in recentArtists) continue
        totals.merge(key, ranked.count, Int::plus)
        if (last[key]?.let { it.start < period.start } != false) last[key] = period
    }
    val key = totals.filterValues { it >= REDISCOVER_MIN_ARTIST_LISTENS }.entries.sortedByDescending { it.value }.take(10)
        .takeIf { it.isNotEmpty() }?.let { it[random.nextInt(it.size)].key } ?: return null
    val ranked = months.mapNotNull { it.second.artists[key] }
    val albums = HashMap<String, Int>()
    var albumImage: String? = null
    for ((_, summary) in months) for ((albumKey, album) in summary.albums) {
        if (albumKey.substringBefore('|') == key) albums.merge(album.label, album.count, Int::plus)
    }
    val album = albums.maxByOrNull { it.value }?.key
    if (album != null) albumImage = months.firstNotNullOfOrNull { (_, s) -> s.albums.values.firstOrNull { it.label == album && it.image != null }?.image }
    return Forgotten(
        name = ranked.first().label,
        listens = totals.getValue(key),
        lastMonth = last.getValue(key).id,
        image = albumImage ?: ranked.firstNotNullOfOrNull { it.image },
        artistId = ranked.firstNotNullOfOrNull { it.id },
        album = album,
    )
}

fun forgottenGenre(months: List<Pair<StatsPeriod, PeriodSummary>>, recentGenres: Set<String>, random: Random): Forgotten? {
    val totals = HashMap<String, Double>()
    val last = HashMap<String, StatsPeriod>()
    for ((period, summary) in months) for ((genre, weight) in summary.genres) {
        if (genre in recentGenres) continue
        totals.merge(genre, weight, Double::plus)
        if (last[genre]?.let { it.start < period.start } != false) last[genre] = period
    }
    val genre = totals.filterValues { it >= REDISCOVER_MIN_GENRE_LISTENS }.entries.sortedByDescending { it.value }.take(10)
        .takeIf { it.isNotEmpty() }?.let { it[random.nextInt(it.size)].key } ?: return null
    return Forgotten(name = genre, listens = totals.getValue(genre).toInt(), lastMonth = last.getValue(genre).id)
}

/**
 * Whether the user explored on their own during a gap: their share of listening outside the comfort
 * zone in the weeks of the gap ([gap]) was at least what it was in the weeks before ([before]).
 * Null if the gap has no weeks with a value.
 */
fun exploredDuring(gap: List<Double>, before: List<Double>): Boolean? {
    if (gap.isEmpty()) return null
    if (before.isEmpty()) return false
    return gap.average() >= before.average()
}

/** How much of a pick was listened to: songs in its genre, songs by its artist, and songs from each of its albums. */
data class PickListened(val genre: Int = 0, val artist: Int = 0, val albums: List<Int> = emptyList()) {
    val any: Boolean get() = genre > 0 || artist > 0 || albums.any { it > 0 }
}

/**
 * What of [pick] the [plays] made from its creation until [until] listened to; [isGenre] says
 * whether a song's genre is the pick's. Also returns the plays by any of the suggested artists
 * ([DailyPick.artistKeys]), which count as a like when there are [IMPLICIT_LISTENS] of them.
 * The artist is matched by Spotify ID where both are known, else by name; an album by title (an
 * edition such as "Ten (Remastered)" counts) and by one of its artists.
 */
fun listenedTo(pick: DailyPick, plays: List<Play>, until: Long, isGenre: (String) -> Boolean): Pair<PickListened, Int> {
    val during = plays.filter { it.playedAt >= pick.createdAt && it.playedAt < until }
    val artistId = pick.artist?.url?.substringAfter("/artist/", "")?.takeIf { it.isNotEmpty() }
    val artistKey = pick.artist?.name?.let(::nameKey)
    fun byArtist(play: Play) = play.artists.any { a ->
        if (artistId != null && a.id != null) a.id == artistId else nameKey(a.name) == artistKey
    }
    val listened = PickListened(
        genre = during.count { p -> p.genres.orEmpty().any(isGenre) },
        artist = if (pick.artist == null) 0 else during.count(::byArtist),
        albums = pick.albums.map { album ->
            val by = album.detail?.let(::nameKey)
            during.count { p -> sameAlbum(p.album, album.name) && (by == null || p.artists.any { nameKey(it.name) == by }) }
        },
    )
    val listens = during.count { p -> p.artists.any { nameKey(it.name) in pick.artistKeys } }
    return listened to listens
}

private fun sameAlbum(played: String?, suggested: String): Boolean {
    val a = nameKey(played ?: return false)
    val b = nameKey(suggested)
    return a == b || a.startsWith("$b (") || a.startsWith("$b - ") || a.startsWith("$b [")
}
