package com.borroldan.movefm.data.stats

import com.borroldan.movefm.data.genre.baseTitle
import com.borroldan.movefm.data.genre.genreFromKey
import com.borroldan.movefm.data.genre.genreKey
import com.borroldan.movefm.data.history.Play
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** An artist, album or song of a period with its number of listens. [detail] is the artist of albums and songs. */
data class Ranked(val count: Int, val label: String, val detail: String? = null, val image: String? = null, val id: String? = null)

/**
 * Everything the statistics need about one period, in a form that adds up: a year is the sum of
 * its months. Finished, complete weeks and months are saved, so they are not counted again.
 */
data class PeriodSummary(
    val listens: Int = 0,
    val listeningMs: Long = 0,
    /** Listens per day of the period; per month in a year put together from months. */
    val buckets: List<Int> = emptyList(),
    /** Days with at least one listen, and the days of the period counted so far. */
    val activeDays: Int = 0,
    val days: Int = 0,
    /** Keyed by [nameKey] of the main artist; of "artist|album"; of "artist|title". */
    val artists: Map<String, Ranked> = emptyMap(),
    val albums: Map<String, Ranked> = emptyMap(),
    val songs: Map<String, Ranked> = emptyMap(),
    /** How much of the listening each genre had: every listen adds 1 to each of its genres. */
    val genres: Map<String, Double> = emptyMap(),
    /** Listens looked up without any genre found, and listens not looked up yet. */
    val noGenre: Int = 0,
    val untagged: Int = 0,
    /** Listens per decade of the song's original year (1990 for the 1990s). */
    val decades: Map<Int, Int> = emptyMap(),
    /** Listens whose year is unknown, and listens whose year was not looked up yet. */
    val noYear: Int = 0,
    val pendingYears: Int = 0,
) {
    /** Every listen's genres and year were looked up, so the summary will not change any more. */
    val complete: Boolean get() = untagged == 0 && pendingYears == 0
}

/** Artists, albums and songs are matched by name, ignoring case, so imported and tracked listens meet. */
fun nameKey(name: String): String = name.trim().lowercase()

/** Counts [plays] into the summary of [period]; plays outside it are ignored. [today] limits the days of a running period. */
fun summarize(plays: List<Play>, period: StatsPeriod, zone: ZoneId, today: LocalDate): PeriodSummary {
    val buckets = IntArray(period.days)
    val artists = HashMap<String, Ranked>()
    val albums = HashMap<String, Ranked>()
    val songs = HashMap<String, Ranked>()
    val genres = HashMap<String, Double>()
    val decades = HashMap<Int, Int>()
    var listens = 0
    var ms = 0L
    var noGenre = 0
    var untagged = 0
    var noYear = 0
    var pendingYears = 0
    val sorted = plays.sortedBy { it.playedAt }
    val listened = listenedTimes(sorted)
    for ((index, play) in sorted.withIndex()) {
        val day = Instant.ofEpochMilli(play.playedAt).atZone(zone).toLocalDate()
        if (day !in period) continue
        buckets[ChronoUnit.DAYS.between(period.start, day).toInt()]++
        listens++
        ms += listened[index]
        val artist = play.artists.firstOrNull()?.name?.takeIf { it.isNotBlank() } ?: UNKNOWN_ARTIST
        artists.add(nameKey(artist), artist, null, play.imageUrl, play.artists.firstOrNull()?.id)
        play.album?.takeIf { it.isNotBlank() }?.let { albums.add(nameKey("$artist|$it"), it, artist, play.imageUrl) }
        val title = baseTitle(play.title)
        songs.add(nameKey("$artist|$title"), title, artist, play.imageUrl)
        when {
            play.genres == null -> untagged++
            play.genres.isEmpty() -> noGenre++
            else -> play.genres.distinct().forEach { genres.merge(it, 1.0, Double::plus) }
        }
        when (val year = play.originalYear) {
            null -> pendingYears++
            0 -> noYear++
            else -> decades.merge(year / 10 * 10, 1, Int::plus)
        }
    }
    val counted = when {
        today in period -> ChronoUnit.DAYS.between(period.start, today).toInt() + 1
        today.isBefore(period.start) -> 0
        else -> period.days
    }
    return PeriodSummary(
        listens = listens,
        listeningMs = ms,
        buckets = buckets.toList(),
        activeDays = buckets.count { it > 0 },
        days = counted,
        artists = artists,
        albums = albums,
        songs = songs,
        genres = genres,
        noGenre = noGenre,
        untagged = untagged,
        decades = decades,
        noYear = noYear,
        pendingYears = pendingYears,
    )
}

private const val UNKNOWN_ARTIST = "Unknown artist"

private fun HashMap<String, Ranked>.add(key: String, label: String, detail: String?, image: String?, id: String? = null) {
    val old = this[key]
    this[key] = if (old == null) Ranked(1, label, detail, image, id) else old.copy(count = old.count + 1, image = old.image ?: image, id = old.id ?: id)
}

/**
 * How long each of [plays] (oldest first) really played. Live and imported listens carry the
 * measured time. Spotify's list gives only the end of a listen, so for those it is the time since
 * the previous listen ended, at most the track length; a live listen whose end was not recorded is
 * cut at the next listen's time the same way.
 */
internal fun listenedTimes(plays: List<Play>): List<Long> {
    var previousEnd: Long? = null
    return plays.mapIndexed { index, play ->
        val length = play.durationMs
        val time = when {
            play.listenedMs != null -> play.listenedMs
            play.source == Play.SOURCE_LIVE -> {
                val next = plays.getOrNull(index + 1)?.playedAt?.let { it - play.playedAt }
                listOfNotNull(length, next).minOrNull() ?: 0L
            }
            // Imported before the listened time was kept: nothing reliable is known.
            play.source == Play.SOURCE_IMPORT -> 0L
            else -> {
                val gap = previousEnd?.let { (play.playedAt - it).coerceAtLeast(0L) }
                listOfNotNull(length, gap).minOrNull() ?: 0L
            }
        }
        // Live listens are keyed by their start, the others by their end.
        previousEnd = if (play.source == Play.SOURCE_LIVE) play.playedAt + time else play.playedAt
        time
    }
}

