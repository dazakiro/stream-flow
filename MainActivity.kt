package com.streamflow.player

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.streamflow.player.ui.LocalTvMode
import com.streamflow.player.ui.detectTvMode
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.streamflow.player.ui.BrowseScreen
import com.streamflow.player.ui.HomeScreen
import com.streamflow.player.ui.HomeViewModel
import com.streamflow.player.ui.StreamFlowTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            StreamFlowTheme { AppRoot() }
        }
    }
}

@Composable
private fun AppRoot() {
    val homeVm: HomeViewModel = viewModel()
    val mode by homeVm.displayMode.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isTv = remember(mode) { detectTvMode(context, mode) }
    CompositionLocalProvider(LocalTvMode provides isTv) {
        AppContent(homeVm)
    }
}

@Composable
private fun AppContent(homeVm: HomeViewModel) {
    val playlists by homeVm.playlists.collectAsStateWithLifecycle()
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    val open = openId?.let { id -> playlists.find { it.id == id } }

    if (open == null) {
        HomeScreen(homeVm, onOpen = { openId = it.id })
    } else {
        val close = {
            openId = null
            homeVm.reloadList()
        }
        BackHandler(onBack = close)
        BrowseScreen(playlist = open, onBack = close)
    }
}
