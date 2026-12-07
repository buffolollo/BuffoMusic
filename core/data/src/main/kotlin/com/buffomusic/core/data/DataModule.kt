package com.buffomusic.core.data

import android.content.Context
import androidx.room.Room
import com.buffomusic.core.domain.CredentialStore
import com.buffomusic.core.domain.MusicRepository
import com.buffomusic.core.domain.SessionStore
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {

    @Binds
    abstract fun bindCredentialStore(impl: DataStoreCredentialStore): CredentialStore

    @Binds
    abstract fun bindMusicRepository(impl: DefaultMusicRepository): MusicRepository

    @Binds
    abstract fun bindSessionStore(impl: DataStoreSessionStore): SessionStore

    companion object {
        @Provides
        @Singleton
        fun provideDatabase(@ApplicationContext context: Context): LibraryDatabase =
            Room.databaseBuilder(context, LibraryDatabase::class.java, "buffomusic-library.db")
                .addMigrations(*LibraryDatabase.MIGRATIONS)
                // Only the legacy schemas shipped before migrations existed may be
                // recreated. From version 5 on, every schema change ships an explicit
                // Migration, so favorites/recents/playlists are never wiped again; a
                // missing migration fails instead of silently deleting user data.
                .fallbackToDestructiveMigrationFrom(dropAllTables = true, 1, 2, 3, 4)
                .build()
    }
}
