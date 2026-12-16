package com.streamflow.player.ui

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.streamflow.player.data.RemoteAddServer

/**
 * Écran « Ajouter depuis mon téléphone » : lance le mini serveur web local,
 * affiche le QR code, l'adresse et le code PIN. Le serveur s'arrête à la fermeture.
 */
@Composable
fun RemoteAddDialog(onDismiss: () -> Unit, onAdd: (String, String) -> Unit) {
    val currentOnAdd by rememberUpdatedState(onAdd)
    var server by remember { mutableStateOf<RemoteAddServer?>(null) }
    var started by remember { mutableStateOf(true) }
    val ip = remember { RemoteAddServer.localIp() }

    DisposableEffect(Unit) {
        val main = Handler(Looper.getMainLooper())
        val s = RemoteAddServer { name, url -> main.post { currentOnAdd(name, url) } }
        started = s.start()
        server = s
        onDispose { s.stop() }
    }

    val s = server
    val address = if (s != null && ip != null && started) "http://$ip:${s.port}" else null
    val qr = remember(address) { address?.let { qrBitmap(it, 512) } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajouter depuis mon téléphone") },
        text = {
            when {
                ip == null -> Text("Connecte cet appareil au Wi-Fi (ou en Ethernet), puis réessaie.")
                !started || s == null -> Text("Impossible de démarrer l'ajout à distance. Réessaie.")
                else -> Row(verticalAlignment = Alignment.CenterVertically) {
                    if (qr != null) {
                        Box(
                            Modifier
                                .background(Color.White, RoundedCornerShape(12.dp))
                                .padding(8.dp)
                        ) {
                            Image(qr, contentDescription = "QR code", modifier = Modifier.size(180.dp))
                        }
                        Spacer(Modifier.width(20.dp))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("1. Connecte ton téléphone au même Wi-Fi.", style = MaterialTheme.typography.bodyMedium)
                        Text("2. Scanne le QR code ou ouvre :", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            address.orEmpty(),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = AccentCyan,
                        )
                        Text("3. Saisis ce code :", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            s.pin,
                            fontSize = 34.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 8.sp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "La playlist apparaîtra ici automatiquement.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } },
    )
}

private fun qrBitmap(text: String, size: Int): ImageBitmap? = runCatching {
    val matrix = QRCodeWriter().encode(
        text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 1),
    )
    val pixels = IntArray(size * size)
    for (y in 0 until size) {
        val row = y * size
        for (x in 0 until size) {
            pixels[row + x] = if (matrix.get(x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
    }
    Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
}.getOrNull()
