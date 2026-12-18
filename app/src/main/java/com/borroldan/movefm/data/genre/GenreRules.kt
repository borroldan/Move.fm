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

/** The genre name a [genreKey] stands for. */
fun genreFromKey(key: String): String = Regex("%([0-9A-F]{2})").replace(key) { it.groupValues[1].toInt(16).toChar().toString() }

/** Database paths and amounts that change the monthly counts when [plays] (time to genres) are added or, with -1, removed. */
fun countChanges(plays: List<Pair<Long, List<String>>>, sign: Int): Map<String, Long> =
    plays.flatMap { (playedAt, genres) -> genres.distinct().map { "genreCounts/${monthOf(playedAt)}/${genreKey(it)}" } }
        .groupingBy { it }.eachCount().mapValues { (_, n) -> sign.toLong() * n }

/**
 * Tries [steps] in order and returns the first non-empty answer. A step returns null when it does
 * not apply (for example the song has no Spotify ID) and throws when its source cannot be reached.
 */
suspend fun firstFound(steps: List<Pair<String, suspend () -> List<String>?>>, onError: (Throwable) -> Unit = {}): GenreResult {
    var failed = false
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
        if (!genres.isNullOrEmpty()) return GenreResult.Found(genres, source)
    }
    return if (failed) GenreResult.Failed else GenreResult.Unknown
}
