package com.streamflow.player.data

import java.io.BufferedReader

/**
 * Parseur M3U / M3U_PLUS en streaming, sans regex : rapide même sur des
 * playlists de plusieurs dizaines de milliers d'entrées.
 */
object M3uParser {

    const val NO_GROUP = "Sans catégorie"

    fun parse(reader: BufferedReader): List<Channel> {
        val out = ArrayList<Channel>(4096)
        var name: String? = null
        var logo: String? = null
        var group: String? = null
        var extGroup: String? = null
        var userAgent: String? = null
        var referrer: String? = null

        while (true) {
            val raw = reader.readLine() ?: break
            val line = raw.trim().removePrefix("﻿")
            if (line.isEmpty()) continue

            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    val titleComma = findTitleComma(line)
                    val attrs = parseAttributes(line, if (titleComma < 0) line.length else titleComma)
                    val title = if (titleComma >= 0) line.substring(titleComma + 1).trim() else ""
                    name = title.ifEmpty { attrs["tvg-name"] ?: "" }
                    logo = attrs["tvg-logo"]
                    group = attrs["group-title"]
                    userAgent = attrs["user-agent"] ?: attrs["http-user-agent"] ?: userAgent
                    referrer = attrs["referrer"] ?: attrs["http-referrer"] ?: referrer
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                    extGroup = line.substring(8).trim()
                }
                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    val opt = line.substring(11).trim()
                    when {
                        opt.startsWith("http-user-agent=", ignoreCase = true) ->
                            userAgent = opt.substringAfter('=').trim()
                        opt.startsWith("http-referrer=", ignoreCase = true) ->
                            referrer = opt.substringAfter('=').trim()
                    }
                }
                line.startsWith("#") -> Unit
                line.contains("://") -> {
                    val g = group?.takeIf { it.isNotBlank() }?.trim()
                        ?: extGroup?.takeIf { it.isNotBlank() }
                        ?: NO_GROUP
                    val n = name?.takeIf { it.isNotBlank() }
                        ?: line.substringAfterLast('/').substringBefore('?')
                    out.add(
                        Channel(
                            name = n,
                            url = line,
                            logo = logo?.trim()?.takeIf { it.startsWith("http") },
                            group = g,
                            type = detectType(line),
                            userAgent = userAgent?.takeIf { it.isNotBlank() },
                            referrer = referrer?.takeIf { it.isNotBlank() },
                        )
                    )
                    name = null; logo = null; group = null; extGroup = null
                    userAgent = null; referrer = null
                }
            }
        }
        return out
    }

    /** Première virgule hors guillemets : sépare les attributs du titre. */
    private fun findTitleComma(line: String): Int {
        var inQuotes = false
        for (i in line.indices) {
            val c = line[i]
            if (c == '"') inQuotes = !inQuotes
            else if (c == ',' && !inQuotes) return i
        }
        return -1
    }

    private fun parseAttributes(line: String, end: Int): Map<String, String> {
        val map = HashMap<String, String>(8)
        var i = 0
        while (i < end) {
            val eq = line.indexOf("=\"", i)
            if (eq < 0 || eq >= end) break
            var ks = eq - 1
            while (ks >= 0 && !line[ks].isWhitespace()) ks--
            val key = line.substring(ks + 1, eq).lowercase()
            val ve = line.indexOf('"', eq + 2)
            if (ve < 0) break
            map[key] = line.substring(eq + 2, ve)
            i = ve + 1
        }
        return map
    }

    private fun detectType(url: String): ContentType {
        val u = url.lowercase()
        if (u.contains("action=get_series_info")) return ContentType.SERIES
        if (u.contains("/series/")) return ContentType.SERIES
        if (u.contains("/movie/")) return ContentType.MOVIE
        val path = u.substringBefore('?')
        if (path.endsWith(".mp4") || path.endsWith(".mkv") || path.endsWith(".avi") ||
            path.endsWith(".mov") || path.endsWith(".webm")
        ) return ContentType.MOVIE
        return ContentType.LIVE
    }
}
