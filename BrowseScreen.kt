@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)

package com.streamflow.player.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.streamflow.player.App
import com.streamflow.player.data.Channel
import com.streamflow.player.data.ContentType
import com.streamflow.player.data.HistoryEntry
import com.streamflow.player.data.Playlist
import com.streamflow.player.data.isSeriesInfo
import com.streamflow.player.player.PlayerActivity
import com.streamflow.player.player.PlayerQueue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun startPlayer(context: Context) {
    context.startActivity(Intent(context, PlayerActivity::class.java))
}

@Composable
fun BrowseScreen(playlist: Playlist, onBack: () -> Unit) {
    val vm: BrowseViewModel = viewModel(key = "browse-" + playlist.id)
    LaunchedEffect(playlist.id) { vm.open(playlist.id) }
    // Retour du lecteur : on met à jour l'historique et les barres de progression.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshHistory() }

    val state by vm.state.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tv = LocalTvMode.current

    var openSeries by remember { mutableStateOf<Channel?>(null) }
    var resuming by remember { mutableStateOf(false) }

    val play: (Int) -> Unit = { index ->
        val item = state.channels.getOrNull(index)
        if (item != null && item.isSeriesInfo) {
            openSeries = item
        } else if (item != null) {
            PlayerQueue.set(state.channels, index, playlist.id)
            startPlayer(context)
        }
    }

    // Reprendre depuis l'historique
    val resume: (HistoryEntry) -> Unit = { entry ->
        val seriesUrl = entry.seriesUrl
        if (seriesUrl == null) {
            PlayerQueue.set(
                listOf(Channel(entry.title, entry.url, entry.logo, "", entry.type, null, null)),
                0, playlist.id,
            )
            startPlayer(context)
        } else if (!resuming) {
            resuming = true
            scope.launch {
                val series = Channel(
                    entry.seriesName ?: entry.title, seriesUrl, entry.seriesLogo, "",
                    ContentType.SERIES, null, null,
                )
                App.instance.repository.loadEpisodes(series)
                    .onSuccess { episodes ->
                        var i = episodes.indexOfFirst { it.url == entry.url }.coerceAtLeast(0)
                        // Épisode terminé : on enchaîne sur le suivant
                        if (entry.finished && i < episodes.size - 1) i++
                        PlayerQueue.set(episodes, i, playlist.id, series)
                        startPlayer(context)
                    }
                    .onFailure { openSeries = series }
                resuming = false
            }
        }
    }

    val seriesOpen = openSeries
    if (seriesOpen != null) {
        BackHandler { openSeries = null }
        SeriesScreen(series = seriesOpen, playlistId = playlist.id, onBack = { openSeries = null })
        return
    }

    val content: @Composable (Modifier, FocusRequester?) -> Unit = { modifier, firstFocus ->
        Box(modifier.fillMaxSize()) {
            val err = error
            when {
                state.section == Section.HISTORY -> HistoryList(
                    entries = history,
                    onOpen = resume,
                    onRemove = vm::removeHistory,
                    onClear = vm::clearHistory,
                    firstItemFocus = firstFocus,
                )
                !state.loaded && err != null ->
                    CenterMessage(err, actionLabel = "Réessayer", onAction = vm::reload)
                !state.loaded -> CenterMessage("Chargement de la playlist…", loading = true)
                state.channels.isEmpty() -> CenterMessage(
                    if (state.section == Section.FAVORITES)
                        "Aucun favori pour l'instant.\nAppui long sur OK (ou ♥) sur une chaîne pour l'ajouter."
                    else "Aucun résultat"
                )
                state.section == Section.MOVIES || state.section == Section.SERIES -> PosterGrid(
                    state.channels, state.favorites, "${state.section}|${state.selectedGroup}|$query",
                    play, vm::toggleFavorite, progress, firstFocus,
                )
                else -> ChannelList(
                    state.channels, state.favorites, "${state.section}|${state.selectedGroup}|$query",
                    play, vm::toggleFavorite, progress, firstFocus,
                )
            }
            if (loading && state.loaded) {
                LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
            }
            if (resuming) {
                CenterMessage("Ouverture de l'épisode…", loading = true)
            }
            if (state.loaded && err != null) {
                Text(
                    text = err,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(16.dp)
                        .background(Color(0xE6B3261E), RoundedCornerShape(10.dp))
                        .clickable { vm.clearError() }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }
    }

    if (tv) {
        TvBrowseLayout(playlist, state, query, history.size, vm, content)
    } else {
        PhoneBrowseLayout(playlist, state, query, history.size, loading, vm, onBack, content)
    }
}

// =====================================================================
// Mode télécommande : menu latéral | catégories | contenu
// =====================================================================

@Composable
private fun TvBrowseLayout(
    playlist: Playlist,
    state: BrowseState,
    query: String,
    historyCount: Int,
    vm: BrowseViewModel,
    content: @Composable (Modifier, FocusRequester?) -> Unit,
) {
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = searchOpen) {
        searchOpen = false
        vm.setQuery("")
    }
    val railFocus = remember { FocusRequester() }
    val groupFocus = remember { FocusRequester() }
    val contentFocus = remember { FocusRequester() }
    val showGroups = state.section != Section.FAVORITES && state.section != Section.HISTORY &&
        !state.searching && state.groups.isNotEmpty()

    // Au premier affichage, focus sur les catégories (ou le contenu).
    LaunchedEffect(state.loaded) {
        if (!state.loaded) return@LaunchedEffect
        delay(150)
        val ok = runCatching {
            if (showGroups) groupFocus.requestFocus() else contentFocus.requestFocus()
        }.isSuccess
        if (!ok) runCatching { railFocus.requestFocus() }
    }

    Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // --- Menu latéral
        Column(
            Modifier
                .width(210.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.surface)
                .padding(vertical = 16.dp, horizontal = 10.dp)
                .focusRestorer(),
        ) {
            Text(
                playlist.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 10.dp, bottom = 16.dp),
            )
            Section.entries.forEachIndexed { i, s ->
                val count = if (s == Section.HISTORY) historyCount else state.counts[s] ?: 0
                RailItem(
                    icon = sectionIcon(s),
                    label = s.label,
                    badge = count.takeIf { it > 0 }?.toString(),
                    selected = s == state.section && !searchOpen,
                    selectOnFocus = true,
                    modifier = if (i == 0) Modifier.focusRequester(railFocus) else Modifier,
                    onClick = {
                        searchOpen = false
                        vm.setQuery("")
                        if (s != state.section) vm.selectSection(s)
                    },
                )
            }
            Spacer(Modifier.height(16.dp))
            RailItem(Icons.Filled.Search, "Rechercher", null, searchOpen, false) {
                searchOpen = true
                if (state.section == Section.HISTORY || state.section == Section.FAVORITES) {
                    vm.selectSection(Section.LIVE)
                }
            }
            RailItem(Icons.Filled.Refresh, "Actualiser", null, false, false) { vm.reload() }
            Spacer(Modifier.weight(1f))
            Text(
                "OK : lire · Appui long : favori\nRetour : revenir",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(10.dp),
            )
        }

        // --- Catégories
        if (showGroups) {
            LazyColumn(
                modifier = Modifier
                    .width(270.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.45f))
                    .focusRestorer(),
                contentPadding = PaddingValues(8.dp),
            ) {
                item(key = "__all__") {
                    GroupItem(
                        "Toutes les catégories", state.selectedGroup == null,
                        selectOnFocus = true,
                        modifier = Modifier.focusRequester(groupFocus),
                    ) { vm.selectGroup(null) }
                }
                items(state.groups, key = { "g|$it" }) { g ->
                    GroupItem(g, g == state.selectedGroup, selectOnFocus = true) { vm.selectGroup(g) }
                }
            }
        }

        // --- Contenu
        Column(Modifier.weight(1f).fillMaxHeight()) {
            if (searchOpen) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    SearchField(query, vm::setQuery, Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    TvSectionChips(state.section, vm)
                }
            } else {
                Text(
                    listOfNotNull(state.section.label, state.selectedGroup).joinToString("  ›  "),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 18.dp, top = 16.dp, bottom = 6.dp, end = 18.dp),
                )
            }
            content(Modifier.weight(1f), contentFocus)
        }
    }
}

