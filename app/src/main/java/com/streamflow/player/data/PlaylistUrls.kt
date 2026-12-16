package com.streamflow.player.data

import java.net.URI
import java.net.URLEncoder

/** Construction des liens de playlist (formulaire de l'app et page web d'ajout à distance). */
object PlaylistUrls {

    fun m3u(url: String): String = withScheme(url.trim())

    fun xtream(server: String?, user: String?, pass: String?): String {
        val s = withScheme(server.orEmpty().trim()).trimEnd('/')
        val u = user.orEmpty().trim()
        val p = pass.orEmpty().trim()
        if (s.isEmpty() || u.isEmpty() || p.isEmpty()) return ""
        return "$s/get.php?username=${enc(u)}&password=${enc(p)}&type=m3u_plus&output=ts"
    }

    fun defaultName(url: String): String =
        runCatching { URI(url).host }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Ma playlist"

    private fun withScheme(s: String): String =
        if (s.isEmpty() || s.contains("://")) s else "http://$s"

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}
