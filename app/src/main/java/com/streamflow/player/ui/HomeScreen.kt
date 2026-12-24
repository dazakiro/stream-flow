@file:OptIn(ExperimentalMaterial3Api::class)

package com.streamflow.player.ui

import androidx.compose.foundation.background
import kotlinx.coroutines.delay
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.streamflow.player.data.Playlist
import com.streamflow.player.data.PlaylistUrls
import androidx.compose.material3.OutlinedButton
import androidx.compose.material.icons.filled.Phone
import com.streamflow.player.data.PlaylistRepository
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(vm: HomeViewModel, onOpen: (Playlist) -> Unit) {
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()

    var showAdd by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showRemote by rememberSaveable { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<Playlist?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val tv = LocalTvMode.current
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(playlists.isNotEmpty()) {
        if (playlists.isNotEmpty()) {
            delay(150)
            runCatching { firstFocus.requestFocus() }
        }
    }

    LaunchedEffect(message) {
        val m = message ?: return@LaunchedEffect
        snackbar.showSnackbar(m)
        vm.consumeMessage()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF1E1546), Color(0xFF0B0F1A), Color(0xFF0B0F1A))))
    ) {
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            buildAnnotatedString {
                                append("Stream")
                                withStyle(SpanStyle(color = AccentCyan)) { append("Flow") }
                            },
                            fontWeight = FontWeight.ExtraBold,
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        Text(
                            "Lecteur IPTV",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showSettings = true },
                        modifier = Modifier.tvFocus(CircleShape, 1.15f),
                    ) {
                        Icon(Icons.Filled.Settings, contentDescription = "Réglages")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                ),
            )
        },
        floatingActionButton = {
            if (playlists.isNotEmpty() && !tv) {
                ExtendedFloatingActionButton(
                    onClick = { showAdd = true },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("Ajouter") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White,
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        if (playlists.isEmpty()) {
            EmptyHome(Modifier.padding(pad), onAdd = { showAdd = true }, onRemote = { showRemote = true })
        } else {
            LazyColumn(
                modifier = Modifier.padding(pad).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 100.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(playlists, key = { it.id }) { p ->
                    PlaylistCard(
                        playlist = p,
                        busy = p.id in busy,
                        onOpen = { onOpen(p) },
                        onRefresh = { vm.refresh(p) },
                        onDelete = { toDelete = p },
                        modifier = if (p.id == playlists.first().id) Modifier.focusRequester(firstFocus) else Modifier,
                    )
                }
                if (tv) {
                    // Télécommande : bouton « Ajouter » dans la liste, facile à atteindre
                    item(key = "__add__") {
                        val shape = RoundedCornerShape(18.dp)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.5f))
                                .tvFocus(shape, scale = 1.02f)
                                .clickable { showAdd = true }
                                .padding(20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.Add, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Text("Ajouter une playlist", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    item(key = "__remote__") {
                        val shape = RoundedCornerShape(18.dp)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.5f))
                                .tvFocus(shape, scale = 1.02f)
                                .clickable { showRemote = true }
                                .padding(20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.Phone, null, tint = AccentCyan)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("Ajouter depuis mon téléphone", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Scanne un QR code et colle le lien sur ton téléphone",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    }

    if (showAdd) {
        AddPlaylistDialog(
            onDismiss = { showAdd = false },
            onAdd = { name, url ->
                showAdd = false
                vm.add(name, url)
            },
            onRemote = {
                showAdd = false
                showRemote = true
            },
        )
    }
    if (showRemote) {
        RemoteAddDialog(
            onDismiss = { showRemote = false },
            onAdd = { name, url ->
                showRemote = false
                vm.add(name, url)
            },
        )
    }
    if (showSettings) {
        SettingsDialog(
            current = vm.userAgent,
            currentMode = vm.displayMode.value,
            onDismiss = { showSettings = false },
            onSave = { ua, mode ->
                vm.userAgent = ua
                vm.setDisplayMode(mode)
                showSettings = false
            },
        )
    }
    val crash by vm.lastCrash.collectAsStateWithLifecycle()
    crash?.let { text ->
        AlertDialog(
            onDismissRequest = { vm.lastCrash.value = null },
            title = { Text("L'app s'est fermée la dernière fois") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "Fais une capture de ce message et envoie-la pour correction :",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(text.take(1500), style = MaterialTheme.typography.labelSmall)
                }
            },
            confirmButton = { TextButton(onClick = { vm.lastCrash.value = null }) { Text("Fermer") } },
        )
    }

    toDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Supprimer la playlist ?") },
            text = { Text("« ${p.name} » et ses favoris seront supprimés de l'appareil.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.delete(p)
                    toDelete = null
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun EmptyHome(modifier: Modifier, onAdd: () -> Unit, onRemote: () -> Unit) {
    val emptyFocus = remember { FocusRequester() }
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(96.dp)
                .background(Brush.linearGradient(listOf(Accent, AccentCyan)), RoundedCornerShape(28.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(56.dp))
        }
        Spacer(Modifier.height(24.dp))
        Text("Bienvenue", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Ajoutez votre playlist M3U ou vos identifiants Xtream Codes pour commencer.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onAdd) {
            Icon(Icons.Filled.Add, null)
            Spacer(Modifier.width(8.dp))
            Text("Ajouter une playlist")
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onRemote, modifier = Modifier.focusRequester(emptyFocus)) {
            Icon(Icons.Filled.Phone, null)
            Spacer(Modifier.width(8.dp))
            Text("Ajouter depuis mon téléphone")
        }
        LaunchedEffect(Unit) {
            delay(150)
            runCatching { emptyFocus.requestFocus() }
        }
    }
}

@Composable
private fun PlaylistCard(
    playlist: Playlist,
    busy: Boolean,
    onOpen: () -> Unit,
    onRefresh: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    val host = remember(playlist.url) {
        runCatching { URI(playlist.url).host }.getOrNull() ?: playlist.url
    }
    val updated = remember(playlist.updatedAt) {
        if (playlist.updatedAt == 0L) "Jamais chargée"
        else "MAJ " + SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(Date(playlist.updatedAt))
    }
    Card(
        onClick = onOpen,
        modifier = modifier.fillMaxWidth().tvFocus(shape, scale = 1.02f),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(52.dp)
                    .background(Brush.linearGradient(listOf(Accent, AccentCyan)), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    playlist.name.trim().firstOrNull()?.uppercase() ?: "P",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    playlist.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    host,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${playlist.channelCount} éléments · $updated",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (busy) {
                CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.5.dp)
            } else {
                IconButton(onClick = onRefresh, modifier = Modifier.tvFocus(CircleShape, 1.15f)) {
                    Icon(Icons.Filled.Refresh, "Actualiser")
                }
            }
            IconButton(onClick = onDelete, modifier = Modifier.tvFocus(CircleShape, 1.15f)) {
                Icon(Icons.Filled.Delete, "Supprimer", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun AddPlaylistDialog(
    onDismiss: () -> Unit,
    onAdd: (String, String) -> Unit,
    onRemote: () -> Unit,
) {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    var server by rememberSaveable { mutableStateOf("") }
    var user by rememberSaveable { mutableStateOf("") }
    var pass by rememberSaveable { mutableStateOf("") }

    val finalUrl = if (mode == 0) PlaylistUrls.m3u(url) else PlaylistUrls.xtream(server, user, pass)
    val valid = finalUrl.isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajouter une playlist") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onRemote, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Phone, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Saisir depuis mon téléphone")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = mode == 0, onClick = { mode = 0 }, label = { Text("Lien M3U") })
                    FilterChip(selected = mode == 1, onClick = { mode = 1 }, label = { Text("Xtream Codes") })
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nom (optionnel)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (mode == 0) {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("URL de la playlist (.m3u)") },
                        placeholder = { Text("http://…") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    OutlinedTextField(
                        value = server,
                        onValueChange = { server = it },
                        label = { Text("Serveur (http://hôte:port)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = user,
                        onValueChange = { user = it },
                        label = { Text("Nom d'utilisateur") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = { Text("Mot de passe") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    val n = name.trim().ifEmpty { PlaylistUrls.defaultName(finalUrl) }
                    onAdd(n, finalUrl)
                },
            ) { Text("Ajouter") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
private fun SettingsDialog(
    current: String,
    currentMode: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var ua by rememberSaveable { mutableStateOf(current) }
    var mode by rememberSaveable { mutableStateOf(currentMode) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Réglages") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Affichage", fontWeight = FontWeight.SemiBold)
                Text(
                    "« Télécommande » : menu latéral pensé pour box, TV et projecteur.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("auto" to "Auto", "tv" to "Télécommande", "touch" to "Tactile").forEach { (key, label) ->
                        FilterChip(selected = mode == key, onClick = { mode = key }, label = { Text(label) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("User-Agent", fontWeight = FontWeight.SemiBold)
                Text(
                    "Utilisé pour les playlists et la lecture. Certains fournisseurs exigent une valeur précise.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = ua,
                    onValueChange = { ua = it },
                    label = { Text("User-Agent") },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = { ua = PlaylistRepository.DEFAULT_USER_AGENT }) {
                    Text("Valeur par défaut")
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(ua, mode) }) { Text("Enregistrer") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}
