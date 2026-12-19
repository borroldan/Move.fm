package com.borroldan.movefm.data.genre

import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GenreRulesTest {
    @Test
    fun musicBrainzGenresAreRankedByVotes() {
        val genres = listOf(MbGenre("rock", 19), MbGenre("Alternative Rock", 43), MbGenre("art rock", 30))
        assertEquals(listOf("alternative rock", "art rock", "rock"), rankByVotes(genres))
    }

    @Test
    fun atMostFiveGenresWithoutDuplicates() {
        val names = listOf("Grunge", "grunge", "rock music", "rock", "a", "b", "c", "d")
        assertEquals(listOf("grunge", "rock", "a", "b", "c"), cleanGenres(names))
    }

    @Test
    fun discogsSongGenresPreferStylesOverBroadGenres() {
        val releases = listOf(
            DiscogsRelease(),
            DiscogsRelease(genre = listOf("Rock"), style = listOf("Grunge", "Alternative Rock")),
            DiscogsRelease(genre = listOf("Pop")),
        )
        assertEquals(listOf("grunge", "alternative rock"), discogsSongGenres(releases))
        assertEquals(listOf("pop"), discogsSongGenres(listOf(DiscogsRelease(genre = listOf("Pop")))))
    }

    @Test
    fun discogsArtistGenresAreTheMostFrequentStyles() {
        val releases = listOf(
            DiscogsRelease(style = listOf("Grunge", "Alternative Rock")),
            DiscogsRelease(style = listOf("Alternative Rock")),
            DiscogsRelease(style = listOf("Alternative Rock", "Alternative Rock")),
        )
        assertEquals(listOf("alternative rock", "grunge"), discogsArtistGenres(releases))
    }

    @Test
    fun genreNamesBecomeSafeDatabaseKeysAndBack() {
        assertEquals("st%2E louis blues%2F100%25", genreKey("st. louis blues/100%"))
        assertEquals("drum and bass", genreKey("drum and bass"))
        listOf("st. louis blues/100%", "r&b", "a[b]#\$").forEach { assertEquals(it, genreFromKey(genreKey(it))) }
    }

    @Test
    fun listensAreCountedPerUtcMonth() {
        // 2026-12-31 23:30 UTC belongs to December even where it is already January.
        val lateDecember = 1798759800000L
        assertEquals("2026-12", monthOf(lateDecember))
        val changes = countChanges(listOf(lateDecember to listOf("rock", "grunge"), lateDecember to listOf("rock")), sign = 1)
        assertEquals(mapOf("genreCounts/2026-12/rock" to 2L, "genreCounts/2026-12/grunge" to 1L), changes)
        assertEquals(mapOf("genreCounts/2026-12/rock" to -1L), countChanges(listOf(lateDecember to listOf("rock", "rock")), sign = -1))
    }

    @Test
    fun listensWithoutGenresWaitLongerEachTimeThenGiveUp() {
        val day = 24 * 60 * 60 * 1000L
        assertEquals(listOf(30 * day, 60 * day, 120 * day, 240 * day), (1..4).map { nextGenreRetry(0, it) })
        assertEquals(null, nextGenreRetry(0, 5))
        assertEquals("2026-12-31", dayOf(1798759800000L))
    }

    @Test
    fun theEarliestPlausibleDiscogsYearIsUsed() {
        assertEquals(1994, earliestYear(listOf("1996", "1994", null, "0", "unknown", " 2005 ", "2031"), latest = 2027))
        assertEquals(null, earliestYear(listOf(null, "0"), latest = 2027))
    }

    @Test
    fun bootlegsDoNotCountAsReleases() {
        val masters = listOf(
            DiscogsMaster(JsonPrimitive("1988"), listOf("Vinyl", "LP", "Unofficial Release")),
            DiscogsMaster(JsonPrimitive("1991"), listOf("CD", "Album")),
            DiscogsMaster(JsonPrimitive(1992), listOf("CD", "Compilation")),
        )
        assertEquals(1991, earliestOfficialYear(masters, latest = 2027))
    }

    @Test
    fun theOriginalYearIsTheEarlierOfDiscogsAndTheAlbum() {
        assertEquals(1994, originalYear(1994, "2026-09-03"))
        assertEquals(2013, originalYear(2015, "2013"))
        assertEquals(2013, originalYear(0, "2013-01-01"))
        assertEquals(2005, originalYear(2005, null))
        assertEquals(0, originalYear(0, null))
    }

    @Test
    fun songsWithoutSpotifyIdGetAStableKey() {
        assertEquals("4Z8W4fKeB5YxbusRsdQVPb", trackKey("4Z8W4fKeB5YxbusRsdQVPb", "Radiohead", "Creep"))
        val key = trackKey(null, "Radiohead", "Creep")
        assertTrue(key.matches(Regex("n[0-9a-f]{40}")))
        assertEquals(key, trackKey(null, "RADIOHEAD", "creep"))
    }

    @Test
    fun versionSuffixesAreRemovedFromTitles() {
        assertEquals("Zombie", baseTitle("Zombie - Remastered 2020"))
        assertEquals("Ode To My Family", baseTitle("Ode To My Family - Remastered 2020"))
        assertEquals("Creep", baseTitle("Creep - Acoustic Version"))
        assertEquals("Anti-Hero", baseTitle("Anti-Hero"))
        assertEquals("Love - Me", baseTitle("Love - Me"))
    }

    @Test
    fun onlySpotifyIdsAreAccepted() {
        assertTrue(isSpotifyId("4Z8W4fKeB5YxbusRsdQVPb"))
        assertFalse(isSpotifyId("4Z8W4fKeB5YxbusRsdQVP\" }"))
        assertFalse(isSpotifyId(null))
    }

    @Test
    fun everySourceIsAsked() = runBlocking {
        val calls = mutableListOf<Int>()
        val answers = askAll(
            listOf(
                "a" to { calls += 1; null },
                "b" to { calls += 2; emptyList() },
                "c" to { calls += 3; listOf("rock") },
                "d" to { calls += 4; listOf("pop") },
            ),
        )
        assertEquals(listOf(SourceAnswer("c", listOf("rock")), SourceAnswer("d", listOf("pop"))), answers.found)
        assertFalse(answers.failed)
        assertEquals(listOf(1, 2, 3, 4), calls)
    }

    @Test
    fun anUnreachableSourceIsSkippedButRemembered() = runBlocking {
        val down: suspend () -> List<String>? = { throw IOException() }
        val some = askAll(listOf("a" to down, "b" to { listOf("jazz") }))
        assertEquals(GenreResult.Found(listOf("jazz"), "b"), combine(some, null))
        assertEquals(GenreResult.Failed, combine(askAll(listOf("a" to down, "b" to { emptyList() })), null))
        assertEquals(GenreResult.Unknown, combine(askAll(listOf("a" to { null }, "b" to { emptyList() })), null))
        // The artist's sources answered, but one of the song's could not be reached: still worth a retry.
        assertEquals(GenreResult.Failed, combine(askAll(listOf("a" to down)), Answers(emptyList(), failed = false)))
    }

    @Test
    fun sourcesAreCombinedSongFirst() {
        val song = listOf(SourceAnswer("Discogs song", listOf("hard rock")))
        val artist = listOf(
            SourceAnswer("MusicBrainz artist", listOf("christian rock", "hard rock", "alternative metal")),
            SourceAnswer("Wikidata artist", listOf("christian rock")),
        )
        // hard rock: 1 + 0.5 / 2; christian rock: 0.5 + 0.5; alternative metal: 0.5 / 3.
        assertEquals(listOf("hard rock", "christian rock", "alternative metal"), mergeGenres(song, artist))
    }

    @Test
    fun spellingsOfOneGenreAreMerged() {
        val canonical = mapOf("drum & bass" to "drum and bass", "drum n bass" to "drum and bass")
        val song = listOf(SourceAnswer("a", listOf("drum & bass", "jungle")), SourceAnswer("b", listOf("drum n bass")))
        assertEquals(listOf("drum and bass", "jungle"), mergeGenres(song, emptyList()) { canonical[it] ?: it })
    }

    @Test
    fun atMostFiveGenresAreKept() {
        val song = listOf(SourceAnswer("a", listOf("a", "b", "c", "d", "e")), SourceAnswer("b", listOf("f", "g")))
        assertEquals(MAX_GENRES, mergeGenres(song, emptyList()).size)
        assertEquals(listOf("a", "f", "b", "g", "c"), mergeGenres(song, emptyList()))
    }
}
