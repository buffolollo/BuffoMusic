package com.buffomusic.core.data

import com.buffomusic.core.domain.MusicSourceProvider
import com.buffomusic.core.domain.MusicSourceRegistry
import com.buffomusic.core.model.MediaContent
import com.buffomusic.core.model.MediaId
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class DefaultMusicRepositorySearchCacheTest {

    @Test
    fun `repeated and differently-cased queries share one provider search`() = runTest {
        val song = MediaContent.Song(
            id = MediaId.of("youtube", "song", "abc12345678"),
            title = "Track",
        )
        val provider = mockk<MusicSourceProvider> {
            every { sourceId } returns "youtube"
            coEvery { search(any()) } returns Result.success(listOf(song))
        }
        val registry = mockk<MusicSourceRegistry> {
            every { all() } returns listOf(provider)
        }
        val repository = DefaultMusicRepository(registry, mockk())

        val first = repository.search("  Lofi Beats  ").getOrThrow()
        val second = repository.search("lofi beats").getOrThrow()
        val third = repository.search("LOFI BEATS").getOrThrow()

        assertThat(first).containsExactly(song)
        assertThat(second).isEqualTo(first)
        assertThat(third).isEqualTo(first)
        coVerify(exactly = 1) { provider.search(any()) }
    }
}
