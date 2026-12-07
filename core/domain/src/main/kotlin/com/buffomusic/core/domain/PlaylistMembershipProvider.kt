package com.buffomusic.core.domain

import com.buffomusic.core.model.MediaId

/**
 * Optional capability for sources that can answer which of their playlists contains a
 * song. Used as a fallback when a car playback request arrives after a process restart
 * and the browse-time song → playlist mapping is no longer in memory.
 */
interface PlaylistMembershipProvider {
    suspend fun playlistForSong(songId: MediaId): Result<MediaId?>
}
