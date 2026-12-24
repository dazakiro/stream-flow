package com.streamflow.player.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Accent = Color(0xFF8B5CF6)
val AccentCyan = Color(0xFF22D3EE)
val FavPink = Color(0xFFFF5C8A)

private val Scheme = darkColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3B2A7A),
    onPrimaryContainer = Color.White,
    secondary = AccentCyan,
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF2A2F55),
    onSecondaryContainer = Color.White,
    background = Color(0xFF0B0F1A),
    onBackground = Color(0xFFE6E8EF),
    surface = Color(0xFF1A2338),
    onSurface = Color(0xFFE6E8EF),
    surfaceVariant = Color(0xFF242E47),
    onSurfaceVariant = Color(0xFFB4BCD0),
    surfaceContainerHigh = Color(0xFF1A2135),
    outline = Color(0xFF3A4360),
)

@Composable
fun StreamFlowTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, content = content)
}

/** Couleurs à fort contraste pour TV / projecteur (les projecteurs délavent les teintes). */
object TvColors {
    val Rail = Color(0xFF05070D)
    val Groups = Color(0xFF0A0E19)
    val Content = Color(0xFF0F1524)
    val Divider = Color(0xFF2A3350)
    val Text = Color(0xFFF2F4F8)
    val Muted = Color(0xFFA9B2C7)
    val FocusBg = Color.White
    val FocusText = Color(0xFF0B0F1A)
}
