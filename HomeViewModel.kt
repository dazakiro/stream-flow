package com.streamflow.player.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.streamflow.player.App
import com.streamflow.player.data.Playlist
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class HomeViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as App).repository

    private val _playlists = MutableStateFlow(repo.getPlaylists())
    val playlists: StateFlow<List<Playlist>> = _playlists

    private val _busy = MutableStateFlow<Set<String>>(emptySet())
    val busy: StateFlow<Set<String>> = _busy

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    /** Rapport du dernier plantage, s'il y en a eu un. */
    val lastCrash = MutableStateFlow((app as App).takeCrash())

    private val _displayMode = MutableStateFlow(repo.displayMode)
    /** "auto", "tv" ou "touch". */
    val displayMode: StateFlow<String> = _displayMode

    fun setDisplayMode(mode: String) {
        repo.displayMode = mode
        _displayMode.value = mode
    }

    var userAgent: String
        get() = repo.userAgent
        set(value) {
            repo.userAgent = value
        }

    fun reloadList() {
        _playlists.value = repo.getPlaylists()
    }

    fun add(name: String, url: String) {
        val p = repo.create(name, url)
        reloadList()
        refresh(p)
    }

    fun refresh(p: Playlist) {
        if (p.id in _busy.value) return
        _busy.update { it + p.id }
        viewModelScope.launch {
            repo.refresh(p)
                .onSuccess { _message.value = "${it.name} : ${it.channelCount} éléments chargés" }
                .onFailure { _message.value = "Erreur : ${it.message ?: "connexion impossible"}" }
            _busy.update { it - p.id }
            reloadList()
        }
    }

    fun delete(p: Playlist) {
        repo.delete(p.id)
        reloadList()
    }

    fun consumeMessage() {
        _message.value = null
    }
}
