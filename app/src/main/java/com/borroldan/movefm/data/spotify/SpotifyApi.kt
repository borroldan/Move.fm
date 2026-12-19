package com.borroldan.movefm.data.spotify

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import retrofit2.HttpException
import retrofit2.Response
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/** The part of the Spotify Web API (https://api.spotify.com/) that the app uses. */
interface SpotifyWebApi {
    /** At most the last 50 plays are available; [after] is a Unix time in milliseconds (exclusive). */
    @GET("v1/me/player/recently-played")
    suspend fun recentlyPlayed(
        @Header("Authorization") authorization: String,
        @Query("limit") limit: Int,
        @Query("after") after: Long?,
    ): RecentlyPlayedResponse

    /** 204 (no body) when nothing is playing. Needs the user-read-currently-playing scope. */
    @GET("v1/me/player/currently-playing")
    suspend fun currentlyPlaying(@Header("Authorization") authorization: String): Response<CurrentlyPlayingResponse>

    /** One track; used for its ISRC, which the genre lookup needs. */
    @GET("v1/tracks/{id}")
    suspend fun track(@Header("Authorization") authorization: String, @Path("id") id: String): TrackObject

    /** One artist; used for the artist's picture on the statistics page. */
    @GET("v1/artists/{id}")
    suspend fun artist(@Header("Authorization") authorization: String, @Path("id") id: String): FullArtistObject

    /** Search; [type] is "artist", "album" or "playlist". At most 10 results per type. */
    @GET("v1/search")
    suspend fun search(
        @Header("Authorization") authorization: String,
        @Query("q") query: String,
        @Query("type") type: String,
        @Query("limit") limit: Int = 10,
    ): SearchResponse
}

@Serializable
data class SearchResponse(
    val artists: Page<FullArtistObject>? = null,
    val albums: Page<SimpleAlbumObject>? = null,
    /** Spotify may send null in place of a playlist it does not show. */
    val playlists: Page<PlaylistObject?>? = null,
)

@Serializable
data class Page<T>(val items: List<T> = emptyList())

@Serializable
data class SimpleAlbumObject(
    val id: String,
    val name: String,
    val artists: List<ArtistObject> = emptyList(),
    val images: List<ImageObject>? = null,
    @SerialName("album_type") val albumType: String? = null,
)

@Serializable
data class PlaylistObject(
    val id: String,
    val name: String,
    val owner: PlaylistOwner? = null,
    val images: List<ImageObject>? = null,
)

@Serializable
data class PlaylistOwner(val id: String? = null, @SerialName("display_name") val displayName: String? = null)

/** The Spotify Accounts service (https://accounts.spotify.com/). */
interface SpotifyAccountsApi {
    /** PKCE clients refresh with their client ID only, there is no client secret. */
    @FormUrlEncoded
    @POST("api/token")
    suspend fun refreshToken(
        @Field("grant_type") grantType: String,
        @Field("refresh_token") refreshToken: String,
        @Field("client_id") clientId: String,
    ): TokenResponse
}

@Serializable
data class TokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("expires_in") val expiresIn: Long,
    /** Only present when Spotify rotates the refresh token; the old one then stops working. */
    @SerialName("refresh_token") val refreshToken: String? = null,
)

@Serializable
data class RecentlyPlayedResponse(val items: List<PlayHistoryItem> = emptyList())

@Serializable
data class CurrentlyPlayingResponse(
    @SerialName("progress_ms") val progressMs: Long? = null,
    @SerialName("is_playing") val isPlaying: Boolean = false,
    /** Null for podcasts and ads, which are not tracked. */
    val item: TrackObject? = null,
    @SerialName("currently_playing_type") val type: String? = null,
)

@Serializable
data class PlayHistoryItem(
    val track: TrackObject? = null,
    @SerialName("played_at") val playedAt: String,
)

@Serializable
data class TrackObject(
    /** Null for local files. */
    val id: String? = null,
    val name: String,
    @SerialName("duration_ms") val durationMs: Long? = null,
    val artists: List<ArtistObject> = emptyList(),
    val album: AlbumObject? = null,
    /** Spotify marks this field deprecated, so it may disappear. */
    @SerialName("external_ids") val externalIds: ExternalIds? = null,
)

@Serializable
data class ExternalIds(val isrc: String? = null)

@Serializable
data class ArtistObject(val id: String? = null, val name: String)

@Serializable
data class FullArtistObject(val id: String? = null, val name: String? = null, val images: List<ImageObject> = emptyList())

@Serializable
data class AlbumObject(
    val name: String? = null,
    val images: List<ImageObject> = emptyList(),
    /** "1997", "1997-05" or "1997-05-21", depending on how precisely Spotify knows it. */
    @SerialName("release_date") val releaseDate: String? = null,
)

@Serializable
data class ImageObject(val url: String, val width: Int? = null, val height: Int? = null)

val SpotifyJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
}

/** The OAuth error code of a failed Accounts request, e.g. "invalid_grant", or null if there is none. */
fun HttpException.oauthError(): String? = runCatching {
    val body = response()?.errorBody()?.string() ?: return null
    SpotifyJson.parseToJsonElement(body).jsonObject["error"]?.jsonPrimitive?.content
}.getOrNull()
