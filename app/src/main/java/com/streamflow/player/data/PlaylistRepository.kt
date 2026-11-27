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

    private fun download(p: Playlist): List<Channel> {
        val request = Request.Builder()
            .url(p.url)
            .header("User-Agent", userAgent)
            .build()
        val tmp = File(dir, "${p.id}.tmp")
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("Le serveur a répondu ${resp.code}")
            val body = resp.body ?: throw IOException("Réponse vide du serveur")
            body.byteStream().use { input ->
                FileOutputStream(tmp).use { output -> input.copyTo(output, 64 * 1024) }
            }
        }
        val channels = reader(tmp).use { M3uParser.parse(it) }
        if (channels.isEmpty()) {
            tmp.delete()
            throw IOException("Playlist vide ou format non reconnu")
        }
        val target = file(p.id)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        return channels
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
