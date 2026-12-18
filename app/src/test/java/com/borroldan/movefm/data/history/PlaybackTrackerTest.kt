package com.borroldan.movefm.data.history

import com.borroldan.movefm.data.spotify.CurrentlyPlayingResponse
import com.borroldan.movefm.data.spotify.TrackObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackTrackerTest {
    private fun playing(id: String, progress: Long, isPlaying: Boolean = true, type: String = "track") =
        CurrentlyPlayingResponse(progress, isPlaying, TrackObject(id = id, name = "Song $id", durationMs = 200_000), type)

    @Test
    fun countsAListenAfterFiveSecondsOfPlayback() {
        val tracker = PlaybackTracker()
        assertNull(tracker.observe(10_000, playing("a", 0)))
        assertNull(tracker.observe(13_000, playing("a", 3_000)))
        val play = tracker.observe(16_000, playing("a", 6_000))!!
        assertEquals("a", play.trackId)
        assertEquals(10_000L, play.playedAt) // keyed by the start of the track
        assertEquals(Play.SOURCE_LIVE, play.source)
        // Counted once only.
        assertNull(tracker.observe(21_000, playing("a", 11_000)))
    }

    @Test
    fun aTrackAlreadyPlayingWhenFirstSeenCountsAtOnce() {
        val play = PlaybackTracker().observe(100_000, playing("a", 40_000))
        assertEquals(60_000L, play?.playedAt)
    }

    @Test
    fun pausedTimeAndSeekingForwardDoNotCount() {
        val tracker = PlaybackTracker()
        assertNull(tracker.observe(0, playing("a", 0)))
        assertNull(tracker.observe(5_000, playing("a", 2_000, isPlaying = false)))
        assertNull(tracker.observe(65_000, playing("a", 2_000, isPlaying = false)))
        // Jumped 100 s ahead in 5 s: only the elapsed time (plus slack) is counted.
        assertNull(tracker.observe(65_100, playing("a", 2_000)))
        assertNull(tracker.observe(65_200, playing("a", 102_000)))
        assertTrue(tracker.observe(70_200, playing("a", 107_000)) != null)
    }

    @Test
    fun skippedTracksAreNotCounted() {
        val tracker = PlaybackTracker()
        assertNull(tracker.observe(0, playing("a", 0)))
        assertNull(tracker.observe(3_000, playing("b", 0)))
        assertNull(tracker.observe(6_000, playing("c", 0)))
        assertEquals("c", tracker.observe(12_000, playing("c", 6_000))?.trackId)
    }

    @Test
    fun aRepeatedTrackCountsAgain() {
        val tracker = PlaybackTracker()
        tracker.observe(0, playing("a", 0))
        assertTrue(tracker.observe(10_000, playing("a", 10_000)) != null)
        assertNull(tracker.observe(200_000, playing("a", 1_000))) // started again
        assertEquals(199_000L, tracker.observe(206_000, playing("a", 7_000))?.playedAt)
    }

    @Test
    fun podcastsAndEmptyPlayerAreIgnored() {
        val tracker = PlaybackTracker()
        assertNull(tracker.observe(0, null))
        assertNull(tracker.observe(0, CurrentlyPlayingResponse(60_000, true, null, "episode")))
        assertNull(tracker.observe(0, playing("ad", 60_000, type = "ad")))
    }

    @Test
    fun liveAndListedRecordsOfOneListenMatch() {
        val live = Play(playedAt = 1_000_000, title = "x", artists = emptyList(), trackId = "a", durationMs = 200_000, source = Play.SOURCE_LIVE)
        // Spotify lists it at its end, about one track length later.
        assertTrue(isSameListen(live, live.copy(playedAt = 1_200_500, source = Play.SOURCE_SPOTIFY_API)))
        assertFalse(isSameListen(live, live.copy(playedAt = 1_600_000, source = Play.SOURCE_SPOTIFY_API)))
        assertFalse(isSameListen(live, live.copy(playedAt = 1_200_500, trackId = "b")))
        // Two devices tracking the same listen.
        assertTrue(isSameLiveListen(live, live.copy(playedAt = 1_004_000)))
        assertFalse(isSameLiveListen(live, live.copy(playedAt = 1_300_000)))
    }

    @Test
    fun aFinishedListenReportsHowLongItReallyPlayed() {
        val tracker = PlaybackTracker()
        tracker.observe(0, playing("a", 0))
        assertTrue(tracker.observe(30_000, playing("a", 30_000)) != null)
        assertNull(tracker.takeEnded())
        // Skipped about 50 s in: "b" began 2 s before this poll, so "a" played on for 18 s after the last one.
        tracker.observe(50_000, playing("b", 2_000))
        assertEquals(0L to 48_000L, tracker.takeEnded())
        assertNull(tracker.takeEnded())
        // A skipped track that was never counted reports nothing.
        tracker.observe(52_000, playing("c", 0))
        assertNull(tracker.takeEnded())
        // Stopping counts as an end too, but not beyond the end of the track.
        tracker.observe(60_000, playing("c", 8_000))
        tracker.observe(400_000, null)
        assertEquals(52_000L to 200_000L, tracker.takeEnded())
    }
}
