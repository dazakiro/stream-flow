package com.streamflow.player.ui

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.runtime.staticCompositionLocalOf

/** true = interface pensée pour la télécommande (box, TV, projecteur). */
val LocalTvMode = staticCompositionLocalOf { false }

/**
 * "tv" / "touch" forcent le mode ; "auto" détecte : Android TV, ou appareil
 * sans écran tactile, ou grand écran en paysage sans tactile déclaré.
 */
fun detectTvMode(context: Context, pref: String): Boolean = when (pref) {
    "tv" -> true
    "touch" -> false
    else -> {
        val ui = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val isTelevision = ui?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        val pm = context.packageManager
        isTelevision ||
            pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            !pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
    }
}
