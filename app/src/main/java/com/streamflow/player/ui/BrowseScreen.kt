@file:OptIn(ExperimentalMaterial3Api::class)

package com.streamflow.player.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.streamflow.player.data.Channel
import com.streamflow.player.data.Playlist
import com.streamflow.player.data.isSeriesInfo
import androidx.activity.compose.BackHandler
import com.streamflow.player.player.PlayerActivity
import com.streamflow.player.player.PlayerQueue

@Composable
fun BrowseScreen(playlist: Playlist, onBack: () -> Unit) {
    val vm: BrowseViewModel = viewModel(key = "browse-" + playlist.id)
    LaunchedEffect(playlist.id) { vm.open(playlist.id) }

    val state by vm.state.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current

    var openSeries by remember { mutableStateOf<Channel?>(null) }

    val play: (Int) -> Unit = { index ->
        val item = state.channels.getOrNull(index)
        if (item != null && item.isSeriesInfo) {
            openSeries = item
        } else if (item != null) {
            PlayerQueue.set(state.channels, index)
            context.startActivity(Intent(context, PlayerActivity::class.java))
        }
    }

    val seriesOpen = openSeries
    if (seriesOpen != null) {
        BackHandler { openSeries = null }
        SeriesScreen(series = seriesOpen, onBack = { openSeries = null })
    } else Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
                title = {
                    if (searchOpen) {
                        SearchField(query, vm::setQuery)
                    } else {
                        Text(playlist.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                actions = {
                    IconButton(onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) vm.setQuery("")
                    }) {
                        Icon(
                            if (searchOpen) Icons.Filled.Close else Icons.Filled.Search,
                            contentDescription = "Rechercher",
                        )
                    }
                    IconButton(onClick = vm::reload, enabled = !loading) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Actualiser")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            SectionTabs(state.section, state.counts, vm::selectSection)
            Box(Modifier.fillMaxSize()) {
                val err = error
                when {
                    !state.loaded && err != null ->
                        CenterMessage(err, actionLabel = "Réessayer", onAction = vm::reload)
                    !state.loaded ->
                        CenterMessage("Chargement de la playlist…", loading = true)
                    else -> BrowseContent(state, query, vm, play)
                }
                if (loading && state.loaded) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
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
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    TextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        placeholder = { Text("Rechercher…") },
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
        ),
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
private fun SectionTabs(current: Section, counts: Map<Section, Int>, onSelect: (Section) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Section.entries.forEach { s ->
            FilterChip(
                selected = s == current,
                onClick = { onSelect(s) },
                label = { Text("${s.label}  ${counts[s] ?: 0}") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = Color.White,
                ),
            )
        }
    }
}

@Composable
private fun BrowseContent(
    state: BrowseState,
    query: String,
    vm: BrowseViewModel,
    onPlay: (Int) -> Unit,
) {
    val showGroups = state.section != Section.FAVORITES && !state.searching && state.groups.isNotEmpty()
    val resetKey = "${state.section}|${state.selectedGroup}|$query"

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 640.dp) {
            Row(Modifier.fillMaxSize()) {
                if (showGroups) GroupColumn(state.groups, state.selectedGroup, vm::selectGroup)
                ItemsArea(state, resetKey, vm::toggleFavorite, onPlay, Modifier.weight(1f))
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                if (showGroups) GroupChips(state.groups, state.selectedGroup, vm::selectGroup)
                ItemsArea(state, resetKey, vm::toggleFavorite, onPlay, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ItemsArea(
    state: BrowseState,
    resetKey: Any,
    onToggleFavorite: (Channel) -> Unit,
    onPlay: (Int) -> Unit,
    modifier: Modifier,
) {
    Box(modifier.fillMaxSize()) {
        when {
            state.channels.isEmpty() -> CenterMessage(
                if (state.section == Section.FAVORITES)
                    "Aucun favori pour l'instant.\nAppui long (ou ♥) sur une chaîne pour l'ajouter."
                else "Aucun résultat"
            )
            state.section == Section.MOVIES || state.section == Section.SERIES ->
                PosterGrid(state.channels, state.favorites, resetKey, onPlay, onToggleFavorite)
            else ->
                ChannelList(state.channels, state.favorites, resetKey, onPlay, onToggleFavorite)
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
private fun GroupItem(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Text(
        text = label,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
            .tvFocus(shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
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
