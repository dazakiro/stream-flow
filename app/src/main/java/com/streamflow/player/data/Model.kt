package com.streamflow.player.data

enum class ContentType { LIVE, MOVIE, SERIES }

data class Channel(
    val name: String,
    val url: String,
    val logo: String?,
    val group: String,
    val type: ContentType,
    val userAgent: String?,
    val referrer: String?,
)

data class Playlist(
    val id: String,
    val name: String,
    val url: String,
    val addedAt: Long,
    val updatedAt: Long,
    val channelCount: Int,
)
