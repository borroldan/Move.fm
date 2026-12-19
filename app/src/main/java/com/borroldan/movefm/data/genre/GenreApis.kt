package com.borroldan.movefm.data.genre

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/** MusicBrainz (https://musicbrainz.org/ws/2/). At most one request per second per client. */
interface MusicBrainzApi {
    @GET("ws/2/isrc/{isrc}?fmt=json")
    suspend fun recordingsByIsrc(@Path("isrc") isrc: String): MbIsrcResponse

    @GET("ws/2/recording/{id}?inc=genres&fmt=json")
    suspend fun recording(@Path("id") id: String): MbGenres

    /** Finds the MusicBrainz artist linked to a page, here the artist's Spotify page. 404 if none is linked. */
    @GET("ws/2/url?inc=artist-rels&fmt=json")
    suspend fun url(@Query("resource") resource: String): MbUrlResponse

    @GET("ws/2/artist/{id}?inc=genres&fmt=json")
    suspend fun artist(@Path("id") id: String): MbGenres
}

@Serializable
data class MbIsrcResponse(val recordings: List<MbId> = emptyList())

@Serializable
data class MbId(val id: String)

@Serializable
data class MbGenres(val genres: List<MbGenre> = emptyList())

@Serializable
data class MbGenre(val name: String, val count: Int = 0)

@Serializable
data class MbUrlResponse(val relations: List<MbRelation> = emptyList())

@Serializable
data class MbRelation(val artist: MbId? = null)

/**
 * ListenBrainz (https://api.listenbrainz.org/), the open listening statistics of the MetaBrainz
 * Foundation; it uses MusicBrainz IDs. No key is needed, at most about one request per second.
 */
interface ListenBrainzApi {
    /** How many listens and listeners each artist has; unknown artists have null counts. */
    @POST("1/popularity/artist")
    suspend fun artistPopularity(@Body body: LbArtistIds): List<LbArtistPopularity>
}

@Serializable
data class LbArtistIds(@SerialName("artist_mbids") val artistMbids: List<String>)

@Serializable
data class LbArtistPopularity(
    @SerialName("artist_mbid") val mbid: String,
    @SerialName("total_user_count") val listeners: Long? = null,
)

/** Wikipedia's page summaries (https://en.wikipedia.org/api/rest_v1/): the article's first paragraph. */
interface WikipediaApi {
    @GET("api/rest_v1/page/summary/{title}")
    suspend fun summary(@Path("title") title: String): WikiSummary
}

/** [type] is "standard" for an ordinary article (not a disambiguation page). */
@Serializable
data class WikiSummary(
    val type: String? = null,
    val extract: String? = null,
    @SerialName("content_urls") val urls: WikiUrls? = null,
)

@Serializable
data class WikiUrls(val mobile: WikiPage? = null)

@Serializable
data class WikiPage(val page: String? = null)

/** The Wikidata query service (https://query.wikidata.org/). */
interface WikidataApi {
    @GET("sparql?format=json")
    suspend fun query(@Query("query") sparql: String): SparqlResponse
}

@Serializable
data class SparqlResponse(val results: SparqlResults = SparqlResults())

@Serializable
data class SparqlResults(val bindings: List<Map<String, SparqlValue>> = emptyList())

@Serializable
data class SparqlValue(val value: String)

/**
 * The Discogs database search (https://api.discogs.com/). Needs a personal access token, which
 * [GenreSourcesInterceptor] adds. Releases carry broad genres ("Rock") and finer styles ("Grunge").
 */
interface DiscogsApi {
    @GET("database/search?type=release")
    suspend fun search(
        @Query("artist") artist: String,
        @Query("track") track: String?,
        @Query("per_page") perPage: Int,
    ): DiscogsSearch

    /** Masters group every edition of a release (reissues, remasters) under its first year. */
    @GET("database/search?type=master")
    suspend fun searchMasters(
        @Query("artist") artist: String,
        @Query("track") track: String,
        @Query("per_page") perPage: Int,
    ): DiscogsMasters
}

@Serializable
data class DiscogsSearch(val results: List<DiscogsRelease> = emptyList())

@Serializable
data class DiscogsRelease(val genre: List<String> = emptyList(), val style: List<String> = emptyList())

@Serializable
data class DiscogsMasters(val results: List<DiscogsMaster> = emptyList())

/**
 * [year] is usually text ("1994"), so it is read as a plain JSON value and converted by
 * [earliestOfficialYear]. [format] marks bootlegs as "Unofficial Release".
 */
@Serializable
data class DiscogsMaster(val year: JsonPrimitive? = null, val format: List<String> = emptyList())
