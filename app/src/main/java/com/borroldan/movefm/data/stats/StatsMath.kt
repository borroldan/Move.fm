package com.borroldan.movefm.data.stats

import kotlin.math.exp
import kotlin.math.ln

/**
 * The effective number of genres: e to the Shannon entropy of their shares. Listening spread evenly
 * over 6 genres gives 6; 90% of one genre and the rest spread over five others gives about 2. 0 if
 * there are no genres.
 */
fun effectiveNumber(weights: Collection<Double>): Double {
    val total = weights.sum()
    if (total <= 0.0) return 0.0
    val entropy = -weights.filter { it > 0.0 }.sumOf { val p = it / total; p * ln(p) }
    return exp(entropy)
}

/** The numbers shown for a period, and averaged for "your usual". */
data class PeriodMetrics(
    val listens: Double,
    val minutes: Double,
    val artists: Double,
    val albums: Double,
    val songs: Double,
    /** [effectiveNumber] of the genres. */
    val variety: Double,
    /** Artists never listened to before the period, and the share of listens they got. */
    val newArtists: Double,
    val newArtistShare: Double,
    /** Genres never listened to before the period. */
    val newGenres: Double,
    /** The share of listens that went to the three most played artists; lower means less looping. */
    val loopShare: Double,
    /** 1 − different songs / listens: how much of the listening was replays. */
    val repetition: Double,
    /** The share of the period's days with any listening. */
    val consistency: Double,
)

/**
 * The metrics of [summary], a period starting at [start] (epoch ms). An artist or genre missing
 * from the first-seen index has not been indexed yet, which only happens to the newest listens, so
 * it counts as new.
 */
fun metrics(summary: PeriodSummary, start: Long, firstArtists: Map<String, Long>, firstGenres: Map<String, Long>): PeriodMetrics {
    val listens = summary.listens.toDouble()
    val newArtists = summary.artists.filterKeys { key -> firstArtists[key]?.let { it >= start } ?: true }
    val top3 = summary.artists.values.map { it.count }.sortedDescending().take(LOOP_ARTISTS).sum()
    return PeriodMetrics(
        listens = listens,
        minutes = summary.listeningMs / 60_000.0,
        artists = summary.artists.size.toDouble(),
        albums = summary.albums.size.toDouble(),
        songs = summary.songs.size.toDouble(),
        variety = effectiveNumber(summary.genres.values),
        newArtists = newArtists.size.toDouble(),
        newArtistShare = if (listens > 0) newArtists.values.sumOf { it.count } / listens else 0.0,
        newGenres = summary.genres.keys.count { key -> firstGenres[key]?.let { it >= start } ?: true }.toDouble(),
        loopShare = if (listens > 0) top3 / listens else 0.0,
        repetition = if (listens > 0) 1.0 - summary.songs.size / listens else 0.0,
        consistency = if (summary.days > 0) summary.activeDays.toDouble() / summary.days else 0.0,
    )
}

const val LOOP_ARTISTS = 3

/**
 * The counts of a whole past period scaled to the part of it that matches a running period, by the
 * share of its listens that fell into that part. Shares and ratios stay as they are.
 */
fun PeriodMetrics.scaled(fraction: Double): PeriodMetrics = copy(
    listens = listens * fraction,
    minutes = minutes * fraction,
    artists = artists * fraction,
    albums = albums * fraction,
    songs = songs * fraction,
    newArtists = newArtists * fraction,
    newGenres = newGenres * fraction,
)

/** The average of [all]; null if there is nothing to average. */
fun average(all: List<PeriodMetrics>): PeriodMetrics? {
    if (all.isEmpty()) return null
    fun avg(f: (PeriodMetrics) -> Double) = all.sumOf(f) / all.size
    return PeriodMetrics(
        listens = avg { it.listens },
        minutes = avg { it.minutes },
        artists = avg { it.artists },
        albums = avg { it.albums },
        songs = avg { it.songs },
        variety = avg { it.variety },
        newArtists = avg { it.newArtists },
        newArtistShare = avg { it.newArtistShare },
        newGenres = avg { it.newGenres },
        loopShare = avg { it.loopShare },
        repetition = avg { it.repetition },
        consistency = avg { it.consistency },
    )
}

enum class RadarAxis { VARIETY, DISCOVERY, BREADTH, REPETITION, CONSISTENCY }

/**
 * The listening profile on a 0–1 scale per axis. Variety uses 1 − 1/effective genres, which grows
 * quickly for the first few genres and slowly after (1 genre: 0, 2: 0.5, 5: 0.8, 10: 0.9).
 */
fun radar(m: PeriodMetrics): Map<RadarAxis, Double> = mapOf(
    RadarAxis.VARIETY to if (m.variety >= 1.0) 1.0 - 1.0 / m.variety else 0.0,
    RadarAxis.DISCOVERY to m.newArtistShare,
    RadarAxis.BREADTH to 1.0 - m.loopShare,
    RadarAxis.REPETITION to m.repetition,
    RadarAxis.CONSISTENCY to m.consistency,
).mapValues { it.value.coerceIn(0.0, 1.0) }

enum class Familiarity { CORE, OCCASIONAL, RETURNING, NEW }

/** The genres of a period sorted by how familiar they are, with each genre's weight. */
data class ComfortZone(val groups: Map<Familiarity, List<Pair<String, Double>>>) {
    val total: Double get() = groups.values.sumOf { list -> list.sumOf { it.second } }

    /** The share of the period's genre listening outside the core genres. */
    val outsideCore: Double
        get() = total.takeIf { it > 0 }?.let { (it - groups[Familiarity.CORE].orEmpty().sumOf { g -> g.second }) / it } ?: 0.0
}

/**
 * Sorts the genres of [current] by [past] periods (those with listening only):
 * - core: in at least half of them;
 * - returning: in none of them, but listened to before;
 * - new: never listened to before [start];
 * - occasional: everything else.
 * Null if there are no past periods to compare with.
 */
fun comfortZone(current: Map<String, Double>, past: List<Map<String, Double>>, firstGenres: Map<String, Long>, start: Long): ComfortZone? {
    if (past.isEmpty()) return null
    val groups = current.entries.sortedByDescending { it.value }.groupBy({ (genre, _) ->
        val seenIn = past.count { genre in it }
        when {
            seenIn >= coreNeeded(past.size) -> Familiarity.CORE
            seenIn > 0 -> Familiarity.OCCASIONAL
            firstGenres[genre]?.let { it >= start } ?: true -> Familiarity.NEW
            else -> Familiarity.RETURNING
        }
    }, { it.key to it.value })
    return ComfortZone(groups)
}

/** In how many of [pastCount] periods a genre has to appear to belong to the core. */
private fun coreNeeded(pastCount: Int) = (pastCount + 1) / 2

/**
 * The share of [current]'s genre listening outside the core genres of [past] (the comfort zone
 * of [comfortZone]); null without genre listening or past periods. It depends only on these
 * genres, so a finished period's value never changes and can be saved.
 */
fun outsideCore(current: Map<String, Double>, past: List<Map<String, Double>>): Double? {
    val total = current.values.sum()
    if (total <= 0.0 || past.isEmpty()) return null
    val core = current.filterKeys { genre -> past.count { genre in it } >= coreNeeded(past.size) }.values.sum()
    return (total - core) / total
}
