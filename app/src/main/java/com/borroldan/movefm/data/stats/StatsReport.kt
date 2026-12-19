package com.borroldan.movefm.data.stats

import java.time.ZoneId

/** What [StatsRepository] loads for one period: the summaries the page is computed from. */
data class StatsData(
    val period: StatsPeriod,
    val current: PeriodSummary,
    /** The periods "your usual" averages, with their summaries; empty ones are left out. */
    val usual: List<Pair<StatsPeriod, PeriodSummary>>,
    /** The periods of the genre chart, oldest first, the current one last. */
    val trend: List<Pair<StatsPeriod, PeriodSummary>>,
    /** The periods defining the comfort zone; empty ones are left out. */
    val comfort: List<Pair<StatsPeriod, PeriodSummary>>,
    /**
     * Every finished period of this kind with its share outside the comfort zone, each measured
     * against its own earlier periods ([outsideCore]), oldest first.
     */
    val comfortHistory: List<Pair<StatsPeriod, Double>> = emptyList(),
    val firstArtists: Map<String, Long>,
    val firstGenres: Map<String, Long>,
    val zone: ZoneId,
    val isCurrent: Boolean,
    /**
     * For a running period, the number of its buckets (days, or months of a year) begun so far:
     * counts are then compared with the usual periods up to the same point.
     */
    val elapsedBuckets: Int?,
)

/** One bar group of the listening chart: this period and the usual value at the same place. */
data class Bar(val index: Int, val value: Int, val usual: Double?)

/** A genre's share of the listening. [colorSlot] is its chart color, null for "Other" and "No genre data". */
data class GenreShare(val name: String?, val share: Double, val colorSlot: Int?)

/** A band of the genre chart: [name] null means "No genre data", [other] the genres outside the top. */
data class GenreSeries(val name: String?, val colorSlot: Int?, val shares: List<Double>, val other: Boolean = false)

/** [artistId] is the Spotify ID of the item's artist, for the artist's picture; null if unknown. */
data class TopItem(val label: String, val detail: String?, val image: String?, val count: Int, val isNew: Boolean, val artistId: String? = null)

data class DecadeShare(val decade: Int, val share: Double, val usualShare: Double?)

/** Everything the statistics page shows, computed from [StatsData]. */
data class StatsReport(
    val period: StatsPeriod,
    val isCurrent: Boolean,
    val current: PeriodMetrics,
    val usual: PeriodMetrics?,
    val bars: List<Bar>,
    val topGenres: List<GenreShare>,
    val genreTrend: List<GenreSeries>,
    val trendPeriods: List<StatsPeriod>,
    /** Share of listens without genre data; listens in the genre chart's periods whose genres are still being looked up. */
    val noGenreShare: Double,
    val pendingGenres: Int,
    val comfort: ComfortZone?,
    /** The average share outside the comfort zone over the usual periods. */
    val usualOutsideCore: Double?,
    /** The share outside the comfort zone of every period up to this one, oldest first. */
    val comfortHistory: List<Pair<StatsPeriod, Double>>,
    /** The average over the first periods (as many as "your usual" has), when there are more than that. */
    val startOutsideCore: Double?,
    val topArtists: List<TopItem>,
    val topAlbums: List<TopItem>,
    val topSongs: List<TopItem>,
    val radar: Map<RadarAxis, Double>,
    val usualRadar: Map<RadarAxis, Double>?,
    val decades: List<DecadeShare>,
    /** Share of listens whose original year is unknown or still being looked up. */
    val unknownYearShare: Double,
)

/** Genres with their own color in the charts; the rest are "Other". */
const val COLORED_GENRES = 8
const val TOP_LIST_SIZE = 10
const val TOP_GENRES_SHOWN = 8
/** Decades before this are shown together. */
const val FIRST_DECADE = 1960