/** A year from its months; its buckets are the months' listens. */
fun mergeMonths(months: List<PeriodSummary>): PeriodSummary = PeriodSummary(
    listens = months.sumOf { it.listens },
    listeningMs = months.sumOf { it.listeningMs },
    buckets = months.map { it.listens },
    activeDays = months.sumOf { it.activeDays },
    days = months.sumOf { it.days },
    artists = mergeRanked(months.map { it.artists }),
    albums = mergeRanked(months.map { it.albums }),
    songs = mergeRanked(months.map { it.songs }),
    genres = months.flatMap { it.genres.entries }.groupingBy { it.key }.fold(0.0) { sum, e -> sum + e.value },
    noGenre = months.sumOf { it.noGenre },
    untagged = months.sumOf { it.untagged },
    decades = months.flatMap { it.decades.entries }.groupingBy { it.key }.fold(0) { sum, e -> sum + e.value },
    noYear = months.sumOf { it.noYear },
    pendingYears = months.sumOf { it.pendingYears },
)

private fun mergeRanked(maps: List<Map<String, Ranked>>): Map<String, Ranked> {
    val result = HashMap<String, Ranked>()
    for (map in maps) for ((key, item) in map) {
        val old = result[key]
        result[key] = if (old == null) item else old.copy(count = old.count + item.count, image = old.image ?: item.image, id = old.id ?: item.id)
    }
    return result
}

/** Version of the saved form; raise it when [summaryToMap] changes, so older summaries are counted again. */
const val SUMMARY_FORMAT = 2

/**
 * The database form of a summary. Keys are made safe with [genreKey]; decades get a letter in
 * front, because the database would turn numeric keys into a list.
 */
fun summaryToMap(summary: PeriodSummary, zone: ZoneId): Map<String, Any?> = mapOf(
    "v" to SUMMARY_FORMAT,
    "z" to zone.id,
    "n" to summary.listens,
    "ms" to summary.listeningMs,
    "b" to summary.buckets.withIndex().associate { (i, n) -> "d$i" to n },
    "ad" to summary.activeDays,
    "d" to summary.days,
    "ar" to rankedToMap(summary.artists),
    "al" to rankedToMap(summary.albums),
    "so" to rankedToMap(summary.songs),
    "g" to summary.genres.mapKeys { safeKey(it.key) },
    "ng" to summary.noGenre,
    "dc" to summary.decades.mapKeys { "d${it.key}" },
    "ny" to summary.noYear,
)

/** A saved summary, or null if it was saved in another form or another time zone. */
fun summaryFromMap(map: Map<*, *>, zone: ZoneId): PeriodSummary? {
    if (map.num("v")?.toInt() != SUMMARY_FORMAT || map["z"] != zone.id) return null
    val buckets = (map["b"] as? Map<*, *>).orEmpty()
        .mapNotNull { (k, v) -> (k as? String)?.removePrefix("d")?.toIntOrNull()?.let { it to ((v as? Number)?.toInt() ?: 0) } }
    val size = (buckets.maxOfOrNull { it.first } ?: -1) + 1
    val list = IntArray(size).also { array -> buckets.forEach { (i, n) -> array[i] = n } }.toList()
    return PeriodSummary(
        listens = map.num("n")?.toInt() ?: 0,
        listeningMs = map.num("ms")?.toLong() ?: 0,
        buckets = list,
        activeDays = map.num("ad")?.toInt() ?: 0,
        days = map.num("d")?.toInt() ?: 0,
        artists = rankedFromMap(map["ar"]),
        albums = rankedFromMap(map["al"]),
        songs = rankedFromMap(map["so"]),
        genres = (map["g"] as? Map<*, *>).orEmpty()
            .mapNotNull { (k, v) -> (k as? String)?.let { genreFromKey(it) to ((v as? Number)?.toDouble() ?: 0.0) } }.toMap(),
        noGenre = map.num("ng")?.toInt() ?: 0,
        decades = (map["dc"] as? Map<*, *>).orEmpty()
            .mapNotNull { (k, v) -> (k as? String)?.removePrefix("d")?.toIntOrNull()?.let { it to ((v as? Number)?.toInt() ?: 0) } }.toMap(),
        noYear = map.num("ny")?.toInt() ?: 0,
    )
}

/** Database keys may be at most 768 bytes; names that long are cut, which can only merge two absurdly long names. */
private fun safeKey(key: String): String = genreKey(key.take(MAX_KEY_CHARS))

private const val MAX_KEY_CHARS = 200

private fun rankedToMap(items: Map<String, Ranked>): Map<String, Any?> = items.entries.associate { (key, item) ->
    safeKey(key) to mapOf("n" to item.count, "l" to item.label, "s" to item.detail, "i" to item.image, "a" to item.id)
}

private fun rankedFromMap(value: Any?): Map<String, Ranked> = (value as? Map<*, *>).orEmpty().mapNotNull { (k, v) ->
    val key = k as? String ?: return@mapNotNull null
    val item = v as? Map<*, *> ?: return@mapNotNull null
    val label = item["l"] as? String ?: return@mapNotNull null
    genreFromKey(key) to Ranked(item.num("n")?.toInt() ?: 0, label, item["s"] as? String, item["i"] as? String, item["a"] as? String)
}.toMap()

private fun Map<*, *>.num(key: String): Number? = this[key] as? Number
