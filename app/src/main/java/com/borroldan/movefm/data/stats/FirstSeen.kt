package com.borroldan.movefm.data.stats

import com.borroldan.movefm.data.genre.genreFromKey
import com.borroldan.movefm.data.genre.genreKey
import java.time.Instant
import java.time.ZoneId

/**
 * When each artist and genre was first listened to, kept under Users/{uid}/firstSeen/artists/{name}
 * and firstSeen/genres/{genre} (epoch ms, keys made safe with [genreKey]). The background genre pass
 * goes through the history and lowers a time whenever it meets an earlier listen, so listens
 * imported later still move "first seen" back.
 */
class FirstSeenIndex(artists: Map<String, Long>, genres: Map<String, Long>) {
    private val artists = HashMap(artists)
    private val genres = HashMap(genres)
    private val pending = HashMap<String, Any?>()

    /** Records a listen of [artist] with [genreNames] at [playedAt]; changes wait in [drain]. */
    fun note(playedAt: Long, artist: String?, genreNames: List<String>) {
        artist?.takeIf { it.isNotBlank() }?.let { lower(artists, "artists", nameKey(it), playedAt) }
        genreNames.forEach { lower(genres, "genres", it, playedAt) }
    }

    private fun lower(map: HashMap<String, Long>, list: String, key: String, playedAt: Long) {
        val known = map[key]
        if (known != null && known <= playedAt) return
        map[key] = playedAt
        pending["$PATH/$list/${genreKey(key.take(MAX_KEY_CHARS))}"] = playedAt
    }

    /** The database updates collected since the last call, as paths under the user's node. */
    fun drain(): Map<String, Any?> = HashMap(pending).also { pending.clear() }

    companion object {
        const val PATH = "firstSeen"
        private const val MAX_KEY_CHARS = 200

        /** Reads the index from the value of the firstSeen node. */
        fun fromValue(value: Any?): FirstSeenIndex {
            val node = value as? Map<*, *>
            return FirstSeenIndex(times(node?.get("artists")), times(node?.get("genres")))
        }

        /** One list of the index (artists or genres), with the keys decoded. */
        fun times(value: Any?): Map<String, Long> = (value as? Map<*, *>).orEmpty().mapNotNull { (k, v) ->
            val time = (v as? Number)?.toLong() ?: return@mapNotNull null
            (k as? String)?.let { genreFromKey(it) to time }
        }.toMap()
    }
}

/**
 * Database paths of what was saved about the time of [time], to drop when a listen then changes:
 * the summaries of its week and month, and the comfort zone values that compare with them (its
 * week and the next 13, its month and the next 3, its year and the next).
 */
fun summaryPathsAt(time: Long, zone: ZoneId): List<String> {
    val day = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
    val week = StatsPeriod.containing(PeriodKind.WEEK, day)
    val month = StatsPeriod.containing(PeriodKind.MONTH, day)
    val year = StatsPeriod.containing(PeriodKind.YEAR, day)
    return listOf(summaryPath(week), summaryPath(month)) +
        (0..StatsPeriod.USUAL_WEEKS).map { comfortPath(week.minus(-it)) } +
        (0..StatsPeriod.USUAL_MONTHS).map { comfortPath(month.minus(-it)) } +
        listOf(comfortPath(year), comfortPath(year.next()))
}

/** Where finished week and month summaries are saved under the user's node. */
const val STATS_CACHE = "statsCache"

/** Where each finished period's share outside the comfort zone is saved, with the format and zone it was counted in. */
const val COMFORT_CACHE = "$STATS_CACHE/comfort"

fun summaryPath(p: StatsPeriod) = "$STATS_CACHE/${p.kind.name.lowercase()}/${p.id}"

/** Year IDs get a letter in front, because the database would turn numeric keys into a list. */
fun comfortKey(p: StatsPeriod) = if (p.kind == PeriodKind.YEAR) "y${p.id}" else p.id

fun comfortPath(p: StatsPeriod) = "$COMFORT_CACHE/${p.kind.name.lowercase()}/${comfortKey(p)}"
