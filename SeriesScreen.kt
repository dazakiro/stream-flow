@file:OptIn(ExperimentalMaterial3Api::class)

package com.streamflow.player.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.streamflow.player.data.HistoryEntry
import kotlinx.coroutines.delay
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.streamflow.player.App
import com.streamflow.player.data.Channel
import com.streamflow.player.player.PlayerActivity
import com.streamflow.player.player.PlayerQueue

@Composable
fun SeriesScreen(series: Channel, playlistId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    var watched by remember { mutableStateOf<Map<String, HistoryEntry>>(emptyMap()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        watched = App.instance.history.forSeries(series.url)
    }
    val resumeFocus = remember { FocusRequester() }
    val playAt: (List<Channel>, Int) -> Unit = { all, i ->
        PlayerQueue.set(all, i, playlistId, series)
        context.startActivity(Intent(context, PlayerActivity::class.java))
    }
    var attempt by remember { mutableIntStateOf(0) }
    val result by produceState<Result<List<Channel>>?>(initialValue = null, series.url, attempt) {
        value = null
        value = App.instance.repository.loadEpisodes(series)
    }
    var selectedSeason by rememberSaveable(series.url) { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
                title = { Text(series.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            val r = result
            when {
                r == null -> CenterMessage("Chargement des épisodes…", loading = true)
                r.isFailure -> CenterMessage(
                    r.exceptionOrNull()?.message ?: "Erreur de chargement",
                    actionLabel = "Réessayer",
                    onAction = { attempt++ },
                )
                else -> {
                    val episodes = r.getOrDefault(emptyList())
                    val seasons = remember(episodes) { episodes.groupBy { it.group } }
                    val season = selectedSeason?.takeIf { it in seasons } ?: seasons.keys.first()
                    val list = seasons[season].orEmpty()

                    // Dernier épisode regardé → reprise (ou épisode suivant s'il est terminé)
                    val last = watched.values.maxByOrNull { it.updatedAt }
                    val resumeIndex = last?.let { l ->
                        val i = episodes.indexOfFirst { it.url == l.url }
                        when {
                            i < 0 -> null
                            l.finished && i < episodes.size - 1 -> i + 1
                            l.finished -> null
                            else -> i
                        }
                    }
                    LaunchedEffect(Unit) {
                        delay(150)
                        runCatching { resumeFocus.requestFocus() }
                    }

                    Column(Modifier.fillMaxSize()) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Logo(
                                name = series.name,
                                url = series.logo,
                                modifier = Modifier.width(90.dp).height(135.dp),
                                contentScale = ContentScale.Crop,
                            )
                            Spacer(Modifier.width(16.dp))
                            Column {
                                Text(
                                    series.name,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${seasons.size} saison(s) · ${episodes.size} épisodes",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Spacer(Modifier.height(12.dp))
                                val target = resumeIndex ?: 0
                                val ep = episodes[target]
                                Button(
                                    onClick = { playAt(episodes, target) },
                                    modifier = Modifier.focusRequester(resumeFocus).tvFocus(RoundedCornerShape(24.dp)),
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        if (resumeIndex != null) "Reprendre : ${ep.group} · ${ep.name}"
                                        else "Lire : ${ep.group} · ${ep.name}",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(seasons.keys.toList(), key = { it }) { s ->
                                FilterChip(
                                    selected = s == season,
                                    onClick = { selectedSeason = s },
                                    label = { Text(s) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = Color.White,
                                    ),
                                )
                            }
                        }
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
                        ) {
                            itemsIndexed(list, key = { i, c -> "$i|${c.url}" }) { i, ep ->
                                EpisodeRow(i + 1, ep, watched[ep.url]) {
                                    // File d'attente = toute la série : enchaîne aussi sur la saison suivante
                                    playAt(episodes, episodes.indexOf(ep).coerceAtLeast(0))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EpisodeRow(number: Int, episode: Channel, history: HistoryEntry?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 3.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .tvFocus(shape)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Logo(episode.name, episode.logo, Modifier.width(96.dp).height(54.dp), ContentScale.Crop)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "$number. ${episode.name}",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (history != null) {
                Spacer(Modifier.height(6.dp))
                ProgressBar(history.progress, Modifier.fillMaxWidth(0.6f))
            }
        }
        Icon(
            if (history?.finished == true) Icons.Filled.Check else Icons.Filled.PlayArrow,
            contentDescription = if (history?.finished == true) "Vu" else "Lire",
            tint = if (history?.finished == true) AccentCyan else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp),
        )
    }
}
