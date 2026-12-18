package com.borroldan.movefm.data.history

import java.io.InputStream
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeToSequence
import kotlinx.serialization.json.longOrNull

/**
 * Reads the streaming history files of Spotify's personal data download. Both variants are
 * supported: the "Extended streaming history" (whole account lifetime) and the streaming history
 * in "Account data" (last year only). In both, the time is the end of the stream, in UTC.
 */
class StreamingHistoryParser(private val minPlayedMs: Long = MIN_PLAYED_MS) {

    data class Result(val plays: List<Play>, val skipped: Int)

    /**
     * The files only give the time to the second (extended) or minute (account data), so two plays
     * can share it, and the time is the database key. Later ones are moved by a millisecond each.
     * Shared across the files of one import; the same files in the same order give the same keys,
     * so importing them again overwrites instead of duplicating.
     */
    private val usedTimes = HashSet<Long>()

    /**
     * Streams the file instead of loading it whole: an extended history file can hold
     * thousands of entries. Plays at or after [before] are skipped, because the regular sync
     * already covers that period.
     */
    @OptIn(ExperimentalSerializationApi::class)
    fun parse(input: InputStream, before: Long? = null): Result {
        val plays = mutableListOf<Play>()
        var skipped = 0
        Json.decodeToSequence<JsonElement>(input, DecodeSequenceMode.ARRAY_WRAPPED).forEach { element ->
            val play = (element as? JsonObject)?.let(::toPlay)
            if (play == null || (before != null && play.playedAt >= before)) skipped++ else plays += play
        }
        return Result(plays, skipped)
    }

    private fun toPlay(entry: JsonObject): Play? {
        // Extended history keys first, then the shorter account data keys.
        val title = entry.text("master_metadata_track_name") ?: entry.text("trackName") ?: return null
        val artist = entry.text("master_metadata_album_artist_name") ?: entry.text("artistName")
        val msPlayed = entry.long("ms_played") ?: entry.long("msPlayed") ?: return null
        if (msPlayed < minPlayedMs) return null
        var playedAt = entry.text("ts")?.let(::parseInstant) ?: entry.text("endTime")?.let(::parseEndTime) ?: return null
        while (!usedTimes.add(playedAt)) playedAt++
        return Play(
            playedAt = playedAt,
            title = title,
            artists = listOfNotNull(artist?.let { ArtistRef(null, it) }),
            trackId = entry.text("spotify_track_uri")?.removePrefix("spotify:track:"),
            album = entry.text("master_metadata_album_album_name"),
            source = Play.SOURCE_IMPORT,
            listenedMs = msPlayed,
        )
    }

    private fun JsonObject.text(key: String): String? =
        (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }

    private fun JsonObject.long(key: String): Long? = (get(key) as? JsonPrimitive)?.longOrNull

    private fun parseInstant(text: String) = runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()

    private fun parseEndTime(text: String) = runCatching {
        LocalDateTime.parse(text, END_TIME_FORMAT).toInstant(ZoneOffset.UTC).toEpochMilli()
    }.getOrNull()

    companion object {
        /** Imported streams shorter than this are skips rather than listens. */
        const val MIN_PLAYED_MS = 30_000L
        private val END_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

        /** Music history files; video and podcast-only files are ignored. */
        fun isHistoryFile(name: String): Boolean {
            val file = name.substringAfterLast('/')
            return file.endsWith(".json") && !file.contains("Video") && !file.contains("podcast", ignoreCase = true) &&
                (file.startsWith("Streaming_History_Audio") || file.startsWith("StreamingHistory_music") ||
                    file.startsWith("StreamingHistory") || file.startsWith("endsong"))
        }
    }
}
