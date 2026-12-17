package com.borroldan.movefm.data.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingHistoryParserTest {
    private val parser = StreamingHistoryParser()

    private fun parse(json: String, before: Long? = null) = parser.parse(json.byteInputStream(), before)

    @Test
    fun readsExtendedHistory() {
        val result = parse(
            """
            [
              {"ts": "2023-05-01T18:30:00Z", "ms_played": 200000, "master_metadata_track_name": "Song A",
               "master_metadata_album_artist_name": "Artist A", "master_metadata_album_album_name": "Album A",
               "spotify_track_uri": "spotify:track:abc123", "skipped": false},
              {"ts": "2023-05-01T18:31:00Z", "ms_played": 4000, "master_metadata_track_name": "Skipped song",
               "master_metadata_album_artist_name": "Artist B", "spotify_track_uri": "spotify:track:def"},
              {"ts": "2023-05-01T19:00:00Z", "ms_played": 900000, "master_metadata_track_name": null,
               "episode_name": "A podcast", "spotify_episode_uri": "spotify:episode:x"}
            ]
            """.trimIndent(),
        )

        assertEquals(1, result.plays.size)
        assertEquals(2, result.skipped)
        val play = result.plays.single()
        assertEquals(1682965800000L, play.playedAt)
        assertEquals("Song A", play.title)
        assertEquals(listOf(ArtistRef(null, "Artist A")), play.artists)
        assertEquals("Album A", play.album)
        assertEquals("abc123", play.trackId)
        assertEquals(Play.SOURCE_IMPORT, play.source)
        assertNull(play.imageUrl)
    }

    @Test
    fun readsAccountDataHistory() {
        val result = parse(
            """[{"endTime": "2024-01-02 08:05", "artistName": "Artist C", "trackName": "Song C", "msPlayed": 30000}]""",
        )

        val play = result.plays.single()
        assertEquals(1704182700000L, play.playedAt)
        assertEquals("Song C", play.title)
        assertEquals(listOf(ArtistRef(null, "Artist C")), play.artists)
        assertNull(play.trackId)
    }

    @Test
    fun skipsPlaysTheSyncAlreadyCovers() {
        val json = """
            [{"endTime": "2024-01-02 08:05", "artistName": "A", "trackName": "Old", "msPlayed": 60000},
             {"endTime": "2024-01-02 09:00", "artistName": "A", "trackName": "New", "msPlayed": 60000}]
        """.trimIndent()

        val result = parse(json, before = 1704185000000L)

        assertEquals(listOf("Old"), result.plays.map { it.title })
        assertEquals(1, result.skipped)
    }

    @Test
    fun playsEndingInTheSameMinuteKeepDistinctKeys() {
        val json = """
            [{"endTime" : "2021-04-10 10:10", "artistName" : "A", "trackName" : "First", "msPlayed" : 40000},
             {"endTime" : "2021-04-10 10:10", "artistName" : "B", "trackName" : "Second", "msPlayed" : 45000}]
        """.trimIndent()

        val first = StreamingHistoryParser().parse(json.byteInputStream()).plays
        assertEquals(listOf(1618049400000L, 1618049400001L), first.map { it.playedAt })
        // Importing the same file again gives the same keys, so nothing is duplicated.
        assertEquals(first.map { it.key }, StreamingHistoryParser().parse(json.byteInputStream()).plays.map { it.key })
    }

    @Test
    fun ignoresMalformedEntries() {
        val result = parse("""[{"trackName": "No time", "msPlayed": 60000}, 42, {"endTime": "yesterday", "trackName": "X", "msPlayed": 60000}]""")
        assertTrue(result.plays.isEmpty())
        assertEquals(3, result.skipped)
    }

    @Test
    fun recognisesHistoryFiles() {
        assertTrue(StreamingHistoryParser.isHistoryFile("Spotify Extended Streaming History/Streaming_History_Audio_2019-2021_0.json"))
        assertTrue(StreamingHistoryParser.isHistoryFile("MyData/StreamingHistory_music_0.json"))
        assertTrue(StreamingHistoryParser.isHistoryFile("MyData/StreamingHistory0.json"))
        assertFalse(StreamingHistoryParser.isHistoryFile("Spotify Extended Streaming History/Streaming_History_Video_2020.json"))
        assertFalse(StreamingHistoryParser.isHistoryFile("MyData/StreamingHistory_podcast_0.json"))
        assertFalse(StreamingHistoryParser.isHistoryFile("MyData/Playlist1.json"))
        assertFalse(StreamingHistoryParser.isHistoryFile("ReadMeFirst_ExtendedStreamingHistory.pdf"))
    }
}
