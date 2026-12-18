package com.borroldan.movefm.data.history

import com.borroldan.movefm.data.spotify.ImageObject
import com.borroldan.movefm.data.spotify.RecentlyPlayedResponse
import com.borroldan.movefm.data.spotify.TrackObject
import java.time.Instant

data class ArtistRef(val id: String?, val name: String)

/** One listen. Stored under its play time, so writing the same listen twice changes nothing. */
data class Play(
    val playedAt: Long,
    val title: String,
    val artists: List<ArtistRef>,
    val trackId: String? = null,
    val album: String? = null,
    /** Small cover for lists. */
    val imageUrl: String? = null,
    val durationMs: Long? = null,
    val source: String = SOURCE_SPOTIFY_API,
    /** Largest cover, for the details view; missing on listens saved before it was added. */
    val coverUrl: String? = null,
    /** Null until genres were looked up; empty if none were found. Written by GenreTagger only. */
    val genres: List<String>? = null,
    /**
     * The album's release date as Spotify gives it: "1997", "1997-05" or "1997-05-21". Missing on
     * imported listens and on listens saved before it was added (those get it when opened).
     */
    val releaseDate: String? = null,
    /**
     * The year the song first came out (see originalYear in GenreRules): 0 if unknown, null until
     * looked up. Written by GenreTagger only.
     */
    val originalYear: Int? = null,
    /**
     * How long the track really played: measured by live tracking (written when the track ends) or
     * taken from the data download on import. Null for listens known only from Spotify's list.
     */
    val listenedMs: Long? = null,
) {
    /**
     * Epoch milliseconds as text. The database orders keys as strings; all play times since 2001
     * have 13 digits, so string order equals time order.
     */
    val key: String get() = keyOf(playedAt)

    fun toDatabaseValue(): Map<String, Any?> = mapOf(
        "playedAt" to playedAt,
        "title" to title,
        "artists" to artists.map { mapOf("id" to it.id, "name" to it.name) },
        "trackId" to trackId,
        "album" to album,
        "imageUrl" to imageUrl,
        "durationMs" to durationMs,
        "source" to source,
        "coverUrl" to coverUrl,
        "releaseDate" to releaseDate,
        "listenedMs" to listenedMs,
    )

    companion object {
        /** Database key of a play: its time in milliseconds; 13 digits, so text order is time order. */
        fun keyOf(playedAt: Long): String = playedAt.toString()

        const val SOURCE_SPOTIFY_API = "spotify"
        const val SOURCE_IMPORT = "import"
        const val SOURCE_LIVE = "live"
    }
}

/** Podcast episodes and items without a track are left out. */
fun RecentlyPlayedResponse.toPlays(): List<Play> = items.mapNotNull { item ->
    val track = item.track ?: return@mapNotNull null
    val playedAt = runCatching { Instant.parse(item.playedAt).toEpochMilli() }.getOrNull() ?: return@mapNotNull null
    track.toPlay(playedAt, Play.SOURCE_SPOTIFY_API)
}

fun TrackObject.toPlay(playedAt: Long, source: String) = Play(
    playedAt = playedAt,
    title = name,
    artists = artists.map { ArtistRef(it.id, it.name) },
    trackId = id,
    album = album?.name,
    imageUrl = album?.images?.let(::thumbnail),
    durationMs = durationMs,
    source = source,
    coverUrl = album?.images?.maxByOrNull { it.width ?: 0 }?.url,
    releaseDate = album?.releaseDate?.takeIf { releaseYear(it) != null },
)

/** Tolerance when matching the same listen seen by live tracking and by Spotify's list. */
private const val MATCH_SLACK_MS = 90_000L
private const val UNKNOWN_DURATION_MS = 10 * 60_000L

/**
 * True when [live] (keyed by its start) and [listed] (Spotify's list, keyed by its end) are the
 * same listen: the same track, started within one track length before the listed time.
 */
fun isSameListen(live: Play, listed: Play): Boolean {
    if (live.trackId == null || live.trackId != listed.trackId) return false
    val length = listed.durationMs ?: live.durationMs ?: UNKNOWN_DURATION_MS
    return live.playedAt in (listed.playedAt - length - MATCH_SLACK_MS)..(listed.playedAt + MATCH_SLACK_MS)
}

/** True when two live records describe the same listen, e.g. seen by two devices. */
fun isSameLiveListen(a: Play, b: Play): Boolean =
    a.trackId != null && a.trackId == b.trackId && kotlin.math.abs(a.playedAt - b.playedAt) <= LIVE_MATCH_MS

const val LIVE_MATCH_MS = 60_000L

/** The smallest cover that is still at least 64 px wide, which is enough for a list row. */
internal fun thumbnail(images: List<ImageObject>): String? =
    images.filter { (it.width ?: 0) >= 64 }.minByOrNull { it.width ?: Int.MAX_VALUE }?.url ?: images.lastOrNull()?.url
