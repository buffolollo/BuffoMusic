package com.buffomusic.core.domain

import com.buffomusic.core.model.MediaContent
import com.buffomusic.core.model.MediaId
import com.buffomusic.core.model.StreamInfo
import kotlinx.coroutines.flow.StateFlow

/** Authentication state of a single source. */
sealed interface AuthState {
    data object SignedOut : AuthState
    data object Authenticating : AuthState
    data object SignedIn : AuthState
    data class Error(val message: String) : AuthState
}

/** Credentials passed in from the UI. Sources never read UI or Context directly. */
sealed interface Credentials {
    data class Jellyfin(val serverUrl: String, val username: String, val password: String) : Credentials
    data class Token(val serverUrl: String, val token: String) : Credentials

    /** Address + API key of the external BuffoMusicAPI server used for YouTube. */
    data class YouTube(val serverUrl: String, val apiKey: String) : Credentials
}

/**
 * The single extension point for audio sources. Jellyfin, YouTube, local files, Subsonic,
 * etc. all implement this; the player, browse tree and Compose UI only ever see this type.
 */
interface MusicSourceProvider {
    val sourceId: String
    val displayName: String
    val authState: StateFlow<AuthState>

    suspend fun authenticate(credentials: Credentials): Result<Unit>
    suspend fun restoreSession(): Result<Unit>
    suspend fun signOut()

    /** Top-level sections this source contributes to the Android Auto root menu. */
    suspend fun rootSections(): List<MediaContent.Section>

    /**
     * True when the source is unusable until the user signs in. Search skips such
     * sources while they are signed out, so an optional service like Jellyfin never
     * hides or replaces the primary source's error.
     */
    val requiresSignIn: Boolean get() = false

    /**
     * Sources with a higher value contribute their results earlier when the app merges
     * searches from several providers. Within one source, the provider's own relevance
     * order is always preserved. YouTube is the primary source, so it ranks above the
     * optional local Jellyfin library.
     */
    val searchPriority: Int get() = 0

    suspend fun children(parentId: MediaId): Result<List<MediaContent>>
    suspend fun search(query: String): Result<List<MediaContent>>
    suspend fun song(id: MediaId): Result<MediaContent.Song>
    suspend fun resolve(songId: MediaId): Result<StreamInfo>

    /**
     * Optional: ask the source to start server-side preparation before the stream
     * request. YouTube's `/track` endpoint starts preparing audio in the background,
     * which lets the first `/stream` request begin sooner.
     */
    suspend fun preload(songId: MediaId) = Unit

    /** Human hint shown in settings, e.g. "Sign in on the phone first". */
    val setupHint: String? get() = null
}

/** Small key/value store abstraction so source modules don't depend on DataStore. */
interface CredentialStore {
    suspend fun get(key: String): String?
    suspend fun put(key: String, value: String)
    suspend fun remove(key: String)
    suspend fun removeAll(prefix: String)
}
