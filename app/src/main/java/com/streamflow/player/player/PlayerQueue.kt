package com.streamflow.player.player

import com.streamflow.player.data.Channel

/**
 * Liste en cours de lecture, gardée en mémoire (une Intent ne peut pas
 * transporter des milliers de chaînes). Permet le zapping précédent/suivant.
 */
object PlayerQueue {
    @Volatile
    var channels: List<Channel> = emptyList()
        private set

    @Volatile
    var index: Int = 0

    fun set(list: List<Channel>, start: Int) {
        channels = list
        index = start.coerceIn(0, (list.size - 1).coerceAtLeast(0))
    }

    val current: Channel?
        get() = channels.getOrNull(index)
}
