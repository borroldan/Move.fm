package com.borroldan.movefm.data.history

import com.borroldan.movefm.data.spotify.CurrentlyPlayingResponse

/** How long a track has to play before live tracking counts it as a listen. */
const val LIVE_THRESHOLD_MS = 5_000L

/** Progress this close to the start, after being further on, means the track started again. */
private const val RESTART_MS = 3_000L

/** Allowed difference between the progress gained and the time passed, for network delays. */
private const val CLOCK_SLACK_MS = 2_000L

/**
 * Turns successive "currently playing" snapshots into listens. A listen is counted once the
 * track has actually played for [thresholdMs]; seeking forward does not count as listening.
 * The listen is keyed by the time the track started.
 */
class PlaybackTracker(private val thresholdMs: Long = LIVE_THRESHOLD_MS) {
    private var trackId: String? = null
    private var startedAt = 0L
    private var listenedMs = 0L
    private var lastProgress = 0L
    private var lastSeenAt = 0L
    private var recorded = false

    /** Returns the listen to save when this snapshot completes one, otherwise null. */
    fun observe(nowMs: Long, snapshot: CurrentlyPlayingResponse?): Play? {
        val track = snapshot?.item
        val id = track?.id
        if (track == null || id == null || snapshot.type != null && snapshot.type != "track") {
            trackId = null
            return null
        }
        val progress = snapshot.progressMs ?: 0L
        val restarted = progress < RESTART_MS && lastProgress >= RESTART_MS
        if (id != trackId || restarted) {
            trackId = id
            startedAt = nowMs - progress
            recorded = false
            // Already playing when first seen: the progress so far counts as listened.
            listenedMs = if (snapshot.isPlaying) progress else 0L
        } else if (snapshot.isPlaying) {
            val gained = progress - lastProgress
            listenedMs += gained.coerceIn(0L, nowMs - lastSeenAt + CLOCK_SLACK_MS)
        }
        lastProgress = progress
        lastSeenAt = nowMs
        if (recorded || listenedMs < thresholdMs) return null
        recorded = true
        return track.toPlay(startedAt, Play.SOURCE_LIVE)
    }
}
