package com.buffomusic.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.buffomusic.core.domain.SavedQueue
import com.buffomusic.core.domain.SavedSong
import com.buffomusic.core.domain.SessionStore
import com.buffomusic.core.model.upgradeArtworkUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.sessionDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "buffomusic_session",
)

/**
 * Persists the last queue as JSON. This is a separate DataStore from the credentials
 * so a corrupt/cleared session can never affect the user's server settings.
 */
@Singleton
class DataStoreSessionStore @Inject constructor(
    @ApplicationContext private val context: Context,
) : SessionStore {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override suspend fun save(queue: SavedQueue?) {
        val dto = queue?.takeIf { it.songs.isNotEmpty() }?.toDto()
        context.sessionDataStore.edit { prefs ->
            if (dto == null) {
                prefs.remove(KEY)
            } else {
                prefs[KEY] = json.encodeToString(QueueDto.serializer(), dto)
            }
        }
    }

    override suspend fun load(): SavedQueue? {
        val encoded = context.sessionDataStore.data.first()[KEY] ?: return null
        return runCatching {
            json.decodeFromString(QueueDto.serializer(), encoded).toDomain()
        }.getOrNull()?.takeIf { it.songs.isNotEmpty() }
    }

    private companion object {
        val KEY = stringPreferencesKey("last_queue")
    }
}

@Serializable
private data class QueueDto(
    val songs: List<SongDto> = emptyList(),
    val startIndex: Int = 0,
    val positionMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeatMode: Int = 0,
)

@Serializable
private data class SongDto(
    val mediaId: String,
    val title: String,
    val subtitle: String? = null,
    val artworkUri: String? = null,
    val durationMs: Long = 0L,
)

private fun SavedQueue.toDto() = QueueDto(
    songs = songs.map {
        SongDto(
            mediaId = it.mediaId,
            title = it.title,
            subtitle = it.subtitle,
            artworkUri = upgradeArtworkUri(it.artworkUri),
            durationMs = it.durationMs,
        )
    },
    startIndex = startIndex,
    positionMs = positionMs,
    shuffle = shuffle,
    repeatMode = repeatMode,
)

private fun QueueDto.toDomain() = SavedQueue(
    songs = songs.map {
        SavedSong(
            mediaId = it.mediaId,
            title = it.title,
            subtitle = it.subtitle,
            artworkUri = upgradeArtworkUri(it.artworkUri),
            durationMs = it.durationMs,
        )
    },
    startIndex = startIndex,
    positionMs = positionMs,
    shuffle = shuffle,
    repeatMode = repeatMode,
)
