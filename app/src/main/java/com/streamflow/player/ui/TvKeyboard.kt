package com.streamflow.player.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val KEY_ROWS = listOf("ABCDEF", "GHIJKL", "MNOPQR", "STUVWX", "YZ1234", "567890")

/**
 * Recherche à la télécommande : clavier à l'écran (comme Netflix / IBO).
 * Pas de curseur à gérer : on ajoute des lettres, ⌫ efface la dernière,
 * « Tout effacer » vide la recherche. Les résultats s'affichent à droite en direct.
 */
@Composable
fun TvSearchPanel(
    query: String,
    onChange: (String) -> Unit,
    firstKeyFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .width(330.dp)
            .fillMaxHeight()
            .background(TvColors.Groups)
            .padding(14.dp),
    ) {
        // Texte recherché
        Row(
            Modifier
                .fillMaxWidth()
                .background(Color(0xFF1A2338), RoundedCornerShape(12.dp))
                .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Search, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                if (query.isEmpty()) "Tapez votre recherche" else query.takeLast(20) + "▏",
                color = if (query.isEmpty()) TvColors.Muted else Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Clip,
            )
        }
        Spacer(Modifier.height(14.dp))

        KEY_ROWS.forEachIndexed { r, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEachIndexed { c, ch ->
                    TvKey(
                        label = ch.toString(),
                        modifier = if (r == 0 && c == 0) Modifier.focusRequester(firstKeyFocus) else Modifier,
                    ) { onChange(query + ch.lowercaseChar()) }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TvKey("Espace", weight = 3f) { if (query.isNotEmpty() && !query.endsWith(" ")) onChange("$query ") }
            TvKey("⌫", weight = 3f) { if (query.isNotEmpty()) onChange(query.dropLast(1)) }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            TvKey("Tout effacer", weight = 1f) { onChange("") }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "Les résultats s'affichent à droite →",
            style = MaterialTheme.typography.labelMedium,
            color = TvColors.Muted,
        )
    }
}

@Composable
private fun RowScope.TvKey(
    label: String,
    modifier: Modifier = Modifier,
    weight: Float = 1f,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.1f else 1f, label = "keyScale")
    Box(
        modifier
            .weight(weight)
            .height(46.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .background(if (focused) TvColors.FocusBg else Color(0xFF1C2540), RoundedCornerShape(10.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (focused) TvColors.FocusText else Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = if (label.length > 1) 15.sp else 18.sp,
        )
    }
}
