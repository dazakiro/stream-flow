package com.streamflow.player.data

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import kotlin.concurrent.thread

/**
 * Mini serveur web local : depuis un téléphone sur le même Wi-Fi, on ouvre
 * http://IP:PORT, on saisit le code PIN affiché sur la TV et la playlist.
 * Il ne tourne que pendant que l'écran « Ajouter depuis mon téléphone » est ouvert.
 */
class RemoteAddServer(private val onPlaylist: (name: String, url: String) -> Unit) {

    val pin: String = (1000..9999).random().toString()

    @Volatile
    private var socket: ServerSocket? = null
    private var failures = 0

    var port: Int = 0
        private set

    fun start(): Boolean {
        for (p in listOf(8080, 8081, 8082, 8888, 0)) {
            try {
                socket = ServerSocket(p)
                break
            } catch (e: IOException) {
                // port occupé : on essaie le suivant
            }
        }
        val s = socket ?: return false
        port = s.localPort
        thread(name = "remote-add", isDaemon = true) {
            while (!s.isClosed) {
                val client = try {
                    s.accept()
                } catch (e: IOException) {
                    break
                }
                thread(isDaemon = true) { handle(client) }
            }
        }
        return true
    }

    fun stop() {
        runCatching { socket?.close() }
        socket = null
    }

