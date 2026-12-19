package com.borroldan.movefm.data.genre

import android.util.Log
import com.borroldan.movefm.BuildConfig
import com.borroldan.movefm.data.history.Play
import com.borroldan.movefm.data.home.GenreGraphStore
import com.borroldan.movefm.data.spotify.SpotifyAccessTokens
import com.borroldan.movefm.data.spotify.SpotifyNotConnectedException
import com.borroldan.movefm.data.spotify.SpotifyWebApi
import java.time.Year
import java.time.ZoneOffset
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.Interceptor
import okhttp3.Response
import retrofit2.HttpException

internal const val GENRE_TAG = "MoveFmGenres"

/**
 * Asks the external sources for a song's genres: the song itself and its main artist, each in
 * MusicBrainz, Wikidata and Discogs, and combines the answers ([combine]) under the genre map's
 * spelling of each name. Storing the result is [GenreTagger]'s job; only artist answers are kept in
 * memory while the app runs.
 */
@Singleton
class GenreLookup @Inject constructor(
    private val musicBrainz: MusicBrainzApi,
    private val wikidata: WikidataApi,
    private val discogs: DiscogsApi,
    private val spotify: SpotifyWebApi,
    private val tokens: SpotifyAccessTokens,
    private val graphs: GenreGraphStore,
) {
    private val artists = ConcurrentHashMap<String, Answers>()
    private val discogsEnabled = BuildConfig.DISCOGS_TOKEN.isNotBlank()

    suspend fun lookUp(play: Play): GenreResult {
        val artist = play.artists.firstOrNull()
        val title = baseTitle(play.title)
        val song = askAll(
            listOf(
                "MusicBrainz song" to { play.trackId?.let { musicBrainzSong(it) } },
                "Wikidata song" to { play.trackId?.takeIf(::isSpotifyId)?.let { wikidataGenres("P2207", it) } },
                "Discogs song" to { artist?.takeIf { discogsEnabled }?.let { discogsSong(it.name, title) } },
            ),
            ::logFailure,
        )
        val graph = graphs.get()
        val result = combine(song, artist?.let { artistGenres(it.id, it.name) }, graph::canonical)
        Log.i(GENRE_TAG, "Genre lookup: ${(result as? GenreResult.Found)?.let { "${it.genres.size} genres from ${it.source}" } ?: result}")
        return result
    }

    /** Whether [firstYear] can answer at all: it needs the Discogs token. */
    val findsYears get() = discogsEnabled

    /**
     * The earliest year Discogs knows a release containing the song from, or null if it knows none.
     * Throws if Discogs cannot be reached.
     */
    suspend fun firstYear(play: Play): Int? {
        if (!discogsEnabled) return null
        val artist = play.artists.firstOrNull()?.name ?: return null
        val masters = unknownAsNull { discogs.searchMasters(artist, baseTitle(play.title), perPage = 50) }?.results.orEmpty()
        val latest = Year.now(ZoneOffset.UTC).value + 1
        return earliestOfficialYear(masters, latest).also { Log.i(GENRE_TAG, "Year lookup: ${if (it == null) "unknown" else "found"}") }
    }

    private suspend fun artistGenres(id: String?, name: String): Answers {
        val key = id ?: name.lowercase()
        artists[key]?.let { return it }
        val result = askAll(
            listOf(
                "MusicBrainz artist" to { id?.let { musicBrainzArtist(it) } },
                "Wikidata artist" to { id?.takeIf(::isSpotifyId)?.let { wikidataGenres("P1902", it) } },
                "Discogs artist" to { name.takeIf { discogsEnabled }?.let { discogsArtist(it) } },
            ),
            ::logFailure,
        )
        if (!result.failed) artists[key] = result
        return result
    }

    /** Spotify gives the song's ISRC, MusicBrainz the recordings with that ISRC and their genres. */
    private suspend fun musicBrainzSong(trackId: String): List<String>? {
        val isrc = try {
            spotify.track("Bearer ${tokens.accessToken()}", trackId).externalIds?.isrc
        } catch (_: SpotifyNotConnectedException) {
            null
        } ?: return null
        val recording = unknownAsNull { musicBrainz.recordingsByIsrc(isrc) }?.recordings?.firstOrNull() ?: return emptyList()
        return rankByVotes(musicBrainz.recording(recording.id).genres)
    }

    private suspend fun musicBrainzArtist(spotifyArtistId: String): List<String> {
        val links = unknownAsNull { musicBrainz.url("https://open.spotify.com/artist/$spotifyArtistId") } ?: return emptyList()
        val artist = links.relations.firstNotNullOfOrNull { it.artist } ?: return emptyList()
        return rankByVotes(musicBrainz.artist(artist.id).genres)
    }

    /** [property] is the Wikidata property holding the Spotify ID: P2207 for tracks, P1902 for artists. */
    private suspend fun wikidataGenres(property: String, spotifyId: String): List<String> {
        val sparql = """
            SELECT DISTINCT ?label WHERE {
              ?item wdt:$property "$spotifyId" ; wdt:P136 ?genre .
              ?genre rdfs:label ?label . FILTER(LANG(?label) = "en")
            }
        """.trimIndent()
        return cleanGenres(wikidata.query(sparql).results.bindings.mapNotNull { it["label"]?.value })
    }

    private suspend fun discogsSong(artist: String, title: String): List<String> =
        discogsSongGenres(unknownAsNull { discogs.search(artist, title, perPage = 5) }?.results.orEmpty())

    private suspend fun discogsArtist(artist: String): List<String> =
        discogsArtistGenres(unknownAsNull { discogs.search(artist, track = null, perPage = 10) }?.results.orEmpty())

    /**
     * "Not found" and "bad request" (for example a name the search cannot handle) mean the source
     * does not know the item. Anything else, such as a rejected token (401), is a failure, so the
     * listen is not marked as unknown and is tried again later.
     */
    private suspend fun <T> unknownAsNull(block: suspend () -> T): T? = try {
        block()
    } catch (e: HttpException) {
        if (e.code() == 404 || e.code() == 400) null else throw e
    }

    private fun logFailure(e: Throwable) = Log.w(GENRE_TAG, "A genre source could not be reached", e)
}

