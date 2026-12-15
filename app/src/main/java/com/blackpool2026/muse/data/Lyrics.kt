package com.blackpool2026.muse.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class LyricLine(val t: Long, val text: String)

/** Letra de una canción: con tiempos (synced) o como texto plano. */
class Lyrics(val lines: List<LyricLine>, val plain: String, val synced: Boolean, val source: String)

class LyricsResult(val lyrics: Lyrics?, val offline: Boolean = false)

object LyricsRepo {
    private val TS = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val OFFSET = Regex("\\[offset:\\s*([+-]?\\d+)\\s*]", RegexOption.IGNORE_CASE)
    private const val NONE_TTL = 7L * 24 * 3600 * 1000

    /** Interpreta un texto LRC (o texto plano si no trae tiempos). */
    fun parse(raw: String, source: String): Lyrics? {
        val text = raw.replace("\r\n", "\n").replace('\r', '\n').trim('﻿', '\n', ' ')
        if (text.isBlank()) return null
        val offset = OFFSET.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val out = ArrayList<LyricLine>()
        for (line in text.split('\n')) {
            val stamps = TS.findAll(line).toList()
            if (stamps.isEmpty()) continue
            val body = line.substring(stamps.last().range.last + 1).trim()
            for (m in stamps) {
                val min = m.groupValues[1].toLong()
                val sec = m.groupValues[2].toLong()
                val frac = m.groupValues[3]
                val ms = when (frac.length) { 0 -> 0L; 1 -> frac.toLong() * 100; 2 -> frac.toLong() * 10; else -> frac.take(3).toLong() }
                out.add(LyricLine((min * 60 + sec) * 1000 + ms - offset, body))
            }
        }
        if (out.size >= 2) {
            out.sortBy { it.t }
            return Lyrics(out, out.joinToString("\n") { it.text }, true, source)
        }
        // Sin tiempos: se muestra como texto, quitando etiquetas tipo [ar:...] si las hubiera.
        val plain = text.split('\n').filterNot { Regex("^\\[[a-zA-Z]+:.*]$").matches(it.trim()) }.joinToString("\n").trim()
        return if (plain.isBlank()) null else Lyrics(emptyList(), plain, false, source)
    }

    private fun dir(ctx: Context): File = File(ctx.filesDir, "lyrics").also { it.mkdirs() }

    fun save(ctx: Context, id: Long, text: String, source: String) {
        try {
            File(dir(ctx), "$id.lrc").writeText(text)
            File(dir(ctx), "$id.src").writeText(source)
            File(dir(ctx), "$id.none").delete()
        } catch (_: Throwable) {}
    }

    fun clear(ctx: Context, id: Long) {
        for (e in listOf("lrc", "src", "none")) File(dir(ctx), "$id.$e").delete()
    }

    private fun markNone(ctx: Context, id: Long) {
        try { File(dir(ctx), "$id.none").writeText(System.currentTimeMillis().toString()) } catch (_: Throwable) {}
    }

    /** Busca la letra: importada o guardada, archivo .lrc junto a la canción, incrustada y, al final, internet. Bloqueante. */
    fun load(ctx: Context, song: Song, online: Boolean, force: Boolean): LyricsResult {
        val d = dir(ctx)
        if (force) clear(ctx, song.id)
        val cached = File(d, "${song.id}.lrc")
        if (cached.exists()) {
            val src = try { File(d, "${song.id}.src").readText() } catch (_: Throwable) { "guardada" }
            parse(cached.readText(), src)?.let { return LyricsResult(it) }
        }
        // archivo .lrc / .txt con el mismo nombre
        val base = song.path.substringBeforeLast('.', song.path)
        for (ext in listOf("lrc", "LRC", "txt")) {
            try {
                val f = File("$base.$ext")
                if (f.isFile && f.canRead()) parse(f.readText(), "archivo .$ext".lowercase())?.let { return LyricsResult(it) }
            } catch (_: Throwable) {}
        }
        // letra incrustada en el MP3
        try {
            ctx.contentResolver.openInputStream(song.uri)?.use { Id3.readLyrics(it) }?.let { raw ->
                parse(raw, "incrustada")?.let { return LyricsResult(it) }
            }
        } catch (_: Throwable) {}
        // negativo reciente: no insistir con la red
        val none = File(d, "${song.id}.none")
        if (!online) return LyricsResult(null)
        if (none.exists()) {
            val t = try { none.readText().trim().toLong() } catch (_: Throwable) { 0L }
            if (System.currentTimeMillis() - t < NONE_TTL) return LyricsResult(null)
        }
        return try {
            val raw = lrclib(song)
            if (raw == null) { markNone(ctx, song.id); LyricsResult(null) }
            else {
                val l = parse(raw, "internet")
                if (l == null) { markNone(ctx, song.id); LyricsResult(null) }
                else { save(ctx, song.id, raw, "internet"); LyricsResult(l) }
            }
        } catch (_: Throwable) {
            LyricsResult(null, offline = true)
        }
    }

    // ───────────────────────── LRCLIB ─────────────────────────
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Devuelve null si el servidor respondió "no hay"; lanza excepción si no hubo conexión. */
    private fun http(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.setRequestProperty("User-Agent", "Muse/3.8 (https://github.com/blackpool2026/muse-native-)")
        try {
            val code = c.responseCode
            if (code == 404) return null
            if (code !in 200..299) throw java.io.IOException("HTTP $code")
            return c.inputStream.use { String(it.readBytes(), Charsets.UTF_8) }
        } finally { c.disconnect() }
    }

    private fun clean(t: String): String =
        t.replace(Regex("\\s*[(\\[].*?[)\\]]"), "").replace(Regex("\\s+-\\s+.*$"), "").trim().ifBlank { t }

    private fun pick(o: JSONObject): String? {
        val s = o.optString("syncedLyrics", "")
        if (s.isNotBlank() && s != "null") return s
        val p = o.optString("plainLyrics", "")
        return if (p.isNotBlank() && p != "null") p else null
    }

    private fun lrclib(song: Song): String? {
        val secs = song.durationMs / 1000
        val artist = if (song.artist == UNKNOWN_ARTIST) "" else song.artist
        val album = if (song.album == UNKNOWN_ALBUM) "" else song.album
        val titles = listOf(song.title, clean(song.title)).distinct()
        for (t in titles) {
            val q = StringBuilder("https://lrclib.net/api/get?track_name=${enc(t)}")
            if (artist.isNotBlank()) q.append("&artist_name=${enc(artist)}")
            if (album.isNotBlank()) q.append("&album_name=${enc(album)}")
            if (secs > 0) q.append("&duration=$secs")
            http(q.toString())?.let { pick(JSONObject(it)) }?.let { return it }
        }
        // búsqueda más abierta
        for (t in titles) {
            val q = "https://lrclib.net/api/search?track_name=${enc(t)}" + if (artist.isNotBlank()) "&artist_name=${enc(artist)}" else ""
            val arr = JSONArray(http(q) ?: continue)
            var best: JSONObject? = null
            var bestScore = Long.MAX_VALUE
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (pick(o) == null) continue
                val diff = kotlin.math.abs(o.optDouble("duration", 0.0).toLong() - secs)
                val score = diff * 2 + (if (o.optString("syncedLyrics", "").isNotBlank() && o.optString("syncedLyrics") != "null") 0 else 5)
                if (score < bestScore) { bestScore = score; best = o }
            }
            if (best != null && (secs <= 0 || bestScore <= 20)) return pick(best)
        }
        return null
    }
}