    private fun handle(client: Socket) {
        runCatching {
            client.use { c ->
                c.soTimeout = 15_000
                val input = BufferedInputStream(c.getInputStream())
                val out = c.getOutputStream()
                val requestLine = readLine(input) ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0]
                val path = parts[1].substringBefore('?')

                var length = 0
                while (true) {
                    val header = readLine(input) ?: break
                    if (header.isEmpty()) break
                    val i = header.indexOf(':')
                    if (i > 0 && header.substring(0, i).trim().equals("content-length", ignoreCase = true)) {
                        length = header.substring(i + 1).trim().toIntOrNull() ?: 0
                    }
                }

                when {
                    method == "GET" && path == "/" -> respond(out, 200, PAGE)
                    method == "POST" && path == "/add" -> {
                        if (length !in 1..20_000) {
                            respond(out, 400, message("Requête invalide.", ok = false))
                            return
                        }
                        val body = ByteArray(length)
                        var read = 0
                        while (read < length) {
                            val n = input.read(body, read, length - read)
                            if (n < 0) break
                            read += n
                        }
                        handleForm(out, parseForm(String(body, 0, read, Charsets.UTF_8)))
                    }
                    else -> respond(out, 404, message("Page introuvable.", ok = false))
                }
            }
        }
    }

    private fun handleForm(out: OutputStream, form: Map<String, String>) {
        synchronized(this) {
            if (failures >= 5) {
                respond(out, 429, message("Trop d'essais. Ferme puis rouvre l'écran d'ajout sur la TV.", ok = false))
                return
            }
            if (form["pin"]?.trim() != pin) {
                failures++
                respond(out, 403, message("Code incorrect. Vérifie le code affiché sur la TV.", ok = false))
                return
            }
        }
        val url = if (form["mode"] == "xtream") {
            PlaylistUrls.xtream(form["server"], form["user"], form["pass"])
        } else {
            PlaylistUrls.m3u(form["url"].orEmpty())
        }
        if (url.isEmpty()) {
            respond(out, 400, message("Champs manquants : remplis le lien ou les identifiants.", ok = false))
            return
        }
        val name = form["name"].orEmpty().trim().ifEmpty { PlaylistUrls.defaultName(url) }
        onPlaylist(name, url)
        respond(out, 200, message("Playlist « ${escape(name)} » envoyée à la TV. Elle se charge…", ok = true))
    }

    private fun parseForm(body: String): Map<String, String> =
        body.split('&').mapNotNull { part ->
            val kv = part.split('=', limit = 2)
            if (kv.size == 2) {
                runCatching { kv[0] to URLDecoder.decode(kv[1], "UTF-8") }.getOrNull()
            } else null
        }.toMap()

    private fun readLine(input: InputStream): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (buf.size() == 0) null else buf.toString("UTF-8")
            if (b == '\n'.code) break
            if (b != '\r'.code) buf.write(b)
            if (buf.size() > 8192) return null
        }
        return buf.toString("UTF-8")
    }

    private fun respond(out: OutputStream, code: Int, html: String) {
        val body = html.toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $code ${if (code == 200) "OK" else "Error"}\r\n" +
            "Content-Type: text/html; charset=utf-8\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.UTF_8))
        out.write(body)
        out.flush()
    }

    private fun escape(s: String) = s
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun message(text: String, ok: Boolean): String = """
        <!DOCTYPE html><html lang="fr"><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width,initial-scale=1">
        <title>StreamFlow</title><style>$CSS</style></head><body><main>
        <h1>StreamFlow</h1>
        <p class="${if (ok) "ok" else "err"}">${if (ok) "✅" else "⚠️"} $text</p>
        <a class="btn" href="/">${if (ok) "Ajouter une autre playlist" else "Réessayer"}</a>
        </main></body></html>
    """.trimIndent()

    companion object {
        /** Adresse IP locale (Wi-Fi ou Ethernet) de l'appareil, ou null. */
        fun localIp(): String? = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .sortedBy { if (it.name.startsWith("wlan") || it.name.startsWith("eth")) 0 else 1 }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .let { list -> list.firstOrNull { it.isSiteLocalAddress } ?: list.firstOrNull() }
                ?.hostAddress
        }.getOrNull()

        private const val CSS = """
            *{box-sizing:border-box}body{margin:0;background:#0B0F1A;color:#E6E8EF;
            font-family:system-ui,-apple-system,Roboto,sans-serif}main{max-width:460px;margin:0 auto;padding:24px 18px}
            h1{font-size:24px;margin:0 0 4px}h1 span{color:#8B5CF6}.sub{color:#9AA3B8;margin:0 0 20px}
            label{display:block;font-size:13px;color:#9AA3B8;margin:14px 0 6px}
            input{width:100%;padding:14px;border-radius:12px;border:1px solid #3A4360;background:#131A2B;
            color:#fff;font-size:16px}input:focus{outline:2px solid #8B5CF6;border-color:transparent}
            .pin{font-size:26px;letter-spacing:10px;text-align:center}
            .tabs{display:flex;gap:8px;margin-top:18px}.tabs button{flex:1;padding:12px;border-radius:12px;
            border:1px solid #3A4360;background:#131A2B;color:#E6E8EF;font-size:15px}
            .tabs button.on{background:#8B5CF6;border-color:#8B5CF6;color:#fff}
            .btn{display:block;width:100%;margin-top:22px;padding:15px;border:0;border-radius:14px;
            background:#8B5CF6;color:#fff;font-size:17px;font-weight:600;text-align:center;text-decoration:none}
            .ok{background:#0f3d2e;padding:14px;border-radius:12px}.err{background:#4a1d1d;padding:14px;border-radius:12px}
            .hide{display:none}
        """

        private val PAGE = """
            <!DOCTYPE html><html lang="fr"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <title>StreamFlow – Ajouter une playlist</title><style>$CSS</style></head><body><main>
            <h1>Stream<span>Flow</span></h1>
            <p class="sub">Ajouter une playlist sur la TV</p>
            <form method="post" action="/add" autocomplete="off">
              <label for="pin">Code affiché sur la TV</label>
              <input id="pin" name="pin" class="pin" inputmode="numeric" maxlength="4" required>
              <div class="tabs">
                <button type="button" id="t-m3u" class="on" onclick="setMode('m3u')">Lien M3U</button>
                <button type="button" id="t-xt" onclick="setMode('xtream')">Xtream Codes</button>
              </div>
              <input type="hidden" name="mode" id="mode" value="m3u">
              <label for="name">Nom (optionnel)</label>
              <input id="name" name="name" placeholder="Ma playlist">
              <div id="f-m3u">
                <label for="url">Lien de la playlist</label>
                <input id="url" name="url" inputmode="url" placeholder="http://…">
              </div>
              <div id="f-xt" class="hide">
                <label for="server">Serveur</label>
                <input id="server" name="server" inputmode="url" placeholder="http://hôte:port">
                <label for="user">Nom d'utilisateur</label>
                <input id="user" name="user" autocapitalize="off">
                <label for="pass">Mot de passe</label>
                <input id="pass" name="pass" type="password">
              </div>
              <button class="btn" type="submit">Envoyer à la TV</button>
            </form>
            <script>
              function setMode(m){
                document.getElementById('mode').value=m;
                document.getElementById('f-m3u').className=m==='m3u'?'':'hide';
                document.getElementById('f-xt').className=m==='xtream'?'':'hide';
                document.getElementById('t-m3u').className=m==='m3u'?'on':'';
                document.getElementById('t-xt').className=m==='xtream'?'on':'';
              }
            </script>
            </main></body></html>
        """.trimIndent()
    }
}
