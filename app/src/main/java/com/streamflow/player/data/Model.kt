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

/** Fiche série Xtream : les épisodes se chargent à l'ouverture. */
val Channel.isSeriesInfo: Boolean
    get() = url.contains("action=get_series_info")

data class Playlist(
    val id: String,
    val name: String,
    val url: String,
    val addedAt: Long,
    val updatedAt: Long,
    val channelCount: Int,
)

/** Fiche d'une série Xtream : infos + épisodes (classés par saison). */
data class SeriesDetails(
    val plot: String?,
    val genre: String?,
    val year: String?,
    val rating: String?,
    val cast: String?,
    val backdrop: String?,
    val episodes: List<Channel>,
)
