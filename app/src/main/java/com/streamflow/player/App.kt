package com.streamflow.player

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.streamflow.player.data.HistoryStore
import com.streamflow.player.data.PlaylistRepository
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class App : Application(), ImageLoaderFactory {

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    lateinit var repository: PlaylistRepository
        private set

    val history: HistoryStore by lazy { HistoryStore(this) }

    override fun onCreate() {
        super.onCreate()
        instance = this
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { crashFile().writeText(error.stackTraceToString().take(6000)) }
            previous?.uncaughtException(thread, error)
        }
        repository = PlaylistRepository(this, http)
    }

    fun crashFile() = java.io.File(filesDir, "crash.txt")

    /** Dernier plantage enregistré (affiché puis effacé). */
    fun takeCrash(): String? {
        val f = crashFile()
        if (!f.exists()) return null
        val text = runCatching { f.readText() }.getOrNull()
        f.delete()
        return text?.takeIf { it.isNotBlank() }
    }

    /** Cache logos/affiches en mémoire + disque : défilement fluide. */
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient(http)
            .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.25).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("images"))
                    .maxSizeBytes(150L * 1024 * 1024)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(false)
            .build()

    companion object {
        lateinit var instance: App
            private set
    }
}
