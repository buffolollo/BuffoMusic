package com.buffomusic.core.domain

import com.buffomusic.core.model.MediaId
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class MediaIdTest {

    @Test
    fun `media id round trips source type and item`() {
        val id = MediaId.of("jellyfin", "album", "abc-123")
        assertThat(id.raw).isEqualTo("jellyfin|album|abc-123")
        assertThat(id.sourceId).isEqualTo("jellyfin")
        assertThat(id.type).isEqualTo("album")
        assertThat(id.itemId).isEqualTo("abc-123")
    }

    @Test
    fun `section ids use the section type`() {
        val id = MediaId.section("youtube", "home")
        assertThat(id.type).isEqualTo("section")
        assertThat(id.itemId).isEqualTo("home")
    }
}
