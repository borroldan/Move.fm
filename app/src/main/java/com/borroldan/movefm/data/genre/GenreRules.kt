package com.borroldan.movefm.data.genre

import com.borroldan.movefm.data.history.releaseYear
import java.security.MessageDigest
import kotlinx.serialization.json.contentOrNull
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** At most this many genres are kept for a song. */
const val MAX_GENRES = 5

/** A song no source knew is looked up again after this long, in case the sources have learned it. */
const val UNKNOWN_RETRY_MS = 30L * 24 * 60 * 60 * 1000

/** A listen without genres is looked up again at most this many times. */
const val MAX_GENRE_RETRIES = 4

/** At most this many listens without genres are looked up again per day, so that they do not come all at once. */
const val DAILY_RETRY_LIMIT = 100

/**
 * When a listen that had no genres for the [tries]-th time is looked up again: after 30, 60, 120
 * and 240 days, then never (null).
 */
fun nextGenreRetry(now: Long, tries: Int): Long? =
    if (tries > MAX_GENRE_RETRIES) null else now + UNKNOWN_RETRY_MS * (1L shl (tries - 1))

/** The result of looking up one song's genres. */
sealed interface GenreResult {
    /** [source] names the step that answered; it is only logged, not shown. */
    data class Found(val genres: List<String>, val source: String = "") : GenreResult

    /** Every source answered, none knew the song or its artist. */
    data object Unknown : GenreResult

    /** No source knew it, and at least one could not be reached; worth trying again later. */
    data object Failed : GenreResult
}

/** Wikidata names some genres differently from MusicBrainz and Discogs. */
private val SAME_GENRE = mapOf("rock music" to "rock", "pop music" to "pop", "country music" to "country", "folk music" to "folk")

/** Lower-cases, unifies names, removes duplicates and keeps the strongest [MAX_GENRES], in the given order of strength. */
fun cleanGenres(names: List<String>): List<String> =
    names.map { it.trim().lowercase() }.map { SAME_GENRE[it] ?: it }.filter { it.isNotEmpty() }.distinct().take(MAX_GENRES)

/** MusicBrainz genres ordered by how many users voted for them. */
fun rankByVotes(genres: List<MbGenre>): List<String> =
    cleanGenres(genres.sortedByDescending { it.count }.map { it.name })

/** The first Discogs release that has any: its styles, or its broad genres if it has no styles. */
fun discogsSongGenres(releases: List<DiscogsRelease>): List<String> =
    releases.firstNotNullOfOrNull { r -> (r.style.ifEmpty { r.genre }).takeIf { it.isNotEmpty() } }?.let(::cleanGenres).orEmpty()

/** An artist's genres from several of their releases: the styles that occur most often. */
fun discogsArtistGenres(releases: List<DiscogsRelease>): List<String> =
    cleanGenres(
        releases.flatMap { r -> r.style.ifEmpty { r.genre }.map { it.trim().lowercase() }.distinct() }
            .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key },
    )

private val VERSION_SUFFIX = Regex("""\s+-\s+[^-]*\b(remaster(ed)?|version|edit|mono|stereo|mix|live)\b.*$""", RegexOption.IGNORE_CASE)

/** "Zombie - Remastered 2020" becomes "Zombie", so that name-based sources recognise the song. */
fun baseTitle(title: String): String = title.replace(VERSION_SUFFIX, "").ifBlank { title }

/** The earliest plausible year among Discogs's answers; null if there is none. [latest] is the newest accepted year. */
fun earliestYear(years: List<String?>, latest: Int): Int? =
    years.mapNotNull { it?.trim()?.toIntOrNull() }.filter { it in FIRST_RECORDING_YEAR..latest }.minOrNull()

private const val FIRST_RECORDING_YEAR = 1860

/**
 * The earliest year among Discogs masters, leaving out bootlegs: they often hold demos or concert
 * recordings from years before the song was released.
 */
fun earliestOfficialYear(masters: List<DiscogsMaster>, latest: Int): Int? =
    earliestYear(masters.filterNot { UNOFFICIAL in it.format }.map { it.year?.contentOrNull }, latest)

private const val UNOFFICIAL = "Unofficial Release"

/**
 * The year a song first came out: the earlier of the earliest year Discogs knows a release of it
 * from ([discogsYear], 0 if none) and its album's year. Compilations and remasters only make the
 * album later, never earlier. 0 if neither is known.
 */
fun originalYear(discogsYear: Int, albumDate: String?): Int =
    listOfNotNull(discogsYear.takeIf { it > 0 }, albumDate?.let(::releaseYear)).minOrNull() ?: 0

private val SPOTIFY_ID = Regex("[A-Za-z0-9]{22}")

/** Spotify IDs are inserted into Wikidata queries and database keys, so anything else is refused. */
fun isSpotifyId(id: String?): Boolean = id != null && SPOTIFY_ID.matches(id)

