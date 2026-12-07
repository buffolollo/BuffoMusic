package com.buffomusic.app.navigation

import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

@Serializable
data object SearchRoute

@Serializable
data class LibraryRoute(val parentId: String)

@Serializable
data object SettingsRoute

@Serializable
data object PlayerRoute

@Serializable
data class PlaylistRoute(val playlistId: String)
