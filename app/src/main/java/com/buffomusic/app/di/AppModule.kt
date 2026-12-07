package com.buffomusic.app.di

import com.buffomusic.core.domain.CredentialStore
import com.buffomusic.core.domain.DefaultMusicSourceRegistry
import com.buffomusic.core.domain.MusicSourceRegistry
import com.buffomusic.core.domain.SearchArtistResolver
import com.buffomusic.sources.jellyfin.JellyfinProvider
import com.buffomusic.sources.youtube.StreamResolver
import com.buffomusic.sources.youtube.YouTubeApiClient
import com.buffomusic.sources.youtube.YouTubeApiStreamResolver
import com.buffomusic.sources.youtube.YouTubeProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideJellyfinProvider(store: CredentialStore): JellyfinProvider = JellyfinProvider(store)

    @Provides
    @Singleton
    fun provideYouTubeApiClient(store: CredentialStore): YouTubeApiClient = YouTubeApiClient(store)

    @Provides
    @Singleton
    fun provideStreamResolver(client: YouTubeApiClient): StreamResolver =
        YouTubeApiStreamResolver(client)

    @Provides
    @Singleton
    fun provideYouTubeProvider(resolver: StreamResolver): YouTubeProvider = YouTubeProvider(resolver)

    @Provides
    @Singleton
    fun provideSearchArtistResolver(youtube: YouTubeProvider): SearchArtistResolver = youtube

    @Provides
    @Singleton
    fun provideRegistry(
        jellyfin: JellyfinProvider,
        youtube: YouTubeProvider,
    ): MusicSourceRegistry = DefaultMusicSourceRegistry(listOf(jellyfin, youtube))
}
