package com.streamflow.player.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStreamReader
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.UUID

class PlaylistRepository(context: Context, private val http: OkHttpClient) {

    private val prefs = context.getSharedPreferences("streamflow", Context.MODE_PRIVATE)
    private val dir = File(context.filesDir, "playlists").apply { mkdirs() }
    private val lock = Any()
    private val mutex = Mutex()

    /** Dernière playlist chargée, gardée en mémoire pour une réouverture instantanée. */
    @Volatile
    private var cache: Pair<String, List<Channel>>? = null

    var userAgent: String
        get() = prefs.getString(KEY_UA, null)?.takeIf { it.isNotBlank() } ?: DEFAULT_USER_AGENT
        set(value) {
            prefs.edit().putString(KEY_UA, value.trim()).apply()
        }

    // ---------- Playlists ----------

    fun getPlaylists(): List<Playlist> {
        val raw = prefs.getString(KEY_PLAYLISTS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Playlist(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    url = o.getString("url"),
                    addedAt = o.optLong("addedAt"),
                    updatedAt = o.optLong("updatedAt"),
                    channelCount = o.optInt("count"),
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun save(list: List<Playlist>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("url", p.url)
                    .put("addedAt", p.addedAt)
                    .put("updatedAt", p.updatedAt)
                    .put("count", p.channelCount)
            )
        }
        prefs.edit().putString(KEY_PLAYLISTS, arr.toString()).apply()
    }

    fun create(name: String, url: String): Playlist = synchronized(lock) {
        val p = Playlist(UUID.randomUUID().toString(), name, url, System.currentTimeMillis(), 0L, 0)
        save(getPlaylists() + p)
        p
    }

    private fun update(p: Playlist) = synchronized(lock) {
        val list = getPlaylists().toMutableList()
        val i = list.indexOfFirst { it.id == p.id }
        if (i >= 0) {
            list[i] = p
            save(list)
        }
    }

    fun delete(id: String) = synchronized(lock) {
        save(getPlaylists().filterNot { it.id == id })
        file(id).delete()
        prefs.edit().remove("fav_$id").apply()
        if (cache?.first == id) cache = null
    }

    // ---------- Chaînes ----------

    /** Télécharge à nouveau la playlist depuis son URL. */
    suspend fun refresh(p: Playlist): Result<Playlist> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val channels = download(p)
                cache = p.id to channels
                val updated = p.copy(updatedAt = System.currentTimeMillis(), channelCount = channels.size)
                update(updated)
                updated
            }
        }
    }

    /** Charge les chaînes : mémoire > fichier local > réseau. */
    suspend fun loadChannels(id: String): List<Channel> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val cached = cache
            if (cached != null && cached.first == id) return@withLock cached.second

            val f = file(id)
            val list = if (f.exists()) {
                reader(f).use { M3uParser.parse(it) }
            } else {
                val p = getPlaylists().find { it.id == id } ?: throw IOException("Playlist introuvable")
                val channels = download(p)
                update(p.copy(updatedAt = System.currentTimeMillis(), channelCount = channels.size))
                channels
            }
            cache = id to list
            list
        }
    }

    /**
     * 1) Lien M3U classique (get.php ou autre), avec 3 tentatives.
     * 2) Si c'est un lien Xtream et que get.php est refusé (codes 884/885, 403…),
     *    on passe par l'API player_api.php, comme IBO Player / TiviMate.
     */
    private fun download(p: Playlist): List<Channel> {
        val xtream = Xtream.from(p.url)
        var fromFile = false
        val channels = try {
            withRetry { fetchM3u(p) }.also { fromFile = true }
        } catch (m3uError: IOException) {
            if (xtream == null) throw IOException(explain(m3uError), m3uError)
            try {
                withRetry { fetchXtreamApi(xtream) }
            } catch (apiError: IOException) {
                throw IOException(
                    "${explain(apiError)} (lien M3U : ${explain(m3uError)})",
                    apiError,
                )
            }
        }
        if (channels.isEmpty()) throw IOException("Playlist vide ou format non reconnu")
        val target = file(p.id)
        val tmp = File(dir, "${p.id}.tmp")
        if (fromFile && tmp.exists()) {
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } else {
            tmp.delete()
            writeM3u(target, channels)
        }
        return channels
    }

    private fun <T> withRetry(block: () -> T): T {
        var last: IOException? = null
        for (attempt in 1..3) {
            try {
                return block()
            } catch (e: HttpStatusException) {
                throw e
            } catch (e: FatalException) {
                throw e
            } catch (e: UnknownHostException) {
                throw e
            } catch (e: IOException) {
                last = e
                if (attempt < 3) Thread.sleep(1500L * attempt)
            }
        }
        throw last ?: IOException("Erreur réseau")
    }

    private fun fetchM3u(p: Playlist): List<Channel> {
        val tmp = File(dir, "${p.id}.tmp")
        tmp.delete()
        val request = Request.Builder().url(p.url).header("User-Agent", userAgent).build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw HttpStatusException(resp.code)
            val body = resp.body ?: throw IOException("Réponse vide du serveur")
            body.byteStream().use { input ->
                FileOutputStream(tmp).use { output -> input.copyTo(output, 64 * 1024) }
            }
        }
        val channels = reader(tmp).use { M3uParser.parse(it) }
        if (channels.isEmpty()) {
            tmp.delete()
            throw FatalException("Playlist vide ou format non reconnu")
        }
        return channels
    }

    // ---------- API Xtream Codes (player_api.php) ----------

    private fun fetchXtreamApi(x: Xtream): List<Channel> {
        val api = "${x.base}/player_api.php?username=${enc(x.user)}&password=${enc(x.pass)}"

        // Vérification du compte
        val info = runCatching { JSONObject(getText(api)) }.getOrNull()
        info?.optJSONObject("user_info")?.let { ui ->
            if (ui.optInt("auth", 1) == 0) throw FatalException("Identifiants refusés par le serveur")
            val status = ui.optString("status")
            if (status.isNotEmpty() && !status.equals("Active", ignoreCase = true)) {
                throw FatalException("Abonnement non actif ($status)")
            }
        }

        val out = ArrayList<Channel>(8192)

        val liveCats = categories(api, "get_live_categories")
        val live = JSONArray(getText("$api&action=get_live_streams"))
        for (i in 0 until live.length()) {
            val o = live.optJSONObject(i) ?: continue
            val id = o.optString("stream_id")
            if (id.isEmpty()) continue
            out.add(
                Channel(
                    name = o.optString("name").trim().ifEmpty { "Chaîne $id" },
                    url = "${x.base}/live/${x.user}/${x.pass}/$id.ts",
                    logo = o.optString("stream_icon").takeIf { it.startsWith("http") },
                    group = liveCats[o.optString("category_id")] ?: M3uParser.NO_GROUP,
                    type = ContentType.LIVE,
                    userAgent = null,
                    referrer = null,
                )
            )
        }

        runCatching {
            val vodCats = categories(api, "get_vod_categories")
            val vod = JSONArray(getText("$api&action=get_vod_streams"))
            for (i in 0 until vod.length()) {
                val o = vod.optJSONObject(i) ?: continue
                val id = o.optString("stream_id")
                if (id.isEmpty()) continue
                val ext = o.optString("container_extension").ifEmpty { "mp4" }
                out.add(
                    Channel(
                        name = o.optString("name").trim().ifEmpty { "Film $id" },
                        url = "${x.base}/movie/${x.user}/${x.pass}/$id.$ext",
                        logo = o.optString("stream_icon").takeIf { it.startsWith("http") },
                        group = vodCats[o.optString("category_id")] ?: M3uParser.NO_GROUP,
                        type = ContentType.MOVIE,
                        userAgent = null,
                        referrer = null,
                    )
                )
            }
        }
        if (out.isEmpty()) throw FatalException("Aucune chaîne renvoyée par le serveur")
        return out
    }

    private fun categories(api: String, action: String): Map<String, String> = runCatching {
        val arr = JSONArray(getText("$api&action=$action"))
        val map = HashMap<String, String>(arr.length() * 2)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("category_name").trim()
            if (name.isNotEmpty()) map[o.optString("category_id")] = name
        }
        map
    }.getOrDefault(emptyMap())

    private fun getText(url: String): String {
        val request = Request.Builder().url(url).header("User-Agent", userAgent).build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw HttpStatusException(resp.code)
            return resp.body?.string() ?: throw IOException("Réponse vide du serveur")
        }
    }

    /** Enregistre la liste au format M3U pour une réouverture instantanée hors ligne. */
    private fun writeM3u(f: File, list: List<Channel>) {
        fun clean(s: String) = s.replace('"', '\'').replace('\n', ' ').replace('\r', ' ')
        f.bufferedWriter(Charsets.UTF_8, 64 * 1024).use { w ->
            w.write("#EXTM3U\n")
            for (c in list) {
                w.write("#EXTINF:-1")
                c.logo?.let { w.write(" tvg-logo=\"${clean(it)}\"") }
                w.write(" group-title=\"${clean(c.group)}\",")
                w.write(clean(c.name))
                w.write("\n")
                w.write(c.url)
                w.write("\n")
            }
        }
    }

    private fun explain(e: IOException?): String {
        val msg = e?.message.orEmpty()
        return when {
            e is HttpStatusException -> when (e.code) {
                401, 403 -> "Accès refusé (code ${e.code}) : identifiants, abonnement ou trop d'appareils"
                404 -> "Adresse introuvable sur le serveur (404)"
                in 500..599 -> "Serveur en panne (code ${e.code})"
                else -> "Le serveur refuse la demande (code ${e.code})"
            }
            e is UnknownHostException -> "Serveur introuvable (adresse invalide ou bloquée)"
            e is SocketTimeoutException -> "Le serveur ne répond pas (délai dépassé)"
            msg.contains("abort", true) || msg.contains("reset", true) ->
                "Connexion coupée par le serveur ou le réseau"
            msg.isNotEmpty() -> msg
            else -> "Erreur réseau"
        }
    }

    private fun file(id: String) = File(dir, "$id.m3u")

    private fun reader(f: File) =
        BufferedReader(InputStreamReader(FileInputStream(f), Charsets.UTF_8), 64 * 1024)

    // ---------- Favoris ----------

    fun getFavorites(playlistId: String): Set<String> =
        prefs.getStringSet("fav_$playlistId", null)?.toSet() ?: emptySet()

    fun toggleFavorite(playlistId: String, url: String): Set<String> = synchronized(lock) {
        val set = getFavorites(playlistId).toMutableSet()
        if (!set.add(url)) set.remove(url)
        prefs.edit().putStringSet("fav_$playlistId", set).apply()
        set
    }

    companion object {
        const val DEFAULT_USER_AGENT = "VLC/3.0.20 LibVLC/3.0.20"
        private const val KEY_PLAYLISTS = "playlists"
        private const val KEY_UA = "user_agent"
    }
}

private class HttpStatusException(val code: Int) : IOException("HTTP $code")

private class FatalException(message: String) : IOException(message)

private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

/** Identifiants extraits d'un lien Xtream du type http://hôte:port/get.php?username=…&password=… */
private class Xtream(val base: String, val user: String, val pass: String) {
    companion object {
        fun from(url: String): Xtream? = try {
            val u = URI(url.trim())
            val query = u.rawQuery
            if (u.path?.endsWith("get.php") != true || query == null || u.host == null) {
                null
            } else {
                val params = query.split('&').mapNotNull { part ->
                    val kv = part.split('=', limit = 2)
                    if (kv.size == 2) kv[0] to URLDecoder.decode(kv[1], "UTF-8") else null
                }.toMap()
                val user = params["username"]
                val pass = params["password"]
                if (user.isNullOrEmpty() || pass.isNullOrEmpty()) null
                else {
                    val port = if (u.port > 0) ":${u.port}" else ""
                    Xtream("${u.scheme}://${u.host}$port", user, pass)
                }
            }
        } catch (e: Exception) {
            null
        }
    }
}
