package com.streamflow.player.player

import com.streamflow.player.data.Channel

/**
 * Liste en cours de lecture, gardée en mémoire (une Intent ne peut pas
 * transporter des milliers de chaînes). Permet le zapping / l'épisode suivant.
 */
object PlayerQueue {
    @Volatile
    var channels: List<Channel> = emptyList()
        private set

    @Volatile
    var index: Int = 0

    /** Playlist d'origine (pour l'historique). */
    @Volatile
    var playlistId: String = ""
        private set

    /** Renseigné quand on lit les épisodes d'une série Xtream. */
    @Volatile
    var series: Channel? = null
        private set

    fun set(list: List<Channel>, start: Int, playlistId: String, series: Channel? = null) {
        channels = list
        index = start.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        this.playlistId = playlistId
        this.series = series
    }

    val current: Channel?
        get() = channels.getOrNull(index)
}
