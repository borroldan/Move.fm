package com.borroldan.movefm.data.history

import com.borroldan.movefm.data.spotify.ImageObject
import com.borroldan.movefm.data.spotify.RecentlyPlayedResponse
import com.borroldan.movefm.data.spotify.SpotifyJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecentlyPlayedMappingTest {
    // Shaped like a real recently-played response, trimmed to the fields the app reads plus a few it ignores.
    private val json = """
        {
          "items": [
            {
              "track": {
                "id": "4uLU6hMCjMI75M1A2tKUQC",
                "name": "Song A",
                "duration_ms": 213000,
                "popularity": 50,
                "artists": [{"id": "a1", "name": "Artist One"}, {"id": "a2", "name": "Artist Two"}],
                "album": {"name": "Album A", "release_date": "1997-05", "release_date_precision": "month", "images": [
                  {"url": "https://i/640", "width": 640, "height": 640},
                  {"url": "https://i/300", "width": 300, "height": 300},
                  {"url": "https://i/64", "width": 64, "height": 64}
                ]}
              },
              "played_at": "2024-03-01T10:15:30.123Z",
              "context": null
            },
            {
              "track": {"id": null, "name": "Local file", "artists": [{"name": "Someone"}], "album": {"images": []}},
              "played_at": "2024-03-01T10:10:00Z"
            },
            {"track": null, "played_at": "2024-03-01T10:05:00Z"},
            {"track": {"id": "x", "name": "Bad time", "artists": []}, "played_at": "not a time"}
          ],
          "cursors": {"after": "1709288130123", "before": "1709287800000"},
          "limit": 50
        }
    """.trimIndent()

    @Test
    fun mapsTracksAndSkipsUnusableItems() {
        val plays = SpotifyJson.decodeFromString(RecentlyPlayedResponse.serializer(), json).toPlays()

        assertEquals(2, plays.size)
        val first = plays[0]
        assertEquals(1709288130123L, first.playedAt)
        assertEquals("1709288130123", first.key)
        assertEquals("Song A", first.title)
        assertEquals(listOf(ArtistRef("a1", "Artist One"), ArtistRef("a2", "Artist Two")), first.artists)
        assertEquals("4uLU6hMCjMI75M1A2tKUQC", first.trackId)
        assertEquals("Album A", first.album)
        assertEquals("https://i/64", first.imageUrl)
        assertEquals(213000L, first.durationMs)
        assertEquals(Play.SOURCE_SPOTIFY_API, first.source)
        assertEquals("1997-05", first.releaseDate)

        val local = plays[1]
        assertNull(local.trackId)
        assertNull(local.imageUrl)
        assertEquals(listOf(ArtistRef(null, "Someone")), local.artists)
    }

    @Test
    fun thumbnailPrefersTheSmallestUsableCover() {
        assertEquals("https://i/300", thumbnail(listOf(ImageObject("https://i/640", 640), ImageObject("https://i/300", 300))))
        // Covers without sizes: fall back to the last (smallest by Spotify's ordering).
        assertEquals("https://i/b", thumbnail(listOf(ImageObject("https://i/a"), ImageObject("https://i/b"))))
        assertNull(thumbnail(emptyList()))
    }

    @Test
    fun keysSortInTimeOrderAsText() {
        val times = listOf(1_000_000_000_000L, 1_709_288_130_123L, 9_999_999_999_999L)
        assertEquals(times.map { it.toString() }, times.map { it.toString() }.sorted())
    }
}
