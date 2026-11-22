package com.blackpool2026.muse.data

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.LruCache
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Una imagen candidata a portada: miniatura para el carrusel y la versión grande para guardar. */
data class CoverResult(val thumbUrl: String, val fullUrl: String, val label: String, val source: String)

/**
 * Búsqueda de portadas en internet sin cuentas ni claves:
 * iTunes y Deezer (música comercial) y Wikimedia Commons (imágenes libres de cualquier tema).
 */
object CoverSearch {
    private const val UA = "Muse/2.0 (reproductor de musica Android)"
    private val thumbs = object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun isOnline(ctx: Context): Boolean = try {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (_: Throwable) { true }

    /** Texto de búsqueda a partir del título y el artista, sin etiquetas como (Official Video) o [Letra]. */
    fun cleanQuery(title: String, artist: String): String {
        var t = title.substringBeforeLast('.', title)
        t = t.replace(Regex("[\\(\\[\\{][^\\)\\]\\}]*[\\)\\]\\}]"), " ")
        t = t.replace(Regex("(?i)\\b(official|video|oficial|lyrics?|letra|audio|hd|4k|hq|mv|ft\\.?|feat\\.?|prod\\.?)\\b"), " ")
        t = t.replace(Regex("[_\\-]+"), " ").replace(Regex("\\s+"), " ").trim()
        val a = if (artist.isBlank() || artist == UNKNOWN_ARTIST || artist.equals("<unknown>", true)) "" else artist
        return if (a.isNotEmpty() && !t.contains(a, true)) "$a $t".trim() else t
    }

    private fun get(url: String): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10000; c.readTimeout = 15000
        c.setRequestProperty("User-Agent", UA)
        c.instanceFollowRedirects = true
        try {
            if (c.responseCode !in 200..299) throw java.io.IOException("HTTP ${c.responseCode}")
            return c.inputStream.use { it.readBytes() }
        } finally { c.disconnect() }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun itunes(q: String): List<CoverResult> {
        val o = JSONObject(String(get("https://itunes.apple.com/search?media=music&entity=song&limit=50&term=${enc(q)}")))
        val arr: JSONArray = o.optJSONArray("results") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val r = arr.getJSONObject(i)
            val u = r.optString("artworkUrl100")
            if (u.isEmpty()) null else CoverResult(
                u.replace("100x100bb", "300x300bb"), u.replace("100x100bb", "600x600bb"),
                "${r.optString("trackName")} · ${r.optString("artistName")}", "iTunes"
            )
        }
    }

    private fun deezer(q: String): List<CoverResult> {
        val o = JSONObject(String(get("https://api.deezer.com/search?limit=50&q=${enc(q)}")))
        val arr = o.optJSONArray("data") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val r = arr.getJSONObject(i)
            val al = r.optJSONObject("album") ?: return@mapNotNull null
            val full = al.optString("cover_xl").ifEmpty { al.optString("cover_big") }
            if (full.isEmpty()) null else CoverResult(
                al.optString("cover_medium").ifEmpty { full }, full,
                "${r.optString("title")} · ${r.optJSONObject("artist")?.optString("name").orEmpty()}", "Deezer"
            )
        }
    }

    private fun commons(q: String): List<CoverResult> {
        val u = "https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=search&gsrnamespace=6" +
            "&gsrlimit=20&gsrsearch=${enc("$q filetype:bitmap")}&prop=imageinfo&iiprop=url&iiurlwidth=600"
        val pages = JSONObject(String(get(u))).optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
        val out = ArrayList<CoverResult>()
        pages.keys().forEach { k ->
            val info = pages.getJSONObject(k).optJSONArray("imageinfo")?.optJSONObject(0)
            val th = info?.optString("thumburl").orEmpty()
            if (th.isNotEmpty()) out.add(
                CoverResult(th, th, pages.getJSONObject(k).optString("title").removePrefix("File:"), "Wikimedia")
            )
        }
        return out
    }

    /**
     * Devuelve todos los resultados juntos (sin repetir la misma imagen): primero música
     * (iTunes y Deezer alternados) y después imágenes libres. La pantalla los muestra de 8 en 8.
     * Lanza excepción solo si fallan todas las fuentes. Ejecutar fuera del hilo principal.
     */
    fun search(query: String): List<CoverResult> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        var ok = 0
        fun <T> safe(f: () -> List<T>): List<T> = try { f().also { ok++ } } catch (_: Throwable) { emptyList() }
        val a = safe { itunes(q) }
        val b = safe { deezer(q) }
        val c = safe { commons(q) }
        if (ok == 0) throw java.io.IOException("sin respuesta")
        val mixed = ArrayList<CoverResult>()
        for (i in 0 until maxOf(a.size, b.size)) {
            a.getOrNull(i)?.let { mixed.add(it) }
            b.getOrNull(i)?.let { mixed.add(it) }
        }
        mixed.addAll(c)
        val seen = HashSet<String>()
        return mixed.filter { seen.add(it.fullUrl) }
    }

    fun thumb(url: String): Bitmap? {
        thumbs.get(url)?.let { return it }
        return try {
            Covers.decodeBytes(get(url), 400)?.also { thumbs.put(url, it) }
        } catch (_: Throwable) { null }
    }

    /** Descarga la imagen completa (máx. 12 MB). Ejecutar fuera del hilo principal. */
    fun download(url: String): ByteArray? = try {
        val b = get(url.trim())
        if (b.size > 12 * 1024 * 1024) null else b
    } catch (_: Throwable) { null }
}
