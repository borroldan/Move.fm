package com.borroldan.movefm.data.stats

import com.borroldan.movefm.data.history.ArtistRef
import com.borroldan.movefm.data.history.Play
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private val week = StatsPeriod.containing(PeriodKind.WEEK, LocalDate.of(2026, 12, 16))

    private fun play(
        day: LocalDate,
        artist: String,
        title: String,
        genres: List<String>? = listOf("rock"),
        year: Int? = 1994,
        album: String? = "Album",
        hour: Int = 12,
    ) = Play(
        playedAt = day.atTime(hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli(),
        title = title,
        artists = listOf(ArtistRef(null, artist)),
        album = album,
        durationMs = 180_000,
        genres = genres,
        originalYear = year,
    )

    @Test
    fun weeksRunFromMondayToSundayAndHaveIsoNames() {
        assertEquals(LocalDate.of(2026, 12, 14), week.start)
        assertEquals(LocalDate.of(2026, 12, 21), week.end)
        assertEquals("2026-W51", week.id)
        assertEquals("2026-12", StatsPeriod.containing(PeriodKind.MONTH, LocalDate.of(2026, 12, 18)).id)
        assertEquals("2026", StatsPeriod.containing(PeriodKind.YEAR, LocalDate.of(2026, 12, 18)).id)
        // The first ISO week of 2027 starts on 4 January.
        assertEquals("2026-W53", StatsPeriod.containing(PeriodKind.WEEK, LocalDate.of(2027, 1, 2)).id)
    }

    @Test
    fun usualIsThreeMonthsOfWeeksOrMonthsAndTheYearBefore() {
        assertEquals(13, week.usualPeriods().size)
        assertEquals(week.minus(13), week.usualPeriods().last())
        val month = StatsPeriod.containing(PeriodKind.MONTH, LocalDate.of(2026, 3, 5))
        assertEquals(listOf("2026-02", "2026-01", "2025-12"), month.usualPeriods().map { it.id })
        val year = StatsPeriod.containing(PeriodKind.YEAR, LocalDate.of(2026, 3, 5))
        assertEquals(listOf("2025"), year.usualPeriods().map { it.id })
        assertEquals(12, year.comfortPeriods().size)
        assertEquals(week, week.trendPeriods().last())
        assertEquals(8, week.trendPeriods().size)
    }

    @Test
    fun summariesCountListensArtistsGenresAndDecades() {
        val mon = LocalDate.of(2026, 12, 14)
        val plays = listOf(
            play(mon, "The Cranberries", "Zombie - Remastered 2020", listOf("rock", "grunge")),
            play(mon, "the cranberries", "Zombie", listOf("rock"), album = "No Need To Argue"),
            play(mon.plusDays(2), "Gorillaz", "Kids with Guns", emptyList(), year = 2005),
            play(mon.plusDays(3), "New Artist", "Song", null, year = null, album = null),
            // Outside the week.
            play(mon.minusDays(1), "Gorillaz", "Feel Good Inc."),
        )
        val s = summarize(plays, week, zone, today = LocalDate.of(2026, 12, 18))
        assertEquals(4, s.listens)
        assertEquals(listOf(2, 0, 1, 1, 0, 0, 0), s.buckets)
        assertEquals(3, s.activeDays)
        assertEquals(5, s.days)
        // Names are matched without case, and version suffixes do not make another song.
        assertEquals(2, s.artists.getValue("the cranberries").count)
        assertEquals(2, s.songs.getValue("the cranberries|zombie").count)
        assertEquals(3, s.albums.size)
        // Every listen counts fully for each of its genres.
        assertEquals(2.0, s.genres.getValue("rock"), 1e-9)
        assertEquals(1.0, s.genres.getValue("grunge"), 1e-9)
        assertEquals(1, s.noGenre)
        assertEquals(1, s.untagged)
        assertEquals(mapOf(1990 to 2, 2000 to 1), s.decades)
        assertEquals(1, s.pendingYears)
        assertFalse(s.complete)
    }

    @Test
    fun aYearIsTheSumOfItsMonths() {
        val jan = PeriodSummary(listens = 2, buckets = listOf(1, 1), activeDays = 2, days = 31, artists = mapOf("a" to Ranked(2, "A")), genres = mapOf("rock" to 2.0))
        val feb = PeriodSummary(listens = 3, buckets = listOf(3), activeDays = 1, days = 28, artists = mapOf("a" to Ranked(1, "A"), "b" to Ranked(2, "B")), genres = mapOf("rock" to 1.0, "pop" to 2.0))
        val year = mergeMonths(listOf(jan, feb))
        assertEquals(5, year.listens)
        assertEquals(listOf(2, 3), year.buckets)
        assertEquals(3, year.artists.getValue("a").count)
        assertEquals(3.0, year.genres.getValue("rock"), 1e-9)
        assertEquals(59, year.days)
    }

    @Test
    fun savedSummariesComeBackUnchangedButOnlyInTheSameZone() {
        val s = summarize(
            listOf(play(LocalDate.of(2026, 12, 14), "A.B. / C", "Song.1", listOf("funk / soul"))),
            week, zone, today = LocalDate.of(2027, 1, 1),
        )
        val stored = summaryToMap(s, zone)
        assertEquals(s, summaryFromMap(stored, zone))
        assertNull(summaryFromMap(stored, ZoneId.of("Europe/Budapest")))
        assertNull(summaryFromMap(stored + ("v" to SUMMARY_FORMAT + 1), zone))
    }

    @Test
    fun varietyIsTheEffectiveNumberOfGenres() {
        assertEquals(0.0, effectiveNumber(emptyList()), 1e-9)
        assertEquals(1.0, effectiveNumber(listOf(7.0)), 1e-9)
        assertEquals(4.0, effectiveNumber(listOf(2.0, 2.0, 2.0, 2.0)), 1e-9)
        // Mostly one genre counts as little more than one.
        assertTrue(effectiveNumber(listOf(90.0, 2.0, 2.0, 2.0, 2.0, 2.0)) < 2.0)
    }

    @Test
    fun newArtistsAndLoopShareComeFromTheFirstSeenIndex() {
        val start = week.startMillis(zone)
        val s = PeriodSummary(
            listens = 10,
            days = 7,
            activeDays = 7,
            artists = mapOf("a" to Ranked(5, "A"), "b" to Ranked(2, "B"), "c" to Ranked(2, "C"), "d" to Ranked(1, "D")),
            songs = mapOf("a|1" to Ranked(5, "1"), "b|2" to Ranked(5, "2")),
            genres = mapOf("rock" to 6.0, "jazz" to 4.0),
        )
        val m = metrics(s, start, firstArtists = mapOf("a" to start - 1, "b" to start - 1, "c" to start + 1), firstGenres = mapOf("rock" to start - 1, "jazz" to start + 5))
        // c was first heard this week; d is not indexed yet, so it is new too.
        assertEquals(2.0, m.newArtists, 1e-9)
        assertEquals(0.3, m.newArtistShare, 1e-9)
        assertEquals(1.0, m.newGenres, 1e-9)
        assertEquals(0.9, m.loopShare, 1e-9)
        assertEquals(0.8, m.repetition, 1e-9)
        assertEquals(1.0, m.consistency, 1e-9)
    }

    @Test
    fun runningPeriodsAreComparedWithTheSamePartOfEarlierOnes() {
        val m = PeriodMetrics(100.0, 300.0, 20.0, 15.0, 60.0, 4.0, 5.0, 0.2, 2.0, 0.5, 0.4, 0.8)
        val half = m.scaled(0.5)
        assertEquals(50.0, half.listens, 1e-9)
        assertEquals(10.0, half.artists, 1e-9)
        assertEquals(4.0, half.variety, 1e-9)
        assertEquals(0.5, half.loopShare, 1e-9)
    }

    @Test
    fun genresAreSortedIntoTheComfortZone() {
        val start = 1_000L
        val past = listOf(
            mapOf("rock" to 5.0, "pop" to 1.0),
            mapOf("rock" to 4.0),
            mapOf("rock" to 3.0, "pop" to 2.0),
            mapOf("rock" to 6.0),
        )
        val first = mapOf("rock" to 1L, "pop" to 1L, "jazz" to 1L, "ambient" to 2_000L)
        val zone = comfortZone(mapOf("rock" to 6.0, "pop" to 2.0, "jazz" to 1.0, "ambient" to 1.0), past, first, start)
        assertNotNull(zone)
        // pop was in 2 of the 4 periods: half is enough for the core.
        assertEquals(listOf("rock", "pop"), zone!!.groups[Familiarity.CORE]?.map { it.first })
        assertEquals(listOf("jazz"), zone.groups[Familiarity.RETURNING]?.map { it.first })
        assertEquals(listOf("ambient"), zone.groups[Familiarity.NEW]?.map { it.first })
        assertEquals(0.2, zone.outsideCore, 1e-9)
        // A genre in 1 of 4 periods is occasional.
        val rare = comfortZone(mapOf("funk" to 1.0), past + listOf(mapOf("funk" to 1.0)), first + ("funk" to 1L), start)
        assertEquals(listOf("funk"), rare!!.groups[Familiarity.OCCASIONAL]?.map { it.first })
        assertNull(comfortZone(mapOf("rock" to 1.0), emptyList(), first, start))
    }

    @Test
    fun theRadarStaysBetweenZeroAndOne() {
        val r = radar(PeriodMetrics(1.0, 1.0, 1.0, 1.0, 1.0, 5.0, 1.0, 0.25, 0.0, 0.6, 0.1, 1.2))
        assertEquals(0.8, r.getValue(RadarAxis.VARIETY), 1e-9)
        assertEquals(0.25, r.getValue(RadarAxis.DISCOVERY), 1e-9)
        assertEquals(0.4, r.getValue(RadarAxis.BREADTH), 1e-9)
        assertEquals(1.0, r.getValue(RadarAxis.CONSISTENCY), 1e-9)
    }

    @Test
    fun theFirstSeenIndexOnlyMovesBackInTime() {
        val index = FirstSeenIndex(mapOf("a" to 100L), mapOf("rock" to 100L))
        index.note(200L, "A", listOf("rock", "funk / soul"))
        assertEquals(mapOf("firstSeen/genres/funk %2F soul" to 200L), index.drain())
        index.note(50L, "A", listOf("rock"))
        assertEquals(mapOf("firstSeen/artists/a" to 50L, "firstSeen/genres/rock" to 50L), index.drain())
        assertEquals(emptyMap<String, Any?>(), index.drain())
        assertEquals(mapOf("funk / soul" to 200L), FirstSeenIndex.times(mapOf("funk %2F soul" to 200L)))
    }

    @Test
    fun genreColorsDoNotChangeWhenListensWithoutGenresAreShown() {
        val s = PeriodSummary(listens = 10, days = 7, activeDays = 3, genres = mapOf("rock" to 5.0, "jazz" to 3.0), noGenre = 2)
        val data = StatsData(
            period = week,
            current = s,
            usual = emptyList(),
            trend = listOf(week to s),
            comfort = emptyList(),
            firstArtists = emptyMap(),
            firstGenres = emptyMap(),
            zone = zone,
            isCurrent = false,
            elapsedBuckets = null,
        )
        val without = buildReport(data, includeNoGenre = false)
        val with = buildReport(data, includeNoGenre = true)
        assertEquals(without.topGenres.filter { it.name != null }.map { it.name to it.colorSlot }, with.topGenres.filter { it.name != null }.map { it.name to it.colorSlot })
        assertEquals(0.625, without.topGenres.first().share, 1e-9)
        assertEquals(0.5, with.topGenres.first().share, 1e-9)
        assertEquals(0.2, with.topGenres.single { it.name == null }.share, 1e-9)
        assertEquals(0.2, with.noGenreShare, 1e-9)
    }

    @Test
    fun everyListedGenreHasItsOwnColorEvenIfOtherWeeksWereBigger() {
        // Earlier weeks are full of genres that this week hardly has; this week's list still gets colors.
        val earlier = PeriodSummary(listens = 90, days = 7, activeDays = 7, genres = (1..9).associate { "old$it" to 10.0 })
        val current = PeriodSummary(listens = 6, days = 7, activeDays = 3, genres = mapOf("rock" to 3.0, "pop" to 2.0, "grunge" to 1.0))
        val data = StatsData(
            period = week,
            current = current,
            usual = emptyList(),
            trend = listOf(week.minus(1) to earlier, week to current),
            comfort = emptyList(),
            firstArtists = emptyMap(),
            firstGenres = emptyMap(),
            zone = zone,
            isCurrent = false,
            elapsedBuckets = null,
        )
        val report = buildReport(data, includeNoGenre = false)
        val slots = report.topGenres.map { it.colorSlot }
        assertTrue(slots.all { it != null })
        assertEquals(slots.size, slots.toSet().size)
        // The chart uses the same colors, and the rest of its colors go to the biggest other genres.
        val chart = report.genreTrend.filter { it.name != null }.associate { it.name to it.colorSlot }
        report.topGenres.forEach { assertEquals(it.colorSlot, chart[it.name]) }
        assertEquals(COLORED_GENRES, chart.size)
    }

    @Test
    fun summaryPathsNameTheWeekAndMonthOfAListen() {
        val time = LocalDate.of(2026, 12, 31).atTime(23, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val paths = summaryPathsAt(time, zone)
        assertEquals(listOf("statsCache/week/2026-W53", "statsCache/month/2026-12"), paths.take(2))
        // The comfort values that compare with that week, month and year go too.
        assertTrue("statsCache/comfort/week/2026-W53" in paths)
        assertTrue("statsCache/comfort/week/2027-W13" in paths)
        assertFalse("statsCache/comfort/week/2027-W14" in paths)
        assertTrue("statsCache/comfort/month/2027-03" in paths)
        assertFalse("statsCache/comfort/month/2027-04" in paths)
        assertTrue("statsCache/comfort/year/y2027" in paths)
    }

    @Test
    fun listenedTimeIsMeasuredOrBoundedByTheNextListen() {
        val t0 = 1_800_000_000_000L
        val plays = listOf(
            // Imported: the time from the data download.
            Play(playedAt = t0, title = "a", artists = emptyList(), source = Play.SOURCE_IMPORT, listenedMs = 30_000),
            // Live and measured.
            Play(playedAt = t0 + 100_000, title = "b", artists = emptyList(), durationMs = 200_000, source = Play.SOURCE_LIVE, listenedMs = 50_000),
            // Live, end not recorded: cut where the next listen begins.
            Play(playedAt = t0 + 160_000, title = "c", artists = emptyList(), durationMs = 200_000, source = Play.SOURCE_LIVE),
            // From Spotify's list, keyed by its end, which is where the previous one was cut: nothing is left for it.
            Play(playedAt = t0 + 200_000, title = "d", artists = emptyList(), durationMs = 180_000),
            // From the list, long after: the whole track.
            Play(playedAt = t0 + 10_000_000, title = "e", artists = emptyList(), durationMs = 180_000),
            // Imported before the time was kept.
            Play(playedAt = t0 + 20_000_000, title = "f", artists = emptyList(), durationMs = 180_000, source = Play.SOURCE_IMPORT),
        )
        assertEquals(listOf(30_000L, 50_000L, 40_000L, 0L, 180_000L, 0L), listenedTimes(plays))
    }

    @Test
    fun theShareOutsideTheComfortZoneIsExactAndKeptForEveryPeriod() {
        val past = listOf(mapOf("rock" to 5.0, "pop" to 1.0), mapOf("rock" to 4.0), mapOf("rock" to 3.0, "pop" to 2.0))
        // pop in 2 of 3: core; jazz never.
        assertEquals(0.25, outsideCore(mapOf("rock" to 2.0, "pop" to 1.0, "jazz" to 1.0), past)!!, 1e-9)
        assertNull(outsideCore(emptyMap(), past))
        assertNull(outsideCore(mapOf("rock" to 1.0), emptyList()))

        // 20 earlier weeks with known values; the usual is the average of the last 13, the start of the first 13.
        val earlier = (20 downTo 1).map { week.minus(it.toLong()) }.mapIndexed { i, p -> p to if (i < 7) 0.1 else 0.4 }
        val s = PeriodSummary(listens = 4, days = 7, activeDays = 1, genres = mapOf("rock" to 3.0, "jazz" to 1.0))
        val data = StatsData(
            period = week,
            current = s,
            usual = emptyList(),
            trend = listOf(week to s),
            comfort = week.comfortPeriods().map { it to PeriodSummary(listens = 1, days = 7, activeDays = 1, genres = mapOf("rock" to 1.0)) },
            comfortHistory = earlier + (week.next() to 0.9),
            firstArtists = emptyMap(),
            firstGenres = emptyMap(),
            zone = zone,
            isCurrent = false,
            elapsedBuckets = null,
        )
        val report = buildReport(data, includeNoGenre = false)
        assertEquals(0.4, report.usualOutsideCore!!, 1e-9)
        assertEquals((7 * 0.1 + 6 * 0.4) / 13, report.startOutsideCore!!, 1e-9)
        // Later periods are left out, this one comes last.
        assertEquals(21, report.comfortHistory.size)
        assertEquals(week to 0.25, report.comfortHistory.last())
    }
}