/**
 * Names the app to MusicBrainz, Wikidata and Discogs, as they require, adds the Discogs token, and
 * keeps MusicBrainz and Discogs at about one request per second.
 */
class GenreSourcesInterceptor : Interceptor {
    private val userAgent = buildString {
        append("MoveFm/").append(BuildConfig.VERSION_NAME)
        if (BuildConfig.MUSICBRAINZ_CONTACT.isNotBlank()) append(" ( ").append(BuildConfig.MUSICBRAINZ_CONTACT).append(" )")
    }
    private val lastRequest = HashMap<String, Long>()

    override fun intercept(chain: Interceptor.Chain): Response {
        val builder = chain.request().newBuilder().header("User-Agent", userAgent)
        val host = chain.request().url.host
        if (host == DISCOGS_HOST) builder.header("Authorization", "Discogs token=${BuildConfig.DISCOGS_TOKEN}")
        val request = builder.build()
        if (host != MUSICBRAINZ_HOST && host != DISCOGS_HOST && host != LISTENBRAINZ_HOST) return chain.proceed(request)
        waitForTurn(host, GAP_MS)
        val response = chain.proceed(request)
        if (response.code != 503 && response.code != 429) return response
        // Busy, or the client is too fast: wait and try once more.
        response.close()
        waitForTurn(host, RETRY_MS)
        return chain.proceed(request)
    }

    private fun waitForTurn(host: String, gapMs: Long) = synchronized(this) {
        val wait = (lastRequest[host] ?: 0L) + gapMs - System.currentTimeMillis()
        if (wait > 0) Thread.sleep(wait)
        lastRequest[host] = System.currentTimeMillis()
    }

    private companion object {
        const val MUSICBRAINZ_HOST = "musicbrainz.org"
        const val DISCOGS_HOST = "api.discogs.com"
        const val LISTENBRAINZ_HOST = "api.listenbrainz.org"
        const val GAP_MS = 1_100L
        const val RETRY_MS = 2_000L
    }
}
