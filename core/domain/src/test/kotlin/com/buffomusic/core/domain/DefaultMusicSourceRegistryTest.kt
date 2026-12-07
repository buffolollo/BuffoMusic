package com.buffomusic.core.domain

import com.buffomusic.core.model.MediaContent
import com.buffomusic.core.model.MediaId
import com.buffomusic.core.model.StreamInfo
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.jupiter.api.Test

class DefaultMusicSourceRegistryTest {

    private fun fake(id: String) = object : MusicSourceProvider {
        override val sourceId = id
        override val displayName = id
        override val authState: StateFlow<AuthState> = MutableStateFlow(AuthState.SignedIn)
        override suspend fun authenticate(credentials: Credentials) = Result.success(Unit)
        override suspend fun restoreSession() = Result.success(Unit)
        override suspend fun signOut() = Unit
        override suspend fun rootSections() = emptyList<MediaContent.Section>()
        override suspend fun children(parentId: MediaId) = Result.success(emptyList<MediaContent>())
        override suspend fun search(query: String) = Result.success(emptyList<MediaContent>())
        override suspend fun song(id: MediaId) = Result.success(
            MediaContent.Song(id = id, title = "song"),
        )
        override suspend fun resolve(songId: MediaId) = Result.success(StreamInfo("https://example.com/a.mp3"))
    }

    @Test
    fun `routes a media id to the provider that owns it`() {
        val jellyfin = fake("jellyfin")
        val youtube = fake("youtube")
        val registry = DefaultMusicSourceRegistry(listOf(jellyfin, youtube))

        assertThat(registry.forMediaId(MediaId.of("youtube", "song", "abc"))).isSameInstanceAs(youtube)
        assertThat(registry.byId("jellyfin")).isSameInstanceAs(jellyfin)
        assertThat(registry.byId("missing")).isNull()
    }

    @Test
    fun `duplicate source ids are rejected`() {
        val result = runCatching { DefaultMusicSourceRegistry(listOf(fake("x"), fake("x"))) }
        assertThat(result.isFailure).isTrue()
    }
}
