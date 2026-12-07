package com.buffomusic.core.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "recent_songs")
data class RecentSongEntity(
    @PrimaryKey val mediaId: String,
    val title: String,
    val subtitle: String?,
    val artworkUri: String?,
    val playedAt: Long,
)

@Entity(tableName = "favorite_songs")
data class FavoriteSongEntity(
    @PrimaryKey val mediaId: String,
    val title: String,
    val subtitle: String?,
    val artworkUri: String?,
    val addedAt: Long,
)

/** A locally created playlist. Jellyfin playlists stay in the source and are merged in browse. */
@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * A track stored in a local playlist. Full metadata is kept (not just the media id) so
 * the playlist can be exported/imported as JSON and still display without a network call.
 */
@Entity(tableName = "playlist_songs")
data class PlaylistSongEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val playlistId: String,
    val position: Int,
    val mediaId: String,
    val title: String,
    val subtitle: String?,
    val artworkUri: String?,
    val durationMs: Long,
)

data class PlaylistSummary(
    val id: String,
    val name: String,
    val updatedAt: Long,
    @ColumnInfo(name = "songCount") val songCount: Int,
)

@Dao
interface RecentSongDao {
    @Query("SELECT * FROM recent_songs ORDER BY playedAt DESC LIMIT 50")
    fun observeRecent(): Flow<List<RecentSongEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(song: RecentSongEntity)

    @Query("DELETE FROM recent_songs WHERE mediaId NOT IN (SELECT mediaId FROM recent_songs ORDER BY playedAt DESC LIMIT 50)")
    suspend fun trim()
}

@Dao
interface FavoriteSongDao {
    @Query("SELECT * FROM favorite_songs ORDER BY addedAt DESC")
    fun observeFavorites(): Flow<List<FavoriteSongEntity>>

    @Query("SELECT COUNT(*) > 0 FROM favorite_songs WHERE mediaId = :id")
    suspend fun exists(id: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(song: FavoriteSongEntity)

    @Query("DELETE FROM favorite_songs WHERE mediaId = :id")
    suspend fun delete(id: String)
}

@Dao
interface PlaylistDao {
    @Query(
        """
        SELECT p.id AS id, p.name AS name, p.updatedAt AS updatedAt,
               (SELECT COUNT(*) FROM playlist_songs s WHERE s.playlistId = p.id) AS songCount
        FROM playlists p ORDER BY p.updatedAt DESC
        """,
    )
    fun observePlaylists(): Flow<List<PlaylistSummary>>

    @Query("SELECT * FROM playlist_songs WHERE playlistId = :playlistId ORDER BY position ASC")
    fun observeSongs(playlistId: String): Flow<List<PlaylistSongEntity>>

    @Query("SELECT * FROM playlist_songs WHERE playlistId = :playlistId ORDER BY position ASC")
    suspend fun songs(playlistId: String): List<PlaylistSongEntity>

    @Query("SELECT * FROM playlist_songs WHERE mediaId = :mediaId")
    suspend fun findByMediaId(mediaId: String): PlaylistSongEntity?

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun findPlaylistById(id: String): PlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(playlist: PlaylistEntity)

    @Query("UPDATE playlists SET name = :name, updatedAt = :updatedAt WHERE id = :id")
    suspend fun rename(id: String, name: String, updatedAt: Long)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylist(id: String)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :id")
    suspend fun clearSongs(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSongs(songs: List<PlaylistSongEntity>)

    @Transaction
    suspend fun replaceSongs(playlistId: String, songs: List<PlaylistSongEntity>) {
        clearSongs(playlistId)
        if (songs.isNotEmpty()) insertSongs(songs)
    }
}

@Database(
    entities = [RecentSongEntity::class, FavoriteSongEntity::class, PlaylistEntity::class, PlaylistSongEntity::class],
    version = 5,
    exportSchema = false,
)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun recentSongs(): RecentSongDao
    abstract fun favoriteSongs(): FavoriteSongDao
    abstract fun playlists(): PlaylistDao

    companion object {
        /**
         * Migrations for every future schema change.
         *
         * Changing a column, index or table means bumping [LibraryDatabase]'s `version`
         * and appending the matching `Migration` here. DataModule only allows destructive
         * recreation from versions 1-4 (schemas that predate this rule), so forgetting a
         * migration can never silently delete favorites, recents or playlists again.
         */
        val MIGRATIONS: Array<Migration> = emptyArray()
    }
}