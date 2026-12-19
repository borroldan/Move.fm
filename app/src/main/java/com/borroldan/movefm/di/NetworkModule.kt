package com.borroldan.movefm.di

import com.borroldan.movefm.data.genre.DiscogsApi
import com.borroldan.movefm.data.genre.GenreSourcesInterceptor
import com.borroldan.movefm.data.genre.ListenBrainzApi
import com.borroldan.movefm.data.genre.MusicBrainzApi
import com.borroldan.movefm.data.genre.WikidataApi
import com.borroldan.movefm.data.genre.WikipediaApi
import com.borroldan.movefm.data.spotify.SpotifyAccountsApi
import com.borroldan.movefm.data.spotify.SpotifyJson
import com.borroldan.movefm.data.spotify.SpotifyWebApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    // No logging interceptor: requests carry access and refresh tokens.
    @Provides
    @Singleton
    fun okHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    @Provides
    @Singleton
    fun spotifyWebApi(client: OkHttpClient): SpotifyWebApi = retrofit(client, "https://api.spotify.com/").create(SpotifyWebApi::class.java)

    @Provides
    @Singleton
    fun spotifyAccountsApi(client: OkHttpClient): SpotifyAccountsApi =
        retrofit(client, "https://accounts.spotify.com/").create(SpotifyAccountsApi::class.java)

    /** MusicBrainz, ListenBrainz, Wikidata, Wikipedia and Discogs; only Discogs gets a token, added by the interceptor, never a Spotify one. */
    @Provides
    @Singleton
    @Named("genres")
    fun genreClient(client: OkHttpClient): OkHttpClient = client.newBuilder().addInterceptor(GenreSourcesInterceptor()).build()

    @Provides
    @Singleton
    fun musicBrainzApi(@Named("genres") client: OkHttpClient): MusicBrainzApi =
        retrofit(client, "https://musicbrainz.org/").create(MusicBrainzApi::class.java)

    @Provides
    @Singleton
    fun wikidataApi(@Named("genres") client: OkHttpClient): WikidataApi =
        retrofit(client, "https://query.wikidata.org/").create(WikidataApi::class.java)

    @Provides
    @Singleton
    fun wikipediaApi(@Named("genres") client: OkHttpClient): WikipediaApi =
        retrofit(client, "https://en.wikipedia.org/").create(WikipediaApi::class.java)

    @Provides
    @Singleton
    fun discogsApi(@Named("genres") client: OkHttpClient): DiscogsApi =
        retrofit(client, "https://api.discogs.com/").create(DiscogsApi::class.java)

    @Provides
    @Singleton
    fun listenBrainzApi(@Named("genres") client: OkHttpClient): ListenBrainzApi =
        retrofit(client, "https://api.listenbrainz.org/").create(ListenBrainzApi::class.java)

    private fun retrofit(client: OkHttpClient, baseUrl: String) = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(SpotifyJson.asConverterFactory("application/json".toMediaType()))
        .build()
}