/** Builds the page. [includeNoGenre] adds the listens without genre data to the genre shares. */
fun buildReport(data: StatsData, includeNoGenre: Boolean): StatsReport {
    val start = data.period.startMillis(data.zone)
    val current = metrics(data.current, start, data.firstArtists, data.firstGenres)
    val usualMetrics = average(
        data.usual.map { (p, s) ->
            val m = metrics(s, p.startMillis(data.zone), data.firstArtists, data.firstGenres)
            val elapsed = data.elapsedBuckets
            if (elapsed == null || s.listens == 0) m else m.scaled(s.buckets.take(elapsed).sum().toDouble() / s.listens)
        },
    )

    // Every genre in this period's list gets a color, the same one in the chart; the free colors go
    // to the genres most listened to over the whole chart. Slots follow the chart totals, so the
    // toggle never repaints a genre.
    val trendTotals = data.trend.flatMap { it.second.genres.entries }.groupingBy { it.key }.fold(0.0) { sum, e -> sum + e.value }
    val byTotal = compareByDescending<String> { trendTotals[it] ?: 0.0 }.thenBy { it }
    val listed = data.current.genres.entries.sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { it.key })
        .take(TOP_GENRES_SHOWN).map { it.key }
    val colored = (listed + trendTotals.keys.sortedWith(byTotal)).distinct().take(COLORED_GENRES).sortedWith(byTotal)
    val slotOf = colored.withIndex().associate { it.value to it.index }

    fun genreBase(s: PeriodSummary) = s.genres.values.sum() + if (includeNoGenre) s.noGenre else 0
    val base = genreBase(data.current)
    val topGenres = buildList {
        data.current.genres.entries.filter { it.key in listed }
            .forEach { add(GenreShare(it.key, if (base > 0) it.value / base else 0.0, slotOf[it.key])) }
        if (includeNoGenre && data.current.noGenre > 0) add(GenreShare(null, data.current.noGenre / base, null))
    }.sortedByDescending { it.share }

    val trendSeries = buildList {
        colored.forEach { genre ->
            add(GenreSeries(genre, slotOf[genre], data.trend.map { (_, s) -> genreBase(s).let { b -> if (b > 0) (s.genres[genre] ?: 0.0) / b else 0.0 } }))
        }
        val other = data.trend.map { (_, s) ->
            val b = genreBase(s)
            if (b > 0) s.genres.filterKeys { it !in slotOf }.values.sum() / b else 0.0
        }
        if (other.any { it > 0 }) add(GenreSeries(null, null, other, other = true))
        if (includeNoGenre) {
            val none = data.trend.map { (_, s) -> genreBase(s).let { b -> if (b > 0) s.noGenre / b else 0.0 } }
            if (none.any { it > 0 }) add(GenreSeries(null, null, none))
        }
    }

    val comfort = comfortZone(data.current.genres, data.comfort.map { it.second.genres }, data.firstGenres, start)
    val earlier = data.comfortHistory.filter { it.first.start < data.period.start }
    val usualSet = if (data.period.kind == PeriodKind.YEAR) setOf(data.period.previous()) else data.period.usualPeriods().toSet()
    val window = usualSet.size
    val history = earlier + listOfNotNull(outsideCore(data.current.genres, data.comfort.map { it.second.genres })?.let { data.period to it })
    return StatsReport(
        period = data.period,
        isCurrent = data.isCurrent,
        current = current,
        usual = usualMetrics,
        bars = bars(data),
        topGenres = topGenres,
        genreTrend = trendSeries,
        trendPeriods = data.trend.map { it.first },
        noGenreShare = data.current.listens.takeIf { it > 0 }?.let { data.current.noGenre.toDouble() / it } ?: 0.0,
        pendingGenres = data.trend.sumOf { it.second.untagged },
        comfort = comfort,
        usualOutsideCore = earlier.filter { it.first in usualSet }.map { it.second }.takeIf { it.isNotEmpty() }?.average(),
        comfortHistory = history,
        startOutsideCore = earlier.takeIf { it.size > window }?.take(window)?.map { it.second }?.average(),
        topArtists = top(data.current.artists) { key -> isNewArtist(key, data, start) },
        topAlbums = top(data.current.albums) { key -> isNewArtist(key.substringBefore('|'), data, start) },
        topSongs = top(data.current.songs) { key -> isNewArtist(key.substringBefore('|'), data, start) },
        radar = radar(current),
        usualRadar = usualMetrics?.let(::radar),
        decades = decades(data.current, data.usual.map { it.second }),
        unknownYearShare = data.current.listens.takeIf { it > 0 }
            ?.let { (data.current.noYear + data.current.pendingYears).toDouble() / it } ?: 0.0,
    )
}

private fun isNewArtist(key: String, data: StatsData, start: Long) = data.firstArtists[key]?.let { it >= start } ?: true

private fun top(items: Map<String, Ranked>, isNew: (String) -> Boolean): List<TopItem> =
    items.entries.sortedWith(compareByDescending<Map.Entry<String, Ranked>> { it.value.count }.thenBy { it.value.label.lowercase() })
        .take(TOP_LIST_SIZE)
        .map { (key, item) -> TopItem(item.label, item.detail, item.image, item.count, isNew(key), item.id) }

/**
 * The listening chart: days of a week, weeks of a month (days 1–7, 8–14, …) or months of a year,
 * each with the usual value at the same place averaged over the usual periods.
 */
private fun bars(data: StatsData): List<Bar> {
    fun groups(s: PeriodSummary): List<Int> = when (data.period.kind) {
        PeriodKind.MONTH -> s.buckets.chunked(DAYS_PER_BAR).map { it.sum() }
        else -> s.buckets
    }
    val current = groups(data.current)
    val usual = data.usual.map { groups(it.second) }
    return current.mapIndexed { i, n ->
        val values = usual.mapNotNull { it.getOrNull(i) }
        Bar(i, n, values.takeIf { it.isNotEmpty() }?.average())
    }
}

private const val DAYS_PER_BAR = 7

/** Decades with known years; songs from before [FIRST_DECADE] are counted together under its previous decade. */
private fun decades(current: PeriodSummary, usual: List<PeriodSummary>): List<DecadeShare> {
    fun shares(s: PeriodSummary): Map<Int, Double> {
        val total = s.decades.values.sum().toDouble()
        if (total <= 0) return emptyMap()
        return s.decades.entries.groupingBy { if (it.key < FIRST_DECADE) FIRST_DECADE - 10 else it.key }
            .fold(0) { sum, e -> sum + e.value }.mapValues { it.value / total }
    }
    val now = shares(current)
    val before = usual.map(::shares).filter { it.isNotEmpty() }
    val all = (now.keys + before.flatMap { it.keys }).toSortedSet()
    if (now.isEmpty()) return emptyList()
    return (all.first()..all.last() step 10).map { decade ->
        DecadeShare(decade, now[decade] ?: 0.0, before.takeIf { it.isNotEmpty() }?.map { it[decade] ?: 0.0 }?.average())
    }
}
