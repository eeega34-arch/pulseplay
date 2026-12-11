package com.example.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
data object MusicRoute

@Serializable
data object VideosRoute

@Serializable
data object PlaylistsRoute

@Serializable
data class PlaylistDetailRoute(
    val playlistId: Long,
    val title: String
)

@Serializable
data object PlayerRoute

const val SMART_FAVORITES_ID = -1L
const val SMART_RECENT_ID = -2L
