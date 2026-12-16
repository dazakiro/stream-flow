package com.streamflow.player.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.unit.dp
import com.streamflow.player.data.Channel

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PosterGrid(
    channels: List<Channel>,
    favorites: Set<String>,
    resetKey: Any,
    onPlay: (Int) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    progress: Map<String, Float> = emptyMap(),
    firstItemFocus: FocusRequester? = null,
) {
    val gridState = rememberLazyGridState()
    LaunchedEffect(resetKey) { gridState.scrollToItem(0) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 116.dp),
        state = gridState,
        modifier = Modifier.fillMaxSize().focusRestorer(),
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 24.dp),
    ) {
        itemsIndexed(
            items = channels,
            key = { i, c -> "$i|${c.url}" },
            contentType = { _, _ -> "poster" },
        ) { i, c ->
            Box(if (i == 0 && firstItemFocus != null) Modifier.focusRequester(firstItemFocus) else Modifier) {
                PosterCard(
                    channel = c,
                    favorite = c.url in favorites,
                    onClick = { onPlay(i) },
                    onToggleFavorite = { onToggleFavorite(c) },
                    progress = progress[c.url] ?: 0f,
                )
            }
        }
    }
}
