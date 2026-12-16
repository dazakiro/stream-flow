package com.streamflow.player.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Un film ou un épisode regardé, avec la position de reprise. */
data class HistoryEntry(
    val playlistId: String,
    val url: String,
    val title: String,
    val logo: String?,
    val type: ContentType,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    /** Pour un épisode : la fiche série (lien get_series_info), son nom et sa saison. */
    val seriesUrl: String? = null,
    val seriesName: String? = null,
    val seriesLogo: String? = null,
    val season: String? = null,
) {
    val progress: Float
        get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    /** Considéré comme terminé à partir de 95 % ou à moins de 2 min de la fin. */
    val finished: Boolean
        get() = durationMs > 0 && (progress >= 0.95f || durationMs - positionMs < 120_000)

    /** Position à reprendre, ou 0 si début / terminé. */
    val resumePositionMs: Long
        get() = if (positionMs < 30_000 || finished) 0L else positionMs
}

/**
 * Historique local des films / épisodes, conservé 30 jours.
 * Stocké en JSON dans les préférences (quelques centaines d'entrées maximum).
 */
class HistoryStore(context: Context) {

    private val prefs = context.getSharedPreferences("history", Context.MODE_PRIVATE)
    private val lock = Any()
    @Volatile
    private var memory: MutableList<HistoryEntry>? = null

    private fun loadAll(): MutableList<HistoryEntry> {
        memory?.let { return it }
        val list = ArrayList<HistoryEntry>()
        val raw = prefs.getString(KEY, null)
        if (raw != null) {
            runCatching {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    list.add(
                        HistoryEntry(
                            playlistId = o.optString("p"),
                            url = o.optString("u"),
                            title = o.optString("t"),
                            logo = o.optString("l").ifEmpty { null },
                            type = runCatching { ContentType.valueOf(o.optString("ty")) }
                                .getOrDefault(ContentType.MOVIE),
                            positionMs = o.optLong("pos"),
                            durationMs = o.optLong("dur"),
                            updatedAt = o.optLong("at"),
                            seriesUrl = o.optString("su").ifEmpty { null },
                            seriesName = o.optString("sn").ifEmpty { null },
                            seriesLogo = o.optString("sl").ifEmpty { null },
                            season = o.optString("se").ifEmpty { null },
                        )
                    )
                }
            }
        }
        val limit = System.currentTimeMillis() - MAX_AGE_MS
        list.removeAll { it.updatedAt < limit || it.url.isEmpty() }
        memory = list
        return list
    }

    private fun persist(list: List<HistoryEntry>) {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(
                JSONObject()
                    .put("p", e.playlistId)
                    .put("u", e.url)
                    .put("t", e.title)
                    .put("l", e.logo ?: "")
                    .put("ty", e.type.name)
                    .put("pos", e.positionMs)
                    .put("dur", e.durationMs)
                    .put("at", e.updatedAt)
                    .put("su", e.seriesUrl ?: "")
                    .put("sn", e.seriesName ?: "")
                    .put("sl", e.seriesLogo ?: "")
                    .put("se", e.season ?: "")
            )
        }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    fun get(url: String): HistoryEntry? = synchronized(lock) { loadAll().firstOrNull { it.url == url } }

    /** Ajoute ou met à jour une entrée (la plus récente passe en tête). */
    fun save(entry: HistoryEntry) = synchronized(lock) {
        val list = loadAll()
        list.removeAll { it.url == entry.url }
        list.add(0, entry)
        while (list.size > MAX_ENTRIES) list.removeAt(list.size - 1)
        persist(list)
    }

    /**
     * Historique d'une playlist, le plus récent d'abord.
     * Une seule ligne par série : le dernier épisode regardé.
     */
    fun forPlaylist(playlistId: String): List<HistoryEntry> = synchronized(lock) {
        val seen = HashSet<String>()
        loadAll().filter { e ->
            e.playlistId == playlistId && seen.add(e.seriesUrl ?: e.url)
        }
    }

    /** Positions connues pour les épisodes d'une série (url → entrée). */
    fun forSeries(seriesUrl: String): Map<String, HistoryEntry> = synchronized(lock) {
        loadAll().filter { it.seriesUrl == seriesUrl }.associateBy { it.url }
    }

    fun progressMap(playlistId: String): Map<String, Float> = synchronized(lock) {
        loadAll().filter { it.playlistId == playlistId }.associate { it.url to it.progress }
    }

    fun remove(entry: HistoryEntry) = synchronized(lock) {
        val list = loadAll()
        if (entry.seriesUrl != null) list.removeAll { it.seriesUrl == entry.seriesUrl }
        else list.removeAll { it.url == entry.url }
        persist(list)
    }

    fun clear(playlistId: String) = synchronized(lock) {
        val list = loadAll()
        list.removeAll { it.playlistId == playlistId }
        persist(list)
    }

    companion object {
        private const val KEY = "entries"
        private const val MAX_ENTRIES = 400
        private const val MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000
    }
}
