package com.streamflow.player.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.streamflow.player.data.Channel

@Composable
fun ChannelList(
    channels: List<Channel>,
    favorites: Set<String>,
    resetKey: Any,
    onPlay: (Int) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(resetKey) { listState.scrollToItem(0) }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
    ) {
        itemsIndexed(
            items = channels,
            key = { i, c -> "$i|${c.url}" },
            contentType = { _, _ -> "channel" },
        ) { i, c ->
            ChannelRow(
                channel = c,
                number = i + 1,
                favorite = c.url in favorites,
                onClick = { onPlay(i) },
                onToggleFavorite = { onToggleFavorite(c) },
            )
        }
    }
}
