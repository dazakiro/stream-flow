package com.streamflow.player.data

import android.content.Context
import android.util.JsonReader
import android.util.JsonToken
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

    /** Mode d'affichage : "auto" (détection), "tv" (télécommande) ou "touch" (tactile). */
    var displayMode: String
        get() = prefs.getString(KEY_DISPLAY, "auto") ?: "auto"
        set(value) {
            prefs.edit().putString(KEY_DISPLAY, value).apply()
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
            cache = null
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
        val api = x.apiUrl()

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

        // TV en direct (lecture JSON en flux : peu de mémoire, rapide sur les petites box)
        val liveCats = categories(api, "get_live_categories")
        forEachObject("$api&action=get_live_streams", STREAM_FIELDS) { o ->
            val id = o["stream_id"].orEmpty()
            if (id.isEmpty()) return@forEachObject
            out.add(
                Channel(
                    name = o["name"]?.trim().orEmpty().ifEmpty { "Chaîne $id" },
                    url = "${x.base}/live/${x.user}/${x.pass}/$id.ts",
                    logo = o["stream_icon"]?.takeIf { it.startsWith("http") },
                    group = liveCats[o["category_id"]] ?: M3uParser.NO_GROUP,
                    type = ContentType.LIVE,
                    userAgent = null,
                    referrer = null,
                )
            )
        }

        // Films
        runCatching {
            val cats = categories(api, "get_vod_categories")
            forEachObject("$api&action=get_vod_streams", STREAM_FIELDS) { o ->
                val id = o["stream_id"].orEmpty()
                if (id.isEmpty()) return@forEachObject
                val ext = o["container_extension"].orEmpty().ifEmpty { "mp4" }
                out.add(
                    Channel(
                        name = o["name"]?.trim().orEmpty().ifEmpty { "Film $id" },
                        url = "${x.base}/movie/${x.user}/${x.pass}/$id.$ext",
                        logo = o["stream_icon"]?.takeIf { it.startsWith("http") },
                        group = cats[o["category_id"]] ?: M3uParser.NO_GROUP,
                        type = ContentType.MOVIE,
                        userAgent = null,
                        referrer = null,
                    )
                )
            }
        }

        // Séries : une fiche par série, les épisodes sont chargés à l'ouverture
        runCatching {
            val cats = categories(api, "get_series_categories")
            forEachObject("$api&action=get_series", STREAM_FIELDS) { o ->
                val id = o["series_id"].orEmpty()
                if (id.isEmpty()) return@forEachObject
                out.add(
                    Channel(
                        name = o["name"]?.trim().orEmpty().ifEmpty { "Série $id" },
                        url = "$api&action=get_series_info&series_id=$id",
                        logo = o["cover"]?.takeIf { it.startsWith("http") },
                        group = cats[o["category_id"]] ?: M3uParser.NO_GROUP,
                        type = ContentType.SERIES,
                        userAgent = null,
                        referrer = null,
                    )
                )
            }
        }

        if (out.isEmpty()) throw FatalException("Aucune chaîne renvoyée par le serveur")
        return out
    }

    /** Épisodes d'une série Xtream, classés par saison. */
    suspend fun loadEpisodes(series: Channel): Result<SeriesDetails> = withContext(Dispatchers.IO) {
        runCatching {
            val x = Xtream.from(series.url) ?: throw IOException("Lien de série invalide")
            val json = JSONObject(withRetry { getText(series.url) })
            val out = ArrayList<Channel>()

            fun addEpisode(o: JSONObject, seasonKey: String) {
                val id = o.optString("id")
                if (id.isEmpty()) return
                val ext = o.optString("container_extension").ifEmpty { "mp4" }
                val season = o.optString("season").ifEmpty { seasonKey }
                val num = o.optString("episode_num")
                val title = o.optString("title").trim().ifEmpty { "Épisode $num" }
                val image = o.optJSONObject("info")?.optString("movie_image")?.takeIf { it.startsWith("http") }
                out.add(
                    Channel(
                        name = title,
                        url = "${x.base}/series/${x.user}/${x.pass}/$id.$ext",
                        logo = image ?: series.logo,
                        group = "Saison $season",
                        type = ContentType.SERIES,
                        userAgent = null,
                        referrer = null,
                    )
                )
            }

            when (val eps = json.opt("episodes")) {
                is JSONObject -> {
                    val keys = eps.keys().asSequence().toList().sortedBy { it.toIntOrNull() ?: Int.MAX_VALUE }
                    for (k in keys) {
                        val arr = eps.optJSONArray(k) ?: continue
                        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { addEpisode(it, k) }
                    }
                }
                is JSONArray -> {
                    for (i in 0 until eps.length()) {
                        val arr = eps.optJSONArray(i) ?: continue
                        for (j in 0 until arr.length()) arr.optJSONObject(j)?.let { addEpisode(it, (i + 1).toString()) }
                    }
                }
            }
            if (out.isEmpty()) throw IOException("Aucun épisode disponible pour cette série")
            val info = json.optJSONObject("info")
            fun field(vararg keys: String): String? = keys.firstNotNullOfOrNull { k ->
                info?.optString(k)?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
            }
            val backdrop = info?.optJSONArray("backdrop_path")?.optString(0)
                ?.takeIf { it.startsWith("http") }
            SeriesDetails(
                plot = field("plot", "description"),
                genre = field("genre"),
                year = field("releaseDate", "release_date", "year")?.take(4),
                rating = field("rating")?.toDoubleOrNull()?.takeIf { it > 0 }?.let { String.format(java.util.Locale.FRANCE, "%.1f", it) },
                cast = field("cast"),
                backdrop = backdrop ?: field("cover")?.takeIf { it.startsWith("http") },
                episodes = out,
            )
        }
    }

    private fun categories(api: String, action: String): Map<String, String> {
        val map = HashMap<String, String>()
        runCatching {
            forEachObject("$api&action=$action", CATEGORY_FIELDS) { o ->
                val name = o["category_name"]?.trim().orEmpty()
                if (name.isNotEmpty()) map[o["category_id"].orEmpty()] = name
            }
        }
        return map
    }

    /** Lit un tableau JSON objet par objet, sans tout charger en mémoire. */
    private fun forEachObject(url: String, fields: Set<String>, onItem: (Map<String, String>) -> Unit) {
        val request = Request.Builder().url(url).header("User-Agent", userAgent).build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw HttpStatusException(resp.code)
            val body = resp.body ?: throw IOException("Réponse vide du serveur")
            JsonReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { r ->
                r.isLenient = true
                if (r.peek() != JsonToken.BEGIN_ARRAY) {
                    r.skipValue()
                    return
                }
                r.beginArray()
                while (r.hasNext()) {
                    if (r.peek() != JsonToken.BEGIN_OBJECT) {
                        r.skipValue()
                        continue
                    }
                    val item = HashMap<String, String>(8)
                    r.beginObject()
                    while (r.hasNext()) {
                        val key = r.nextName()
                        if (key !in fields) {
                            r.skipValue()
                            continue
                        }
                        when (r.peek()) {
                            JsonToken.STRING, JsonToken.NUMBER -> item[key] = r.nextString()
                            JsonToken.BOOLEAN -> item[key] = r.nextBoolean().toString()
                            else -> r.skipValue()
                        }
                    }
                    r.endObject()
                    onItem(item)
                }
                r.endArray()
            }
        }
    }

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
        private const val KEY_DISPLAY = "display_mode"
        private val STREAM_FIELDS = setOf(
            "name", "stream_id", "series_id", "stream_icon", "cover", "category_id", "container_extension",
        )
        private val CATEGORY_FIELDS = setOf("category_id", "category_name")
    }
}

private class HttpStatusException(val code: Int) : IOException("HTTP $code")

private class FatalException(message: String) : IOException(message)

private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

/** Identifiants extraits d'un lien Xtream du type http://hôte:port/get.php?username=…&password=… */
private class Xtream(val base: String, val user: String, val pass: String) {
    fun apiUrl() = "$base/player_api.php?username=${enc(user)}&password=${enc(pass)}"

    companion object {
        fun from(url: String): Xtream? = try {
            val u = URI(url.trim())
            val query = u.rawQuery
            val path = u.path.orEmpty()
            val okPath = path.endsWith("get.php") || path.endsWith("player_api.php")
            if (!okPath || query == null || u.host == null) {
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