/** Database key of a song: its Spotify ID, or for imported listens without one, a hash of artist and title. */
fun trackKey(trackId: String?, artist: String?, title: String): String {
    if (isSpotifyId(trackId)) return trackId!!
    val bytes = MessageDigest.getInstance("SHA-1").digest("${artist.orEmpty()}|$title".lowercase().toByteArray())
    return "n" + bytes.joinToString("") { "%02x".format(it) }
}

private val DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneOffset.UTC)

/** The UTC day, for the daily retry limit. */
fun dayOf(time: Long): String = DAY.format(Instant.ofEpochMilli(time))

private val MONTH = DateTimeFormatter.ofPattern("yyyy-MM").withZone(ZoneOffset.UTC)

/** The month a listen is counted in, by UTC, so every device counts it in the same month. */
fun monthOf(playedAt: Long): String = MONTH.format(Instant.ofEpochMilli(playedAt))

private const val FORBIDDEN_IN_KEYS = ".$#[]/%"

/** Database keys cannot contain . $ # [ ] or /, so these (and %) are written as %XX. */
fun genreKey(genre: String): String = buildString {
    genre.forEach { c -> if (c in FORBIDDEN_IN_KEYS || c.code < 32) append("%%%02X".format(c.code)) else append(c) }
}

// Compiled once: genreFromKey runs for every genre count that is read.
private val ESCAPED = Regex("%([0-9A-F]{2})")

/** The genre name a [genreKey] stands for. */
fun genreFromKey(key: String): String = ESCAPED.replace(key) { it.groupValues[1].toInt(16).toChar().toString() }

/** Database paths and amounts that change the monthly counts when [plays] (time to genres) are added or, with -1, removed. */
fun countChanges(plays: List<Pair<Long, List<String>>>, sign: Int): Map<String, Long> =
    plays.flatMap { (playedAt, genres) -> genres.distinct().map { "genreCounts/${monthOf(playedAt)}/${genreKey(it)}" } }
        .groupingBy { it }.eachCount().mapValues { (_, n) -> sign.toLong() * n }

/** The artist's genres count this much compared with the song's own, which describe the song itself. */
const val ARTIST_WEIGHT = 0.5

/** One source's genres for a song or an artist, strongest first. */
data class SourceAnswer(val source: String, val genres: List<String>)

/** What the sources said: the non-empty answers, and whether any source could not be reached. */
data class Answers(val found: List<SourceAnswer>, val failed: Boolean)

/**
 * Asks every step, so that the genres of all sources can be combined. A step returns null when it
 * does not apply (for example the song has no Spotify ID) and throws when its source cannot be reached.
 */
suspend fun askAll(steps: List<Pair<String, suspend () -> List<String>?>>, onError: (Throwable) -> Unit = {}): Answers {
    var failed = false
    val found = ArrayList<SourceAnswer>()
    for ((source, step) in steps) {
        val genres = try {
            step()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            onError(e)
            failed = true
            null
        }
        if (!genres.isNullOrEmpty()) found += SourceAnswer(source, genres)
    }
    return Answers(found, failed)
}

/**
 * One list from every source's answer. A genre scores 1 / (its place in a list) in each list that
 * names it, the artist's lists at [ARTIST_WEIGHT]; so genres several sources agree on come first,
 * and the song's own genres before the artist's. [canonical] gives each name one spelling first.
 * At most [MAX_GENRES] are kept; equal scores keep the order they were first named in.
 */
fun mergeGenres(song: List<SourceAnswer>, artist: List<SourceAnswer>, canonical: (String) -> String = { it }): List<String> {
    val score = LinkedHashMap<String, Double>()
    for ((answers, weight) in listOf(song to 1.0, artist to ARTIST_WEIGHT)) {
        for (answer in answers) {
            answer.genres.map(canonical).distinct().forEachIndexed { place, genre -> score.merge(genre, weight / (place + 1), Double::plus) }
        }
    }
    val order = score.keys.withIndex().associate { it.value to it.index }
    return score.entries.sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { order.getValue(it.key) })
        .map { it.key }.take(MAX_GENRES)
}

/**
 * The song's genres from the answers about the song and its main artist: found if any source knew
 * any; otherwise failed if a source could not be reached (so it is tried again), else unknown.
 */
fun combine(song: Answers, artist: Answers?, canonical: (String) -> String = { it }): GenreResult {
    val genres = mergeGenres(song.found, artist?.found.orEmpty(), canonical)
    val sources = (song.found + artist?.found.orEmpty()).joinToString { it.source }
    return when {
        genres.isNotEmpty() -> GenreResult.Found(genres, sources)
        song.failed || artist?.failed == true -> GenreResult.Failed
        else -> GenreResult.Unknown
    }
}