/** En recherche : choix de la section où chercher. */
@Composable
private fun TvSectionChips(current: Section, vm: BrowseViewModel) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(Section.LIVE, Section.MOVIES, Section.SERIES).forEach { s ->
            FilterChip(
                selected = s == current,
                onClick = { vm.selectSection(s) },
                label = { Text(s.label) },
            )
        }
    }
}

private fun sectionIcon(s: Section): ImageVector = when (s) {
    Section.LIVE -> Icons.Filled.Home
    Section.MOVIES -> Icons.Filled.PlayArrow
    Section.SERIES -> Icons.AutoMirrored.Filled.List
    Section.FAVORITES -> Icons.Filled.Favorite
    Section.HISTORY -> Icons.Filled.DateRange
}

@Composable
private fun RailItem(
    icon: ImageVector,
    label: String,
    badge: String?,
    selected: Boolean,
    selectOnFocus: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f) else Color.Transparent, shape)
            .tvFocus(shape, scale = 1.04f)
            .onFocusChanged { if (it.isFocused && selectOnFocus && !selected) onClick() }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon, contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            label, modifier = Modifier.weight(1f),
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
        )
        if (badge != null) {
            Text(badge, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// =====================================================================
// Mode tactile (téléphone / tablette)
// =====================================================================

@Composable
private fun PhoneBrowseLayout(
    playlist: Playlist,
    state: BrowseState,
    query: String,
    historyCount: Int,
    loading: Boolean,
    vm: BrowseViewModel,
    onBack: () -> Unit,
    content: @Composable (Modifier, FocusRequester?) -> Unit,
) {
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = searchOpen) {
        searchOpen = false
        vm.setQuery("")
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
                title = {
                    if (searchOpen) SearchField(query, vm::setQuery, Modifier.fillMaxWidth())
                    else Text(playlist.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                actions = {
                    IconButton(onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) vm.setQuery("")
                    }) {
                        Icon(if (searchOpen) Icons.Filled.Close else Icons.Filled.Search, "Rechercher")
                    }
                    IconButton(onClick = vm::reload, enabled = !loading) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Actualiser")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            SectionTabs(state.section, state.counts, historyCount, vm::selectSection)
            val showGroups = state.section != Section.FAVORITES && state.section != Section.HISTORY &&
                !state.searching && state.groups.isNotEmpty()
            BoxWithConstraints(Modifier.fillMaxSize()) {
                if (maxWidth >= 640.dp) {
                    Row(Modifier.fillMaxSize()) {
                        if (showGroups) GroupColumn(state.groups, state.selectedGroup, vm::selectGroup)
                        content(Modifier.weight(1f), null)
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        if (showGroups) GroupChips(state.groups, state.selectedGroup, vm::selectGroup)
                        content(Modifier.weight(1f), null)
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit, modifier: Modifier) {
    val focus = remember { FocusRequester() }
    TextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        placeholder = { Text("Rechercher…") },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        modifier = modifier.focusRequester(focus),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
        ),
        shape = RoundedCornerShape(12.dp),
    )
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

@Composable
private fun SectionTabs(
    current: Section,
    counts: Map<Section, Int>,
    historyCount: Int,
    onSelect: (Section) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Section.entries.forEach { s ->
            val count = if (s == Section.HISTORY) historyCount else counts[s] ?: 0
            FilterChip(
                selected = s == current,
                onClick = { onSelect(s) },
                label = { Text("${s.label}  $count") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = Color.White,
                ),
            )
        }
    }
}

@Composable
private fun GroupColumn(groups: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    LazyColumn(
        modifier = Modifier
            .width(260.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)),
        contentPadding = PaddingValues(8.dp),
    ) {
        item(key = "__all__") { GroupItem("Toutes les catégories", selected == null) { onSelect(null) } }
        items(groups, key = { "g|$it" }) { g -> GroupItem(g, g == selected) { onSelect(g) } }
    }
}

@Composable
private fun GroupItem(
    label: String,
    selected: Boolean,
    selectOnFocus: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Text(
        text = label,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.bodyMedium,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
            .tvFocus(shape)
            .onFocusChanged { if (it.isFocused && selectOnFocus && !selected) onClick() }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
    )
}

@Composable
private fun GroupChips(groups: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "__all__") {
            FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text("Toutes") })
        }
        items(groups, key = { "g|$it" }) { g ->
            FilterChip(
                selected = g == selected,
                onClick = { onSelect(g) },
                label = { Text(g, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}

// =====================================================================
// Historique
// =====================================================================

@Composable
private fun HistoryList(
    entries: List<HistoryEntry>,
    onOpen: (HistoryEntry) -> Unit,
    onRemove: (HistoryEntry) -> Unit,
    onClear: () -> Unit,
    firstItemFocus: FocusRequester?,
) {
    if (entries.isEmpty()) {
        CenterMessage("Rien pour l'instant.\nLes films et séries que vous regardez apparaîtront ici pendant 30 jours.")
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().focusRestorer(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
    ) {
        items(entries, key = { it.seriesUrl ?: it.url }) { e ->
            val first = e === entries.first()
            HistoryRow(
                entry = e,
                modifier = if (first && firstItemFocus != null) Modifier.focusRequester(firstItemFocus) else Modifier,
                onClick = { onOpen(e) },
                onLongClick = { onRemove(e) },
            )
        }
        item(key = "__clear__") {
            TextButton(onClick = onClear, modifier = Modifier.padding(16.dp)) {
                Text("Effacer l'historique de cette playlist")
            }
        }
    }
}

@Composable
private fun HistoryRow(
    entry: HistoryEntry,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val isEpisode = entry.seriesUrl != null
    val date = remember(entry.updatedAt) {
        SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE).format(Date(entry.updatedAt))
    }
    val status = when {
        entry.finished && isEpisode -> "Terminé · OK pour l'épisode suivant"
        entry.finished -> "Terminé"
        else -> "Reste ${((entry.durationMs - entry.positionMs) / 60_000).coerceAtLeast(1)} min"
    }
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .tvFocus(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Logo(
            name = entry.seriesName ?: entry.title,
            url = entry.seriesLogo ?: entry.logo,
            modifier = Modifier.width(64.dp).height(92.dp),
            contentScale = ContentScale.Crop,
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.seriesName ?: entry.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (isEpisode) listOfNotNull(entry.season, entry.title).joinToString(" · ")
                else if (entry.type == ContentType.SERIES) "Épisode" else "Film",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            ProgressBar(entry.progress, Modifier.fillMaxWidth(0.7f))
            Spacer(Modifier.height(6.dp))
            Text(
                "$status · $date",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            Icons.Filled.PlayArrow, contentDescription = "Reprendre",
            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp),
        )
    }
}
