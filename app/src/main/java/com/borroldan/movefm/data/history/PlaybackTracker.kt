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
    private var wasPlaying = false
    private var lengthMs: Long? = null
    private var ended: Pair<Long, Long>? = null

    /** Returns the listen to save when this snapshot completes one, otherwise null. */
    fun observe(nowMs: Long, snapshot: CurrentlyPlayingResponse?): Play? {
        val track = snapshot?.item
        val id = track?.id
        if (track == null || id == null || snapshot.type != null && snapshot.type != "track") {
            endListen(nowMs)
            trackId = null
            return null
        }
        val progress = snapshot.progressMs ?: 0L
        val restarted = progress < RESTART_MS && lastProgress >= RESTART_MS
        if (id != trackId || restarted) {
            // The next track began [progress] ago; until then the previous one may have played on.
            endListen(nowMs - progress)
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
        wasPlaying = snapshot.isPlaying
        lengthMs = track.durationMs
        if (recorded || listenedMs < thresholdMs) return null
        recorded = true
        return track.toPlay(startedAt, Play.SOURCE_LIVE)
    }

    /**
     * The listen that ended at the last [observe] (another track started, or nothing plays any
     * more), as its start time and the time it really played; null if none did. Read once.
     */
    fun takeEnded(): Pair<Long, Long>? = ended.also { ended = null }

    /** Ends the current listen at [endedBy] at the latest, counting the time since the last snapshot. */
    private fun endListen(endedBy: Long) {
        if (trackId != null && recorded) {
            val left = lengthMs?.let { (it - lastProgress).coerceAtLeast(0L) } ?: 0L
            val tail = if (wasPlaying) (endedBy - lastSeenAt).coerceIn(0L, left) else 0L
            ended = startedAt to listenedMs + tail
        }
        recorded = false
    }
}
