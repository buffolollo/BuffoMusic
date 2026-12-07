package com.buffomusic.sources.jellyfin

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test

class JellyfinAuthResponseTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun `reads token and user id from SessionInfo`() {
        val body = json.decodeFromString<JellyfinAuthResponse>(
            """{"SessionInfo":{"AccessToken":"abc","UserId":"user-1"},"ServerId":"srv"}""",
        )
        assertThat(body.token).isEqualTo("abc")
        assertThat(body.userId).isEqualTo("user-1")
    }

    @Test
    fun `falls back to top level token and user object`() {
        val body = json.decodeFromString<JellyfinAuthResponse>(
            """{"AccessToken":"xyz","Token":"xyz","User":{"Id":"user-2","Username":"test"},"ServerId":"srv"}""",
        )
        assertThat(body.token).isEqualTo("xyz")
        assertThat(body.userId).isEqualTo("user-2")
    }
}
