package com.borroldan.movefm.di

import com.borroldan.movefm.data.spotify.SpotifyAccountsApi
import com.borroldan.movefm.data.spotify.SpotifyJson
import com.borroldan.movefm.data.spotify.SpotifyWebApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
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

    private fun retrofit(client: OkHttpClient, baseUrl: String) = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(SpotifyJson.asConverterFactory("application/json".toMediaType()))
        .build()
}
