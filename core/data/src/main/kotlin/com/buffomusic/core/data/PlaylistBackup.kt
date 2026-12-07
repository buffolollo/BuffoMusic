package com.buffomusic.core.data

import kotlinx.serialization.Serializable

/** Versioned, human-readable backup format used by export / import. */
@Serializable
data class PlaylistBackup(
    val version: Int = 1,
    val playlists: List<BackupPlaylist> = emptyList(),
)

@Serializable
data class BackupPlaylist(
    val id: String,
    val name: String,
    val songs: List<BackupSong> = emptyList(),
)

@Serializable
data class BackupSong(
    val mediaId: String,
    val title: String,
    val subtitle: String? = null,
    val artworkUri: String? = null,
    val durationMs: Long = 0L,
)
