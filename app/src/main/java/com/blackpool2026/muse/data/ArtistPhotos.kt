package com.blackpool2026.muse.data

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/** Foto de artista desde Deezer, guardada en el teléfono para no volver a pedirla. */
object ArtistPhotos {
    private const val NONE_TTL = 14L * 24 * 3600 * 1000

    private fun dir(ctx: Context) = File(ctx.filesDir, "artists").also { it.mkdirs() }

    private fun hash(name: String): String {
        val d = MessageDigest.getInstance("SHA-1").digest(name.trim().lowercase().toByteArray())
        return d.joinToString("") { "%02x".format(it) }.take(20)
    }

    private fun http(url: String, bytes: Boolean): ByteArray? {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 10000
        c.setRequestProperty("User-Agent", "Muse/3.9")
        try {
            if (c.responseCode !in 200..299) return null
            return c.inputStream.use { it.readBytes() }
        } finally { c.disconnect() }
    }

    private fun flat(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase().trim()

    /** Archivo con la foto, o null si no hay (o no hay conexión). Bloqueante. */
    fun get(ctx: Context, name: String): File? {
        if (name.isBlank() || name == UNKNOWN_ARTIST) return null
        val h = hash(name)
        val img = File(dir(ctx), "$h.jpg")
        if (img.exists() && img.length() > 0) return img
        val none = File(dir(ctx), "$h.none")
        if (none.exists() && System.currentTimeMillis() - none.lastModified() < NONE_TTL) return null
        return try {
            val txt = http("https://api.deezer.com/search/artist?limit=5&q=${URLEncoder.encode(name, "UTF-8")}", false)
                ?: return null
            val arr = JSONObject(String(txt, Charsets.UTF_8)).optJSONArray("data")
            var url = ""
            if (arr != null) {
                val want = flat(name)
                var first = ""
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val u = o.optString("picture_xl").ifEmpty { o.optString("picture_big") }
                    if (u.isEmpty() || u.contains("/images/artist//")) continue
                    if (first.isEmpty()) first = u
                    if (flat(o.optString("name")) == want) { url = u; break }
                }
                if (url.isEmpty()) url = first
            }
            if (url.isEmpty()) { none.writeText("1"); none.setLastModified(System.currentTimeMillis()); return null }
            val b = http(url, true) ?: return null
            img.writeBytes(b)
            img
        } catch (_: Throwable) { null }
    }
}
