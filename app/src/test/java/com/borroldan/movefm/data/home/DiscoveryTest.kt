package com.borroldan.movefm.data.home

import com.borroldan.movefm.data.history.ArtistRef
import com.borroldan.movefm.data.history.Play
import com.borroldan.movefm.data.stats.PeriodKind
import com.borroldan.movefm.data.stats.PeriodSummary
import com.borroldan.movefm.data.stats.Ranked
import com.borroldan.movefm.data.stats.StatsPeriod
import java.io.File
import java.time.LocalDate
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryTest {
    private val day = LocalDate.of(2026, 12, 18)

    /** rock is broad (passing it costs 1.0); death metal is reached only through a connector Wikidata knows. */
    private val small = GenreGraph.parse(
        """{"v":3,"nodes":[["rock",100,10,"Q11399"],["grunge",50,2,"Q11365","seattle sound"],["shoegaze",40,2,"Q272167"],
        ["dream pop",30,2,"Q592330"],["death metal",60,2,"Q483251"],["connector",-1,2,""],["zeuhl",5,2,"Q196999"]],
        "edges":[[0,1,10],[0,2,10],[2,3,10],[0,5,10],[5,4,10],[2,6,10]]}""",
    )

    @Test
    fun stepsSettleWhereSeventyPercentAreLiked() {
        assertEquals(7.0 / 3.0, STEP_DOWN / STEP_UP, 1e-9)
        // Expected change per pick at the target share is zero.
        assertEquals(0.0, TARGET_LIKED * STEP_UP - (1 - TARGET_LIKED) * STEP_DOWN, 1e-9)
    }

    @Test
    fun likeRaisesDislikeLowersNeutralKeepsWithinBounds() {
        assertEquals(2.3, step(2.0, Feedback.LIKE), 1e-9)
        assertEquals(1.3, step(2.0, Feedback.DISLIKE), 1e-9)
        assertEquals(2.0, step(2.0, Feedback.NEUTRAL), 1e-9)
        assertEquals(2.0, step(2.0, null), 1e-9)
        assertEquals(MIN_LEVEL, step(1.2, Feedback.DISLIKE), 1e-9)
        assertEquals(MAX_LEVEL, step(5.9, Feedback.LIKE), 1e-9)
    }

    @Test
    fun levelReplaysFeedbackAndCountsListeningAsLiking() {
        val history = listOf(
            PickOutcome(day.minusDays(3), Feedback.LIKE, 0),
            // No feedback, but listened three times: counts as liked.
            PickOutcome(day.minusDays(2), null, IMPLICIT_LISTENS),
            // Explicit feedback wins over listening.
            PickOutcome(day.minusDays(1), Feedback.DISLIKE, 10),
        )
        // Until the first dislike the steps are doubled; the dislike that ends this is doubled too.
        assertEquals(BASELINE_LEVEL + FAST_START_FACTOR * (2 * STEP_UP - STEP_DOWN), stretchLevel(history, day, null), 1e-9)
        // A single listen says nothing.
        assertEquals(BASELINE_LEVEL, stretchLevel(listOf(PickOutcome(day.minusDays(1), null, 1)), day, null), 1e-9)
        // Today's own pick is not counted for today's level.
        assertEquals(BASELINE_LEVEL, stretchLevel(listOf(PickOutcome(day, Feedback.LIKE, 0)), day, null), 1e-9)
    }

    @Test
    fun fastStartEndsWithTheFirstDislike() {
        val history = listOf(
            PickOutcome(day.minusDays(4), Feedback.LIKE, 0),
            PickOutcome(day.minusDays(3), Feedback.NEUTRAL, 0),
            PickOutcome(day.minusDays(2), Feedback.DISLIKE, 0),
            PickOutcome(day.minusDays(1), Feedback.LIKE, 0),
        )
        val expected = 3.0 + FAST_START_FACTOR * STEP_UP - FAST_START_FACTOR * STEP_DOWN + STEP_UP
        assertEquals(expected, stretchLevel(history, day, null, start = 3.0), 1e-9)
        // After weeks away without exploring, the level returns towards the user's own start.
        val away = day.minusDays(1).plusDays(GRACE_DAYS + 7)
        assertEquals(3.0 + (expected - 3.0) / 2, stretchLevel(history, away, false, start = 3.0), 1e-9)
    }

    @Test
    fun theStartLevelComesFromTheUsersOwnListening() {
        val distance = mapOf("rock" to 0.0, "grunge" to 1.2, "funk" to 3.0, "jazz" to 4.5, "zeuhl" to 9.0)
        val of = { genre: String -> distance[genre] }
        // Too little listening (a new user): the baseline.
        assertEquals(BASELINE_LEVEL, personalStart(mapOf("rock" to 50.0, "funk" to 10.0), of), 1e-9)
        // The weighted median distance of the listening outside the usual genres.
        assertEquals(3.0, personalStart(mapOf("rock" to 200.0, "grunge" to 20.0, "funk" to 25.0, "jazz" to 10.0, "unknown" to 99.0), of), 1e-9)
        // Kept between the limits.
        assertEquals(PERSONAL_START_MAX, personalStart(mapOf("rock" to 100.0, "zeuhl" to 40.0), of), 1e-9)
        // Hardly anything outside the usual genres: close to home.
        assertEquals(PERSONAL_START_MIN, personalStart(mapOf("rock" to 300.0, "grunge" to 5.0), of), 1e-9)
    }

    @Test
    fun levelReturnsTowardsBaselineAfterWeeksAwayWithoutExploring() {
        // A first dislike takes the level to the minimum and ends the fast start; then ten likes.
        val high = listOf(PickOutcome(day.minusDays(61), Feedback.DISLIKE, 0)) + List(10) { PickOutcome(day.minusDays(60L - it), Feedback.LIKE, 0) }
        val before = MIN_LEVEL + 10 * STEP_UP
        val lastDay = day.minusDays(51)
        // Within the grace period nothing changes.
        assertEquals(before, stretchLevel(high, lastDay.plusDays(GRACE_DAYS), false), 1e-9)
        // One half-life after the grace period, half of the distance from the baseline is left.
        assertEquals(BASELINE_LEVEL + (before - BASELINE_LEVEL) / 2, stretchLevel(high, lastDay.plusDays(GRACE_DAYS + 7), false), 1e-9)
        // Unknown listening counts as not exploring.
        assertEquals(BASELINE_LEVEL + (before - BASELINE_LEVEL) / 2, stretchLevel(high, lastDay.plusDays(GRACE_DAYS + 7), null), 1e-9)
        // Exploring on their own keeps the level.
        assertEquals(before, stretchLevel(high, lastDay.plusDays(GRACE_DAYS + 7), true), 1e-9)
        assertEquals(true, exploredDuring(listOf(0.4, 0.3), listOf(0.3)))
        assertEquals(false, exploredDuring(listOf(0.1), listOf(0.3)))
        assertNull(exploredDuring(emptyList(), listOf(0.3)))
    }

    @Test
    fun distancesFollowTheShortestPathAndChargeForPassingGenres() {
        val grunge = small.find("grunge")!!
        val d = small.distances(listOf(grunge))
        // grunge -> rock: half of grunge's passing cost (it is a source) + 1.0.
        assertEquals(1.1, d[small.find("rock")!!], 1e-9)
        // ... -> shoegaze: passing rock costs 1.0.
        assertEquals(3.1, d[small.find("shoegaze")!!], 1e-9)
        assertEquals(listOf("grunge", "rock", "shoegaze", "dream pop"), d.path(small.find("dream pop")!!).map { small.names[it] })
        // From rock itself, its broad reach costs only half.
        assertEquals(1.5, small.distances(listOf(small.find("rock")!!))[small.find("shoegaze")!!], 1e-9)
    }

    @Test
    fun namesAreMatchedLooselyAndFallBackToShorterOnes() {
        assertEquals("rock and roll", GenreGraph.norm(" Rock & Roll "))
        assertEquals("hip hop", GenreGraph.norm("Hip-Hop"))
        assertEquals("rock", GenreGraph.norm("rock music"))
        assertEquals(small.find("grunge"), small.find("Seattle Sound"))
        assertEquals(listOf("Q11365"), small.items[small.find("grunge")!!])
        assertTrue(small.items[small.find("connector")!!].isEmpty())
        assertEquals(small.find("dream pop"), small.find("Japanese dream pop"))
        assertNull(small.find("polka"))
    }

    @Test
    fun candidatesAreNearTheLevelAndLeaveOutKnownAndThinGenres() {
        val d = small.distances(listOf(small.find("grunge")!!))
        val shoegaze = small.find("shoegaze")!!
        val dreamPop = small.find("dream pop")!!
        val found = genreCandidates(small, d, 3.2, excluded = setOf(small.find("rock")!!))
        // Nearest to the level first; the source, the connector (-1) and zeuhl (5 artists) never.
        assertEquals(shoegaze, found.first())
        assertTrue(dreamPop in found)
        assertFalse(small.find("grunge") in found)
        assertFalse(small.find("connector") in found)
        assertFalse(small.find("zeuhl") in found)
        assertFalse(shoegaze in genreCandidates(small, d, 3.2, excluded = setOf(shoegaze)))
    }

    @Test
    fun genreChoiceStaysAmongCandidates() {
        val candidates = listOf(small.find("shoegaze")!!, small.find("dream pop")!!)
        repeat(20) { assertTrue(chooseGenre(small, candidates, Random(it)) in candidates) }
        assertNull(chooseGenre(small, emptyList(), Random(1)))
    }

    @Test
    fun artistsComeFromTheMiddleOfTheListAndAreUnheard() {
        val artists = (1..10).map { ArtistCandidate("id$it", "Artist $it", listeners = 1000L * it) }
        val band = middleBand(artists, heard = { it == "Artist 5" })
        // Sorted by listeners, the middle 30-70% are artists 7, 6, 5, 4; 5 was heard.
        assertEquals(listOf("Artist 7", "Artist 6", "Artist 4"), band.map { it.name })
        // If every middle artist was heard, the band widens.
        assertTrue(middleBand(artists, heard = { it in setOf("Artist 4", "Artist 5", "Artist 6", "Artist 7") }).isNotEmpty())
    }

    @Test
    fun listeningToAPickIsCounted() {
        val artistId = "A".repeat(22)
        val pick = DailyPick(
            day = LocalDate.of(2026, 12, 19),
            status = PickStatus.READY,
            createdAt = 1_000L,
            genre = "christian rock",
            artist = Suggestion("We As Human", url = "https://open.spotify.com/artist/$artistId"),
            albums = listOf(Suggestion("Ten", "Pearl Jam"), Suggestion("Untitled", "The Benjamin Gate"), Suggestion("Other", "Someone")),
            artistKeys = listOf("we as human", "pearl jam", "the benjamin gate", "someone"),
        )
        fun play(at: Long, artist: String, id: String? = null, album: String? = null, genres: List<String>? = null) =
            Play(playedAt = at, title = "song", artists = listOf(ArtistRef(id, artist)), album = album, genres = genres)
        val plays = listOf(
            play(500, "We As Human", artistId), // before the pick
            play(1_500, "We as Human", artistId, genres = listOf("Christian Rock")),
            play(1_600, "We As Human", "B".repeat(22)), // another artist with the same name
            play(1_700, "Pearl Jam", album = "Ten (Remastered)", genres = listOf("grunge")),
            play(1_800, "Someone Else", album = "Untitled"), // same title, other artist
            play(9_000, "We As Human", artistId), // after the next pick
        )
        val (listened, listens) = listenedTo(pick, plays, until = 5_000) { GenreGraph.norm(it) == "christian rock" }
        assertEquals(PickListened(genre = 1, artist = 1, albums = listOf(1, 0, 0)), listened)
        // Plays by any suggested artist, by name: they decide the implicit like.
        assertEquals(3, listens)
        assertTrue(listened.any)
    }

    @Test
    fun albumsComeFromDifferentArtists() {
        val shown = listOf(Suggestion("Needin' U II", "David Morales", url = "https://open.spotify.com/album/a"))
        assertFalse(isNewAlbum(shown, Suggestion("Needin' U II", "David Morales", url = "https://open.spotify.com/album/a")))
        assertFalse(isNewAlbum(shown, Suggestion("Another album", "david morales", url = "https://open.spotify.com/album/b")))
        assertTrue(isNewAlbum(shown, Suggestion("Prom King", "Skylar Spence", url = "https://open.spotify.com/album/c")))
    }

    @Test
    fun suggestedTargetsAreALittleAboveTheAverage() {
        assertEquals(3.0, suggestedTarget(GoalType.NEW_GENRES, 2.3), 1e-9)
        assertEquals(12.0, suggestedTarget(GoalType.NEW_ARTISTS, 10.0), 1e-9)
        assertEquals(5.5, suggestedTarget(GoalType.VARIETY, 4.4), 1e-9)
        assertEquals(30.0, suggestedTarget(GoalType.OUTSIDE_COMFORT, 21.0), 1e-9)
        assertEquals(90.0, suggestedTarget(GoalType.OUTSIDE_COMFORT, 85.0), 1e-9)
        // At least one step, and a default without history.
        assertEquals(1.0, suggestedTarget(GoalType.NEW_GENRES, 0.0), 1e-9)
        assertEquals(2.0, suggestedTarget(GoalType.NEW_GENRES, null), 1e-9)
    }

    @Test
    fun progressShowsChosenGoalsOnly() {
        val values = WeekValues(newGenres = 3.0, newArtists = 4.0, variety = 5.2, outsideComfort = null, picksTried = 2.0)
        val result = progress(WeekGoals(mapOf(GoalType.NEW_GENRES to 3.0, GoalType.NEW_ARTISTS to 8.0, GoalType.OUTSIDE_COMFORT to 20.0)), values)
        assertEquals(listOf(GoalType.NEW_GENRES, GoalType.NEW_ARTISTS, GoalType.OUTSIDE_COMFORT), result.map { it.type })
        assertEquals(listOf(true, false, false), result.map { it.done })
        assertEquals(0.5f, result[1].fraction, 1e-6f)
    }

    @Test
    fun picksTriedAreAveragedOverEarlierWeeks() {
        val monday = LocalDate.of(2026, 12, 14)
        fun pick(d: LocalDate, feedback: Feedback? = null, listens: Int = 0) = DailyPick(d, PickStatus.READY, 0L, feedback = feedback, listens = listens)
        val picks = listOf(
            pick(monday.minusDays(7), Feedback.LIKE), pick(monday.minusDays(6), listens = 2), pick(monday.minusDays(5)),
            pick(monday.minusDays(14)),
            pick(monday, Feedback.DISLIKE),
        )
        // Two earlier weeks: 2 tried and 0 tried; this week's pick is not counted.
        assertEquals(1.0, picksTriedPerWeek(picks, monday)!!, 1e-9)
        assertNull(picksTriedPerWeek(listOf(pick(monday)), monday))
    }

    @Test
    fun coreGenresAreThoseInAtLeastHalfOfThePeriods() {
        val past = listOf(mapOf("rock" to 5.0, "pop" to 1.0), mapOf("rock" to 2.0), mapOf("jazz" to 1.0), emptyMap())
        assertEquals(setOf("rock"), coreGenres(past))
        assertTrue(coreGenres(emptyList()).isEmpty())
    }

    @Test
    fun forgottenArtistWasListenedToALotButNotRecently() {
        val march = StatsPeriod.containing(PeriodKind.MONTH, LocalDate.of(2026, 3, 1))
        val april = march.next()
        val months = listOf(
            march to PeriodSummary(
                artists = mapOf("old" to Ranked(10, "Old Band", id = "spotifyid"), "recent" to Ranked(40, "Recent"), "few" to Ranked(3, "Few")),
                albums = mapOf("old|first" to Ranked(8, "First", "Old Band", "cover1"), "old|second" to Ranked(2, "Second", "Old Band")),
            ),
            april to PeriodSummary(artists = mapOf("old" to Ranked(6, "Old Band"))),
        )
        val found = forgottenArtist(months, recentArtists = setOf("recent"), random = Random(1))
        assertNotNull(found)
        assertEquals("Old Band", found!!.name)
        assertEquals(16, found.listens)
        assertEquals("2026-04", found.lastMonth)
        assertEquals("First", found.album)
        assertEquals("spotifyid", found.artistId)
        assertNull(forgottenArtist(months, recentArtists = setOf("recent", "old"), random = Random(1)))
    }

    @Test
    fun spellingsOfAGenreGetOneName() {
        val graph = GenreGraph.parse(File("src/main/assets/genre_graph.json").readText())
        for (spelling in listOf("Drum & Bass", "drum n bass", "DnB", "Drum'n'Bass")) assertEquals("drum and bass", graph.canonical(spelling))
        assertEquals("hip hop", graph.canonical("Hip-Hop"))
        assertEquals("r&b", graph.canonical("rhythm & blues"))
        // A name the map does not know stays as it is.
        assertEquals("no such genre here", graph.canonical("no such genre here"))
    }

    @Test
    fun theBundledGenreMapIsConnectedAndSensible() {
        val graph = GenreGraph.parse(File("src/main/assets/genre_graph.json").readText())
        val rock = graph.find("rock")!!
        val fromRock = graph.distances(listOf(rock))
        val recommendable = (0 until graph.size).filter { graph.artistCounts[it] >= MIN_GENRE_ARTISTS }
        assertTrue(recommendable.size > 500)
        // Almost every recommendable genre can be reached.
        assertTrue(recommendable.count { fromRock[it].isFinite() } > 0.95 * recommendable.size)
        val shoegaze = graph.distances(listOf(graph.find("shoegaze")!!))
        assertTrue(shoegaze[graph.find("dream pop")!!] < shoegaze[graph.find("death metal")!!])
        val techno = graph.distances(listOf(graph.find("techno")!!))
        assertTrue(techno[graph.find("house")!!] < techno[graph.find("bluegrass")!!])
        // Discogs style names are found too.
        assertNotNull(graph.find("Drum n Bass"))
        assertEquals(-1, graph.artistCounts[graph.find("comedy")!!])
    }

    @Test
    fun explorerBandsMatchTheDailyPicksZone() {
        val level = 2.5
        // The zone is the daily pick's first band: within 0.5 of the level, edges included.
        assertEquals(Ring.ZONE, ring(2.0, level))
        assertEquals(Ring.ZONE, ring(3.0, level))
        assertEquals(Ring.CLOSER, ring(1.99, level))
        assertEquals(Ring.CLOSER, ring(1.0, level))
        assertEquals(Ring.CLOSEST, ring(0.99, level))
        assertEquals(Ring.FURTHER, ring(3.01, level))
        assertEquals(Ring.FURTHER, ring(4.0, level))
        assertEquals(Ring.FAR, ring(4.01, level))
        assertEquals(Ring.FAR, ring(5.5, level))
        assertNull(ring(5.51, level))
    }

    @Test
    fun explorerListsRecommendableGenresNearestFirst() {
        val grunge = small.find("grunge")!!
        val shoegaze = small.find("shoegaze")!!
        val d = small.distances(listOf(grunge))
        val found = explorable(small, d, 3.0, excluded = setOf(grunge, shoegaze))
        assertTrue(found.zipWithNext().all { (a, b) -> d[a] < d[b] || (d[a] == d[b] && small.artistCounts[a] >= small.artistCounts[b]) })
        assertTrue(small.find("rock") in found)
        // Excluded (known or disliked), only connecting (-1) and too few artists (zeuhl): never.
        assertFalse(shoegaze in found)
        assertFalse(grunge in found)
        assertFalse(small.find("connector") in found)
        assertFalse(small.find("zeuhl") in found)
        assertTrue(found.all { ring(d[it], 3.0) != null })
    }

    @Test
    fun swappedAwayAndDislikedGenresAreNotOfferedAgain() {
        val history = listOf(
            DailyPick(day.minusDays(40), PickStatus.READY, 0L, genre = "zeuhl", feedback = Feedback.DISLIKE),
            DailyPick(day.minusDays(35), PickStatus.READY, 0L, genre = "grunge", feedback = Feedback.LIKE),
            DailyPick(day.minusDays(3), PickStatus.READY, 0L, genre = "shoegaze", swappedFrom = "dream pop"),
        )
        assertEquals(listOf("zeuhl", "shoegaze", "dream pop"), shownGenres(history, day, 30))
    }

    @Test
    fun aPickCanBeSwappedOnceAndOnlyBeforeRating() {
        val pick = DailyPick(day, PickStatus.READY, 0L, genre = "shoegaze", level = 2.0)
        assertTrue(pick.canSwap())
        assertFalse(pick.copy(feedback = Feedback.NEUTRAL).canSwap())
        assertFalse(pick.copy(swappedFrom = "dream pop").canSwap())
        assertFalse(pick.copy(status = PickStatus.NO_GENRES).canSwap())
    }

    @Test
    fun aSwapCanBeUndoneBeforeRatingAndNotSwappedAgain() {
        val first = DailyPick(day, PickStatus.READY, 0L, genre = "shoegaze", level = 2.0)
        val swapped = DailyPick(day, PickStatus.READY, 1L, genre = "dub", level = 2.0, swappedFrom = "shoegaze", previous = first)
        assertTrue(swapped.canRevert())
        assertFalse(swapped.copy(feedback = Feedback.LIKE).canRevert())
        assertFalse(first.canRevert())
        val back = first.copy(revertedFrom = "dub")
        assertFalse(back.canSwap())
        assertFalse(back.canRevert())
        // Both genres were offered, so neither comes back soon.
        assertEquals(listOf("shoegaze", "dub"), shownGenres(listOf(back), day.plusDays(1), 30))
    }

    @Test
    fun listeningToTheGenreOrExploringIsHalfALikeAndNotListeningNothing() {
        val start = 3.0
        fun after(outcome: PickOutcome) = stretchLevel(listOf(outcome), day.plusDays(1), null, start)
        val quiet = PickOutcome(day, null, listens = 0)
        assertEquals(start, after(quiet), 1e-9)
        assertEquals(start, after(quiet.copy(genreListens = GENRE_LISTENS - 1)), 1e-9)
        // Doubled like every step before the first dislike.
        assertEquals(start + STEP_UP * SMALL_LIKE * FAST_START_FACTOR, after(quiet.copy(genreListens = GENRE_LISTENS)), 1e-9)
        assertEquals(start + STEP_UP * SMALL_LIKE * FAST_START_FACTOR, after(quiet.copy(ownExploring = OWN_EXPLORING_LISTENS)), 1e-9)
        // Listening to the artists stays a full like, and a rating always wins.
        assertEquals(start + STEP_UP * FAST_START_FACTOR, after(quiet.copy(listens = IMPLICIT_LISTENS, genreListens = 9)), 1e-9)
        assertEquals(start - STEP_DOWN * FAST_START_FACTOR, after(quiet.copy(feedback = Feedback.DISLIKE, genreListens = 9)), 1e-9)
        assertEquals(start, after(quiet.copy(feedback = Feedback.NEUTRAL, ownExploring = 9)), 1e-9)
    }

    @Test
    fun exploringOnOnesOwnCountsNewGenresAtTheLevelOrBeyond() {
        val dayMs = 24 * 60 * 60 * 1000L
        val now = 100 * dayMs
        val firstHeard = mapOf("zeuhl" to now - 2 * dayMs, "krautrock" to now - 40 * dayMs, "polka" to now - dayMs)
        val distance = mapOf("zeuhl" to 3.0, "krautrock" to 3.5, "polka" to 1.0)
        fun play(at: Long, genre: String) = Play(playedAt = at, title = "song", artists = listOf(ArtistRef(null, "x")), genres = listOf(genre))
        val plays = listOf(
            play(now, "zeuhl"), // new and far: counts
            play(now + 1, "zeuhl"),
            play(now + 2, "krautrock"), // far but long known
            play(now + 3, "polka"), // new but too close
            play(now + 4, "unmapped"), // not on the map
            play(now - 10 * dayMs, "zeuhl"), // before the pick
        )
        assertEquals(2, ownExploring(plays, now, now + dayMs, level = 2.5, firstHeard::get, distance::get))
        assertEquals(0, ownExploring(plays, now, now + dayMs, level = 4.0, firstHeard::get, distance::get))
    }

    @Test
    fun whenNearlyEverythingWasHeardTheLeastPlayedGenresFillUp() {
        val grunge = small.find("grunge")!!
        val shoegaze = small.find("shoegaze")!!
        val dreamPop = small.find("dream pop")!!
        val d = small.distances(listOf(grunge))
        val level = d[shoegaze]
        val plays = mapOf(small.find("rock")!! to 9.0, shoegaze to 2.0, dreamPop to 4.0, small.find("death metal")!! to 1.0)
        val filled = withLeastPlayed(small, d, level, emptyList(), setOf(grunge)) { plays[it] ?: 0.0 }
        assertTrue(shoegaze in filled)
        assertEquals(filled.sortedBy { plays[it] }, filled)
        assertFalse(grunge in filled)
        assertFalse(small.find("connector") in filled)
        assertFalse(small.find("zeuhl") in filled)
        // Unheard genres stay first, and are not added twice.
        val withUnheard = withLeastPlayed(small, d, level, listOf(dreamPop), setOf(grunge)) { plays[it] ?: 0.0 }
        assertEquals(dreamPop, withUnheard.first())
        assertEquals(1, withUnheard.count { it == dreamPop })
        // Enough unheard genres: nothing known is offered.
        val enough = List(ENOUGH_GENRES) { it }
        assertEquals(enough, withLeastPlayed(small, d, level, enough, emptySet()) { 0.0 })
    }

    @Test
    fun explorerBandsAreToppedUpWithLeastPlayedGenres() {
        val grunge = small.find("grunge")!!
        val rock = small.find("rock")!!
        val d = small.distances(listOf(grunge))
        val all = explorable(small, d, 3.0, setOf(grunge))
        val (shown, familiar) = withLeastPlayedPerBand(d, 3.0, unheard = listOf(rock).filter { it in all }, familiar = all - rock) { 1.0 }
        // Every band has fewer than EXPLORE_MIN here, so every genre is shown, and only the known ones are marked.
        assertEquals(all.toSet(), shown.toSet())
        assertEquals((all - rock).toSet(), familiar)
        assertFalse(rock in familiar)
    }

    @Test
    fun theGenreCountsAsListenedFromFiveSongs() {
        assertFalse(PickListened(genre = GENRE_LISTENS - 1).genreDone)
        assertFalse(PickListened(genre = GENRE_LISTENS - 1).any)
        assertTrue(PickListened(genre = GENRE_LISTENS).any)
    }
}
