package com.streamflow.player.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import coil.compose.AsyncImage
import com.streamflow.player.App
import com.streamflow.player.data.Channel
import com.streamflow.player.data.HistoryEntry
import com.streamflow.player.data.SeriesDetails
import com.streamflow.player.player.PlayerActivity
import com.streamflow.player.player.PlayerQueue
import kotlinx.coroutines.delay

@Composable
fun SeriesScreen(series: Channel, playlistId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    var watched by remember { mutableStateOf<Map<String, HistoryEntry>>(emptyMap()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        watched = App.instance.history.forSeries(series.url)
    }
    var attempt by remember { mutableIntStateOf(0) }
    val result by produceState<Result<SeriesDetails>?>(initialValue = null, series.url, attempt) {
        value = null
        value = App.instance.repository.loadEpisodes(series)
    }
    val playAt: (List<Channel>, Int) -> Unit = { all, i ->
        // File d'attente = toute la série : enchaîne aussi sur la saison suivante
        PlayerQueue.set(all, i, playlistId, series)
        context.startActivity(Intent(context, PlayerActivity::class.java))
    }

    Surface(color = MaterialTheme.colorScheme.background, contentColor = Color.White) {
        Box(Modifier.fillMaxSize()) {
            val r = result
            val details = r?.getOrNull()

            // Image de fond floutée par un dégradé
            val backdrop = details?.backdrop ?: series.logo
            if (backdrop != null) {
                AsyncImage(
                    model = backdrop,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(420.dp).alpha(0.35f),
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(420.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, MaterialTheme.colorScheme.background)
                            )
                        )
                )
            }

            when {
                r == null -> CenterMessage("Chargement de la série…", loading = true)
                details == null -> CenterMessage(
                    r.exceptionOrNull()?.message ?: "Erreur de chargement",
                    actionLabel = "Réessayer",
                    onAction = { attempt++ },
                )
                else -> SeriesContent(series, details, watched, playAt)
            }

            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .padding(10.dp)
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                    .tvFocus(CircleShape, 1.15f),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour", tint = Color.White)
            }
        }
    }
}

@Composable
private fun SeriesContent(
    series: Channel,
    details: SeriesDetails,
    watched: Map<String, HistoryEntry>,
    playAt: (List<Channel>, Int) -> Unit,
) {
    val episodes = details.episodes
    val seasons = remember(episodes) { episodes.groupBy { it.group } }

    // Dernier épisode regardé → reprise (ou suivant s'il est terminé)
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
    val target = resumeIndex ?: 0
    val targetEpisode = episodes[target]

    // Saison affichée : celle choisie, sinon celle de l'épisode à reprendre
    var selectedSeason by rememberSaveable(series.url) { mutableStateOf<String?>(null) }
    val season = selectedSeason?.takeIf { it in seasons } ?: targetEpisode.group
    val list = seasons[season].orEmpty()

    val resumeFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(150)
        runCatching { resumeFocus.requestFocus() }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 700.dp
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = if (wide) 40.dp else 16.dp,
                end = if (wide) 40.dp else 16.dp,
                top = if (wide) 48.dp else 64.dp,
                bottom = 32.dp,
            ),
        ) {
            // --- En-tête : affiche + infos + bouton Reprendre
            item(key = "header") {
                Row(verticalAlignment = Alignment.Top) {
                    Logo(
                        name = series.name,
                        url = series.logo,
                        modifier = Modifier
                            .width(if (wide) 170.dp else 110.dp)
                            .height(if (wide) 255.dp else 165.dp),
                        contentScale = ContentScale.Crop,
                    )
                    Spacer(Modifier.width(if (wide) 28.dp else 16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            series.name,
                            style = if (wide) MaterialTheme.typography.headlineMedium
                            else MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val meta = listOfNotNull(
                                details.year,
                                details.genre,
                                "${seasons.size} saison${if (seasons.size > 1) "s" else ""}",
                                "${episodes.size} épisodes",
                            ).joinToString("  ·  ")
                            if (details.rating != null) {
                                Icon(Icons.Filled.Star, null, tint = Color(0xFFFFC107), modifier = Modifier.size(18.dp))
                                Text(
                                    " ${details.rating}   ",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                            Text(
                                meta,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TvColors.Muted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (details.plot != null) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                details.plot,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFFD6DAE6),
                                maxLines = if (wide) 4 else 5,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        Button(
                            onClick = { playAt(episodes, target) },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
                            modifier = Modifier
                                .focusRequester(resumeFocus)
                                .tvFocus(RoundedCornerShape(24.dp), 1.06f),
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                (if (resumeIndex != null) "Reprendre · " else "Lire · ") +
                                    "${targetEpisode.group} · ${targetEpisode.name}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(28.dp))
            }

            // --- Saisons
            item(key = "seasons") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(seasons.keys.toList(), key = { it }) { s ->
                        FilterChip(
                            selected = s == season,
                            onClick = { selectedSeason = s },
                            label = { Text(s, fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = Color.White,
                                labelColor = Color.White,
                            ),
                            modifier = Modifier.tvFocus(RoundedCornerShape(8.dp), 1.08f),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            // --- Épisodes
            itemsIndexed(list, key = { i, c -> "$i|${c.url}" }) { i, ep ->
                EpisodeRow(i + 1, ep, watched[ep.url]) {
                    playAt(episodes, episodes.indexOf(ep).coerceAtLeast(0))
                }
            }
        }
    }
}

@Composable
private fun EpisodeRow(number: Int, episode: Channel, history: HistoryEntry?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val done = history?.finished == true
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
            .tvFocus(shape, scale = 1.02f)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Taille fixe : la barre de progression reste dans la miniature
        // (sinon elle prenait toute la largeur et écrasait le titre).
        Box(Modifier.width(128.dp).height(72.dp)) {
            Logo(episode.name, episode.logo, Modifier.matchParentSize(), ContentScale.Crop)
            if (history != null) {
                ProgressBar(
                    history.progress,
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "Épisode $number",
                style = MaterialTheme.typography.labelMedium,
                color = AccentCyan,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                episode.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (history != null && !done) {
                Text(
                    "Reste ${((history.durationMs - history.positionMs) / 60_000).coerceAtLeast(1)} min",
                    style = MaterialTheme.typography.labelSmall,
                    color = TvColors.Muted,
                )
            }
        }
        Box(
            Modifier
                .size(40.dp)
                .background(if (done) AccentCyan.copy(alpha = 0.2f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.2f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (done) Icons.Filled.Check else Icons.Filled.PlayArrow,
                contentDescription = if (done) "Vu" else "Lire",
                tint = if (done) AccentCyan else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}
