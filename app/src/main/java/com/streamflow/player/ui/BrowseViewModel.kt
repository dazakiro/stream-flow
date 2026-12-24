package com.streamflow.player.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.streamflow.player.App
import com.streamflow.player.data.Channel
import com.streamflow.player.data.ContentType
import com.streamflow.player.data.HistoryEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Normalizer

enum class Section(val label: String, val type: ContentType?) {
    LIVE("TV en direct", ContentType.LIVE),
    MOVIES("Films", ContentType.MOVIE),
    SERIES("Séries", ContentType.SERIES),
    FAVORITES("Favoris", null),
    HISTORY("Historique", null),
}

data class BrowseState(
    val loaded: Boolean = false,
    val section: Section = Section.LIVE,
    val groups: List<String> = emptyList(),
    val selectedGroup: String? = null,
    val channels: List<Channel> = emptyList(),
    val favorites: Set<String> = emptySet(),
    val counts: Map<Section, Int> = emptyMap(),
    val searching: Boolean = false,
)

/** Index pré-calculé une seule fois : les filtres sont ensuite instantanés. */
private class ChannelIndex(val all: List<Channel>) {
    val flat: Map<ContentType, List<Channel>> = all.groupBy { it.type }
    val groups: Map<ContentType, Map<String, List<Channel>>> =
        flat.mapValues { (_, list) -> list.groupBy { it.group } }

    /** Noms normalisés (minuscules, sans accents), calculés à la première recherche seulement. */
    val searchNames: Map<ContentType, Array<String>> by lazy {
        flat.mapValues { (_, list) -> Array(list.size) { i -> normalizeSearch(list[i].name) } }
    }
}

private val COMBINING_MARKS = Regex("\\p{Mn}+")

/** « Été Série » → « ete serie » : la recherche ignore accents et majuscules. */
fun normalizeSearch(text: String): String {
    val lower = text.lowercase()
    if (lower.all { it.code < 128 }) return lower
    return COMBINING_MARKS.replace(Normalizer.normalize(lower, Normalizer.Form.NFD), "")
}

@OptIn(FlowPreview::class)
class BrowseViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as App).repository
    private val historyStore = (app as App).history
    private var playlistId: String? = null

    private val _history = MutableStateFlow<List<HistoryEntry>>(emptyList())
    /** Films / séries regardés (30 jours), une ligne par série. */
    val history: StateFlow<List<HistoryEntry>> = _history
    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())
    /** Progression de lecture par lien (barre sous les affiches). */
    val progress: StateFlow<Map<String, Float>> = _progress

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private val index = MutableStateFlow<ChannelIndex?>(null)
    private val section = MutableStateFlow(Section.LIVE)
    private val group = MutableStateFlow<String?>(null)
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query
    private val favorites = MutableStateFlow<Set<String>>(emptySet())

    val state: StateFlow<BrowseState> = combine(
        index.filterNotNull(),
        section,
        group,
        _query.debounce { if (it.isEmpty()) 0L else 250L },
        favorites,
    ) { idx, s, g, q, f -> build(idx, s, g, q, f) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, BrowseState())

    fun open(id: String) {
        if (playlistId == id) return
        playlistId = id
        favorites.value = repo.getFavorites(id)
        refreshHistory()
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            try {
                setChannels(repo.loadChannels(id))
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _error.value = e.message ?: "Erreur de chargement"
            } finally {
                _loading.value = false
            }
        }
    }

    fun reload() {
        val id = playlistId ?: return
        if (_loading.value) return
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            try {
                val p = repo.getPlaylists().find { it.id == id }
                if (p != null) {
                    repo.refresh(p).onFailure { _error.value = "Actualisation impossible : ${it.message}" }
                }
                setChannels(repo.loadChannels(id))
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _error.value = e.message ?: "Erreur de chargement"
            } finally {
                _loading.value = false
            }
        }
    }

    private suspend fun setChannels(list: List<Channel>) {
        val idx = withContext(Dispatchers.Default) { ChannelIndex(list) }
        if (index.value == null && idx.flat[ContentType.LIVE].isNullOrEmpty()) {
            section.value = Section.entries.firstOrNull { s ->
                s.type != null && !idx.flat[s.type].isNullOrEmpty()
            } ?: Section.LIVE
        }
        index.value = idx
    }

    fun selectSection(s: Section) {
        section.value = s
        group.value = null
    }

    fun selectGroup(g: String?) {
        group.value = g
    }

    fun setQuery(q: String) {
        _query.value = q
    }

    fun toggleFavorite(c: Channel) {
        val id = playlistId ?: return
        favorites.value = repo.toggleFavorite(id, c.url)
    }

    fun refreshHistory() {
        val id = playlistId ?: return
        viewModelScope.launch(Dispatchers.IO) {
            _history.value = historyStore.forPlaylist(id)
            _progress.value = historyStore.progressMap(id)
        }
    }

    fun removeHistory(entry: HistoryEntry) {
        historyStore.remove(entry)
        refreshHistory()
    }

    fun clearHistory() {
        val id = playlistId ?: return
        historyStore.clear(id)
        refreshHistory()
    }

    fun clearError() {
        _error.value = null
    }

    private fun build(
        idx: ChannelIndex,
        s: Section,
        g: String?,
        q: String,
        f: Set<String>,
    ): BrowseState {
        val type = s.type
        val groupMap: Map<String, List<Channel>> = type?.let { idx.groups[it] } ?: emptyMap()
        val sectionAll: List<Channel> = type?.let { idx.flat[it] } ?: emptyList()
        val query = normalizeSearch(q.trim())
        val favList = idx.all.filter { it.url in f }

        val list: List<Channel> = when {
            s == Section.HISTORY -> emptyList()
            s == Section.FAVORITES ->
                if (query.isEmpty()) favList else favList.filter { normalizeSearch(it.name).contains(query) }
            query.isNotEmpty() && type != null -> {
                val names = idx.searchNames[type]
                if (names == null) emptyList()
                else sectionAll.filterIndexed { i, _ -> names[i].contains(query) }
            }
            g != null -> groupMap[g] ?: sectionAll
            else -> sectionAll
        }

        val counts = Section.entries.associateWith { sec ->
            if (sec == Section.FAVORITES) favList.size
            else if (sec == Section.HISTORY) 0
            else sec.type?.let { idx.flat[it]?.size } ?: 0
        }

        return BrowseState(
            loaded = true,
            section = s,
            groups = groupMap.keys.toList(),
            selectedGroup = g?.takeIf { groupMap.containsKey(it) },
            channels = list,
            favorites = f,
            counts = counts,
            searching = query.isNotEmpty(),
        )
    }
}
