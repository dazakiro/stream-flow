package com.streamflow.player.player

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.streamflow.player.App
import com.streamflow.player.data.ContentType

@OptIn(UnstableApi::class)
class PlayerActivity : Activity() {

    private lateinit var playerView: PlayerView
    private lateinit var topBar: LinearLayout
    private lateinit var titleView: TextView
    private lateinit var positionView: TextView
    private lateinit var resizeView: TextView
    private lateinit var statusView: TextView

    private var player: ExoPlayer? = null
    private val dataSourceFactory by lazy {
        OkHttpDataSource.Factory(App.instance.http)
    }

    private val handler = Handler(Looper.getMainLooper())
    private var retryCount = 0
    private var forceHls = false
    private var resumePosition = C.TIME_UNSET
    private var resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
    private var consumedKey = -1

    private val hideTopBar = Runnable {
        if (::playerView.isInitialized && !playerView.isControllerFullyVisible) {
            topBar.visibility = View.GONE
        }
    }
    private val retryRunnable = Runnable { startCurrent() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (PlayerQueue.channels.isEmpty()) {
            finish()
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        buildUi()
        hideSystemUi()
    }

    // ------------------------------------------------------------------ UI

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun buildUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        playerView = PlayerView(this).apply {
            useController = true
            controllerShowTimeoutMs = 3500
            controllerAutoShow = false
            setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
            setShowNextButton(false)
            setShowPreviousButton(false)
            resizeMode = this@PlayerActivity.resizeMode
            keepScreenOn = true
            setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { visibility ->
                if (visibility == View.VISIBLE) {
                    handler.removeCallbacks(hideTopBar)
                    topBar.visibility = View.VISIBLE
                } else {
                    topBar.visibility = View.GONE
                    hideSystemUi()
                }
            })
        }
        root.addView(playerView, FrameLayout.LayoutParams(MATCH, MATCH))

        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(14), dp(12), dp(30))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xCC000000.toInt(), 0x00000000),
            )
        }
        titleView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        positionView = TextView(this).apply {
            setTextColor(0xFFB0B8C8.toInt())
            textSize = 13f
            setPadding(dp(12), 0, dp(8), 0)
        }
        resizeView = TextView(this).apply {
            text = "FIT"
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12), dp(7), dp(12), dp(7))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), 0x99FFFFFF.toInt())
            }
            isFocusable = false
            setOnClickListener { cycleResize() }
        }
        val prev = iconButton(android.R.drawable.ic_media_previous, "Chaîne précédente") { zap(-1) }
        val next = iconButton(android.R.drawable.ic_media_next, "Chaîne suivante") { zap(1) }

        topBar.addView(titleView, LinearLayout.LayoutParams(0, WRAP, 1f))
        topBar.addView(positionView, LinearLayout.LayoutParams(WRAP, WRAP))
        topBar.addView(resizeView, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(6) })
        topBar.addView(prev, LinearLayout.LayoutParams(dp(48), dp(48)))
        topBar.addView(next, LinearLayout.LayoutParams(dp(48), dp(48)))
        root.addView(topBar, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))

        statusView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(0xCC000000.toInt())
            }
            visibility = View.GONE
        }
        root.addView(
            statusView,
            FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM).apply {
                bottomMargin = dp(96)
            },
        )

        setContentView(root)
        playerView.requestFocus()
    }

    private fun iconButton(res: Int, desc: String, onClick: () -> Unit) = ImageButton(this).apply {
        setImageResource(res)
        setBackgroundColor(Color.TRANSPARENT)
        contentDescription = desc
        isFocusable = false
        setOnClickListener { onClick() }
    }

    private fun hideSystemUi() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUi()
    }

    private fun showInfo() {
        val ch = PlayerQueue.current ?: return
        titleView.text = ch.name
        positionView.text = "${PlayerQueue.index + 1} / ${PlayerQueue.channels.size}"
        topBar.visibility = View.VISIBLE
        handler.removeCallbacks(hideTopBar)
        handler.postDelayed(hideTopBar, 4000)
    }

    private fun showStatus(text: String?) {
        statusView.text = text ?: ""
        statusView.visibility = if (text == null) View.GONE else View.VISIBLE
    }

    private fun cycleResize() {
        val (mode, label) = when (resizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "ZOOM"
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL to "ÉTIRER"
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT to "FIT"
        }
        resizeMode = mode
        playerView.resizeMode = mode
        resizeView.text = label
    }

    // -------------------------------------------------------------- Lecteur

    override fun onStart() {
        super.onStart()
        if (player == null && PlayerQueue.channels.isNotEmpty() && ::playerView.isInitialized) {
            initPlayer()
            startCurrent()
            showInfo()
        }
    }

    override fun onStop() {
        super.onStop()
        releasePlayer()
    }

    private fun initPlayer() {
        // Démarrage rapide : 1 s de tampon suffit pour lancer la lecture.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 50_000, 1_000, 2_000)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        val renderers = DefaultRenderersFactory(this)
            .setEnableDecoderFallback(true)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

        val p = ExoPlayer.Builder(this, renderers)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(mediaSourceFactory)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
        p.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true,
        )
        p.addListener(listener)
        p.playWhenReady = true
        playerView.player = p
        player = p
    }

    private fun releasePlayer() {
        handler.removeCallbacksAndMessages(null)
        val p = player ?: return
        if (PlayerQueue.current?.type != ContentType.LIVE) resumePosition = p.currentPosition
        p.removeListener(listener)
        p.release()
        player = null
        if (::playerView.isInitialized) playerView.player = null
    }

    private fun startCurrent() {
        val p = player ?: return
        val ch = PlayerQueue.current ?: return
        handler.removeCallbacks(retryRunnable)

        dataSourceFactory.setUserAgent(ch.userAgent ?: App.instance.repository.userAgent)
        dataSourceFactory.setDefaultRequestProperties(
            ch.referrer?.let { mapOf("Referer" to it) } ?: emptyMap()
        )

        val builder = MediaItem.Builder()
            .setUri(ch.url)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(ch.name).build())
        if (forceHls || ch.url.contains(".m3u8", ignoreCase = true)) {
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        val item = builder.build()

        if (ch.type != ContentType.LIVE && resumePosition > 0) {
            p.setMediaItem(item, resumePosition)
        } else {
            p.setMediaItem(item)
        }
        p.prepare()
        p.play()
    }

    private fun zap(delta: Int) {
        val n = PlayerQueue.channels.size
        if (n == 0) return
        PlayerQueue.index = ((PlayerQueue.index + delta) % n + n) % n
        retryCount = 0
        forceHls = false
        resumePosition = C.TIME_UNSET
        showStatus(null)
        startCurrent()
        showInfo()
    }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                retryCount = 0
                showStatus(null)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val p = player ?: return
            val code = error.errorCode
            when {
                // Flux live trop en retard : on revient au direct.
                code == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> {
                    p.seekToDefaultPosition()
                    p.prepare()
                }
                // Lien sans extension qui est en réalité du HLS.
                !forceHls && (code == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                    code == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED) -> {
                    forceHls = true
                    startCurrent()
                }
                // Coupure réseau / serveur : reconnexion automatique.
                retryCount < MAX_RETRY -> {
                    retryCount++
                    if (PlayerQueue.current?.type != ContentType.LIVE) resumePosition = p.currentPosition
                    showStatus("Reconnexion… ($retryCount/$MAX_RETRY)")
                    handler.postDelayed(retryRunnable, 1_200L * retryCount)
                }
                else -> showStatus("Lecture impossible (${error.errorCodeName})")
            }
        }
    }

    // -------------------------------------------------- Télécommande / clavier

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!::playerView.isInitialized) return super.dispatchKeyEvent(event)
        val code = event.keyCode

        if (event.action == KeyEvent.ACTION_UP && code == consumedKey) {
            consumedKey = -1
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN) {
            val controllerHidden = !playerView.isControllerFullyVisible
            val isLive = PlayerQueue.current?.type == ContentType.LIVE
            // Films / séries : gauche-droite = reculer / avancer de 10 s, comme les autres lecteurs.
            if (!isLive && controllerHidden &&
                (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT)
            ) {
                player?.let { if (code == KeyEvent.KEYCODE_DPAD_LEFT) it.seekBack() else it.seekForward() }
                playerView.showController()
                consumedKey = code
                return true
            }
            // Haut / bas : changement de chaîne uniquement en TV en direct.
            // Sur un film, ces touches affichent la barre de lecture (comme OK).
            val delta = when (code) {
                KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP -> 1
                KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> -1
                KeyEvent.KEYCODE_DPAD_UP -> if (controllerHidden && isLive) -1 else 0
                KeyEvent.KEYCODE_DPAD_DOWN -> if (controllerHidden && isLive) 1 else 0
                else -> 0
            }
            if (delta != 0) {
                consumedKey = code
                zap(delta)
                return true
            }
            if (code == KeyEvent.KEYCODE_MENU) {
                consumedKey = code
                cycleResize()
                return true
            }
        }
        return playerView.dispatchKeyEvent(event) || super.dispatchKeyEvent(event)
    }

    companion object {
        private const val MAX_RETRY = 5
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
