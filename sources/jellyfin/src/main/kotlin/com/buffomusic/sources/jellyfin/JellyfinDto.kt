package com.buffomusic.sources.jellyfin

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Jellyfin returns artists as `{ "Name": ..., "Id": ... }` pairs. */
@Serializable
data class JellyfinNameIdPairDto(
    @SerialName("Name") val name: String? = null,
    @SerialName("Id") val id: String? = null,
)

@Serializable
data class JellyfinItemDto(
    @SerialName("Id") val id: String = "",
    @SerialName("Name") val name: String = "",
    @SerialName("Type") val type: String = "",
    @SerialName("CollectionType") val collectionType: String? = null,
    @SerialName("MediaType") val mediaType: String? = null,
    @SerialName("Artists") val artists: List<String>? = null,
    @SerialName("AlbumArtists") val albumArtists: List<JellyfinNameIdPairDto>? = null,
    @SerialName("ArtistItems") val artistItems: List<JellyfinNameIdPairDto>? = null,
    @SerialName("AlbumArtist") val albumArtist: String? = null,
    @SerialName("Album") val album: String? = null,
    @SerialName("AlbumId") val albumId: String? = null,
    @SerialName("AlbumPrimaryImageTag") val albumPrimaryImageTag: String? = null,
    @SerialName("RunTimeTicks") val runTimeTicks: Long? = null,
    @SerialName("IndexNumber") val indexNumber: Int? = null,
    @SerialName("ParentIndexNumber") val parentIndexNumber: Int? = null,
    @SerialName("ProductionYear") val productionYear: Int? = null,
    @SerialName("ChildCount") val childCount: Int? = null,
    @SerialName("Genres") val genres: List<String>? = null,
    @SerialName("ImageTags") val imageTags: Map<String, String?>? = null,
    @SerialName("IsFolder") val isFolder: Boolean? = null,
)

@Serializable
data class JellyfinItemsResponse(
    @SerialName("Items") val items: List<JellyfinItemDto> = emptyList(),
    @SerialName("TotalRecordCount") val totalRecordCount: Int = 0,
)

@Serializable
data class JellyfinAuthRequest(
    @SerialName("Username") val username: String,
    // Jellyfin's AuthenticateUserByName model expects "Pw". Some forks/older
    // servers still read "Password", so send both; unknown fields are ignored.
    @SerialName("Pw") val pw: String,
    @SerialName("Password") val password: String,
)

@Serializable
data class JellyfinAuthResponse(
    @SerialName("SessionInfo") val sessionInfo: JellyfinSessionDto? = null,
    @SerialName("AccessToken") val accessToken: String? = null,
    @SerialName("User") val user: JellyfinUserDto? = null,
) {
    val token: String
        get() = sessionInfo?.accessToken?.takeUnless { it.isBlank() } ?: accessToken.orEmpty()

    val userId: String
        get() = sessionInfo?.userId?.takeUnless { it.isBlank() } ?: user?.id.orEmpty()
}

@Serializable
data class JellyfinSessionDto(
    @SerialName("AccessToken") val accessToken: String = "",
    @SerialName("UserId") val userId: String = "",
)

@Serializable
data class JellyfinUserDto(
    @SerialName("Id") val id: String = "",
)
