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
    surface = Color(0xFF131A2B),
    onSurface = Color(0xFFE6E8EF),
    surfaceVariant = Color(0xFF1C2439),
    onSurfaceVariant = Color(0xFF9AA3B8),
    surfaceContainerHigh = Color(0xFF1A2135),
    outline = Color(0xFF3A4360),
)

@Composable
fun StreamFlowTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, content = content)
}
