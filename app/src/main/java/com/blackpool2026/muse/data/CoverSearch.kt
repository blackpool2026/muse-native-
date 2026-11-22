package com.blackpool2026.muse.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/** Una imagen candidata a portada: miniatura para el carrusel y la versión grande para guardar. */
data class CoverResult(val thumbUrl: String, val fullUrl: String, val label: String, val source: String) {
    val group: String
        get() = when (source) {
            "AniList" -> "Anime y manga"
            "TVMaze", "Cine" -> "Cine y series"
            "Steam" -> "Videojuegos"
            "iTunes", "Deezer" -> "Música"
            else -> "Imágenes"
        }
}

class CoverOutcome(val queries: List<String>, val results: List<CoverResult>)

/**
 * Búsqueda de portadas sin cuentas ni claves. Parte el título en trozos (personajes, series,
 * artistas) y busca cada uno en AniList (anime), Wikipedia, iTunes, Deezer y Wikimedia Commons.
 * También sabe obtener la imagen real a partir de enlaces de página (Pinterest, Google...).
 */
object CoverSearch {
    private const val UA_APP = "Muse/2.0 (reproductor de musica Android)"
    private const val UA_BROWSER =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    private val pool = Executors.newFixedThreadPool(12) { r -> Thread(r).apply { isDaemon = true } }
    private val thumbs = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun isOnline(ctx: Context): Boolean = try {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (_: Throwable) { true }

    // ───────────────────────── red ─────────────────────────
    private class Fetched(val bytes: ByteArray, val type: String, val finalUrl: String)

    private fun fetch(url: String, ua: String = UA_BROWSER, referer: String? = null, post: String? = null): Fetched {
        var cur = url
        repeat(7) {
            val c = URL(cur).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 8000; c.readTimeout = 12000
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", ua)
                c.setRequestProperty(
                    "Accept",
                    if (post != null) "application/json"
                    else "image/webp,image/png,image/jpeg,image/*;q=0.9,text/html;q=0.8,*/*;q=0.5"
                )
                c.setRequestProperty("Accept-Language", "es,en;q=0.8")
                if (referer != null) c.setRequestProperty("Referer", referer)
                if (post != null && cur == url) {
                    c.requestMethod = "POST"
                    c.doOutput = true
                    c.setRequestProperty("Content-Type", "application/json")
                    c.outputStream.use { it.write(post.toByteArray()) }
                }
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location") ?: throw IOException("redirección vacía")
                    cur = URL(URL(cur), loc).toString()
                    return@repeat
                }
                if (code !in 200..299) throw IOException("HTTP $code")
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16384)
                var total = 0
                c.inputStream.use { s ->
                    while (true) {
                        val n = s.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > 15 * 1024 * 1024) throw IOException("archivo demasiado grande")
                        out.write(buf, 0, n)
                    }
                }
                return Fetched(out.toByteArray(), (c.contentType ?: "").lowercase(), cur)
            } finally { c.disconnect() }
        }
        throw IOException("demasiadas redirecciones")
    }

    private fun text(url: String): String = String(fetch(url, UA_APP).bytes, Charsets.UTF_8)
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun isImage(f: Fetched): Boolean {
        if (f.type.startsWith("text/") || f.type.contains("json")) return false
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(f.bytes, 0, f.bytes.size, o)
        return o.outWidth > 0
    }

    // ───────────────────────── texto de búsqueda ─────────────────────────
    private val NOISE = setOf(
        "official", "oficial", "video", "vídeo", "lyrics", "lyric", "letra", "letras", "audio", "hd", "4k", "hq",
        "mv", "amv", "ft", "feat", "prod", "cover", "español", "espanol", "spanish", "latino", "version", "versión",
        "rap", "mp3", "m4a", "remix", "ost", "full"
    )
    private val BRACKETS = Regex("[\\(\\[\\{]([^\\)\\]\\}]*)[\\)\\]\\}]")
    private val SEPARATORS = Regex("\\s+[-–—]+\\s+|[_|/,;]+")
    private val VERSUS = Regex("(?i)\\s+(x|vs\\.?|y|&|and|con|feat\\.?|ft\\.?)\\s+")

    private fun cleanSegment(s: String): String =
        s.split(Regex("\\s+"))
            .map { it.trim('.', ',', ';', ':', '!', '?', '"', '\'', '*', '~', '|') }
            .filter { it.isNotBlank() && it.lowercase() !in NOISE && !it.matches(Regex("(?i)\\d{2,3}k")) }
            .joinToString(" ")

    private val ADULT = Regex(
        "(?i)(\\bsex|porn|xxx|nsfw|hentai|nud[eo]s?\\b|desnud|erotic|er[óo]tic|fetish|bdsm|onlyfans|milf|lewd|ecchi|\\br-?18\\b|18\\+|\\+18|\\badult)"
    )
    private val STOP = setOf(
        "with", "from", "that", "this", "your", "para", "pero", "como", "tiene", "sobre", "entre", "then",
        "when", "what", "have", "will", "into", "over", "under", "desde", "hasta", "cuando", "donde"
    )

    private fun isAdult(s: String) = ADULT.containsMatchIn(s)

    class QueryPlan(val all: List<String>, val primaryCount: Int)

    /**
     * Convierte un título como "Denji x Reze (Chainsaw Man) _ K-Boom_ _ Kballero(MP3_160K)" en varias
     * búsquedas: "Denji x Reze", "Chainsaw Man", "K-Boom", "Denji", "Reze"... y, aparte, en palabras sueltas
     * ("Hell of Fire" -> "Hell", "Fire") para encontrar imágenes relacionadas. Nunca busca términos para adultos.
     */
    fun buildPlan(raw: String, artist: String): QueryPlan {
        val t = raw.trim().replace(Regex("(?i)\\.(mp3|m4a|flac|wav|ogg|opus|aac)$"), "")
        if (t.isBlank()) return QueryPlan(emptyList(), 0)
        val inBrackets = BRACKETS.findAll(t).flatMap { it.groupValues[1].split(SEPARATORS).asSequence() }
            .map { cleanSegment(it) }.filter { it.length >= 3 }.toList()
        val main = t.replace(BRACKETS, " ").split(SEPARATORS).map { cleanSegment(it) }.filter { it.length >= 2 }

        val out = LinkedHashMap<String, String>()
        fun add(q: String) {
            val s = q.trim()
            if (s.length >= 3 && !isAdult(s)) out.putIfAbsent(s.lowercase(), s)
        }
        main.firstOrNull()?.let { add(it) }
        inBrackets.forEach { add(it) }
        main.drop(1).forEach { add(it) }
        (main + inBrackets).forEach { seg ->
            val parts = seg.split(VERSUS)
            if (parts.size > 1) parts.forEach { add(it) }
        }
        if (main.size > 1 && main.sumOf { it.split(" ").size } <= 6) add(main.joinToString(" "))
        val a = artist.trim()
        if (a.isNotEmpty() && a != UNKNOWN_ARTIST && !a.equals("<unknown>", true) && !t.contains(a, true)) add(a)
        val primary = out.values.take(6)

        val have = primary.map { it.lowercase() }.toMutableSet()
        val derived = ArrayList<String>()
        primary.flatMap { it.split(" ") }.forEach { w0 ->
            val w = w0.trim('-', '\'', '’')
            if (w.length >= 4 && w.all { it.isLetter() } && w.lowercase() !in STOP && have.add(w.lowercase())) derived.add(w)
        }
        return QueryPlan(primary + derived.take(6), primary.size)
    }

    fun buildQueries(raw: String, artist: String): List<String> = buildPlan(raw, artist).all

    /** La mejor búsqueda única, para abrir el navegador. */
    fun primaryQuery(raw: String, artist: String = ""): String =
        buildQueries(raw, artist).firstOrNull() ?: raw.trim()

    // ───────────────────────── fuentes ─────────────────────────
    private fun anilist(q: String): List<CoverResult> {
        val gql = "query(\$s:String){Page(perPage:10){characters(search:\$s){name{full} image{large}} " +
            "media(search:\$s, isAdult:false){title{romaji english} format countryOfOrigin coverImage{extraLarge large}}}}"
        val body = JSONObject().put("query", gql).put("variables", JSONObject().put("s", q)).toString()
        val page = JSONObject(String(fetch("https://graphql.anilist.co", UA_APP, post = body).bytes))
            .optJSONObject("data")?.optJSONObject("Page") ?: return emptyList()
        val chars = ArrayList<CoverResult>()
        val media = ArrayList<CoverResult>()
        page.optJSONArray("characters")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val img = o.optJSONObject("image")?.optString("large").orEmpty()
                if (img.isNotEmpty() && img != "null" && !img.contains("default")) chars.add(
                    CoverResult(img, img, o.optJSONObject("name")?.optString("full").orEmpty(), "AniList")
                )
            }
        }
        page.optJSONArray("media")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val ci = o.optJSONObject("coverImage")
                val full = ci?.optString("extraLarge").orEmpty().ifEmpty { ci?.optString("large").orEmpty() }
                val ti = o.optJSONObject("title")
                val name = ti?.optString("english").orEmpty().let { if (it.isEmpty() || it == "null") ti?.optString("romaji").orEmpty() else it }
                val fmt = o.optString("format")
                val kind = when {
                    fmt == "MANGA" || fmt == "ONE_SHOT" || fmt == "NOVEL" -> when (o.optString("countryOfOrigin")) {
                        "KR" -> " · manhwa"; "CN" -> " · manhua"; else -> " · manga"
                    }
                    else -> ""
                }
                if (full.isNotEmpty() && full != "null") media.add(CoverResult(ci?.optString("large").orEmpty().ifEmpty { full }, full, name + kind, "AniList"))
            }
        }
        val mixed = ArrayList<CoverResult>()
        for (i in 0 until maxOf(chars.size, media.size)) {
            media.getOrNull(i)?.let { mixed.add(it) }
            chars.getOrNull(i)?.let { mixed.add(it) }
        }
        return mixed
    }

    private fun wikipedia(lang: String, q: String): List<CoverResult> {
        val u = "https://$lang.wikipedia.org/w/api.php?action=query&format=json&generator=search&gsrnamespace=0" +
            "&gsrlimit=8&gsrsearch=${enc(q)}&prop=pageimages&piprop=thumbnail&pithumbsize=800"
        val pages = JSONObject(text(u)).optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
        val found = ArrayList<Triple<Int, String, String>>()
        pages.keys().forEach { k ->
            val p = pages.getJSONObject(k)
            val th = p.optJSONObject("thumbnail")?.optString("source").orEmpty()
            if (th.isNotEmpty()) found.add(Triple(p.optInt("index"), p.optString("title"), th))
        }
        return found.sortedBy { it.first }.map { CoverResult(it.third, it.third, it.second, "Wikipedia") }
    }

    private fun commons(q: String): List<CoverResult> {
        val u = "https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=search&gsrnamespace=6" +
            "&gsrlimit=15&gsrsearch=${enc("$q filetype:bitmap")}&prop=imageinfo&iiprop=url&iiurlwidth=600"
        val pages = JSONObject(text(u)).optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
        val out = ArrayList<CoverResult>()
        pages.keys().forEach { k ->
            val p = pages.getJSONObject(k)
            val th = p.optJSONArray("imageinfo")?.optJSONObject(0)?.optString("thumburl").orEmpty()
            if (th.isNotEmpty()) out.add(CoverResult(th, th, p.optString("title").removePrefix("File:"), "Commons"))
        }
        return out
    }

    private fun itunes(q: String, movies: Boolean = false): List<CoverResult> {
        val kind = if (movies) "media=movie&entity=movie" else "media=music&entity=song"
        val arr = JSONObject(text("https://itunes.apple.com/search?$kind&explicit=No&limit=30&term=${enc(q)}"))
            .optJSONArray("results") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val r = arr.getJSONObject(i)
            val u = r.optString("artworkUrl100")
            if (u.isEmpty()) null else CoverResult(
                u.replace("100x100bb", "300x300bb"), u.replace("100x100bb", "600x600bb"),
                if (movies) r.optString("trackName") else "${r.optString("trackName")} · ${r.optString("artistName")}",
                if (movies) "Cine" else "iTunes"
            )
        }
    }

    private fun tvmaze(q: String): List<CoverResult> {
        val arr = org.json.JSONArray(text("https://api.tvmaze.com/search/shows?q=${enc(q)}"))
        return (0 until arr.length()).mapNotNull { i ->
            val sh = arr.getJSONObject(i).optJSONObject("show") ?: return@mapNotNull null
            val im = sh.optJSONObject("image") ?: return@mapNotNull null
            val med = im.optString("medium")
            val big = im.optString("original").ifEmpty { med }
            if (med.isEmpty() || med == "null") null else CoverResult(med, big, sh.optString("name"), "TVMaze")
        }
    }

    private fun steam(q: String): List<CoverResult> {
        val items = JSONObject(text("https://store.steampowered.com/api/storesearch/?term=${enc(q)}&l=spanish&cc=us"))
            .optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { i ->
            val o = items.getJSONObject(i)
            val id = o.optLong("id")
            val tiny = o.optString("tiny_image")
            if (id <= 0 || !tiny.contains("/steam/apps/")) null else {
                val base = tiny.substringBefore("/steam/apps/") + "/steam/apps/$id/"
                CoverResult(base + "header.jpg", base + "library_600x900.jpg", o.optString("name"), "Steam")
            }
        }
    }

    private fun openverse(q: String): List<CoverResult> {
        val arr = JSONObject(text("https://api.openverse.org/v1/images/?q=${enc(q)}&page_size=20&mature=false"))
            .optJSONArray("results") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val th = o.optString("thumbnail").takeIf { it.isNotEmpty() && it != "null" }
            val full = o.optString("url").takeIf { it.isNotEmpty() && it != "null" }
            val a = th ?: full
            if (a == null) null else CoverResult(a, full ?: a, o.optString("title").ifEmpty { q }, "Openverse")
        }
    }

    private fun deezer(q: String): List<CoverResult> {
        val arr = JSONObject(text("https://api.deezer.com/search?limit=30&q=${enc(q)}")).optJSONArray("data") ?: return emptyList()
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

    /**
     * Busca todas las partes del título a la vez y mezcla los resultados (un poco de cada búsqueda
     * y de cada fuente, sin repetir imágenes). Lanza excepción solo si todo falla. Fuera del hilo principal.
     */
    fun search(raw: String, artist: String): CoverOutcome {
        val plan = buildPlan(raw, artist)
        val qs = plan.all
        if (qs.isEmpty()) return CoverOutcome(qs, emptyList())
        val tasks = ArrayList<Callable<List<CoverResult>?>>()
        fun task(f: () -> List<CoverResult>) {
            tasks.add(Callable<List<CoverResult>?> { try { f() } catch (_: Throwable) { null } })
        }
        var ov = 0
        qs.forEachIndexed { i, q ->
            if (i < plan.primaryCount) {
                task { anilist(q) }
                task { wikipedia("es", q) }
                if (i < 4) { task { wikipedia("en", q) }; task { tvmaze(q) }; task { steam(q) } }
                if (i < 3) { task { itunes(q) }; task { deezer(q) }; task { commons(q) } }
                if (i < 2) task { itunes(q, movies = true) }
            } else {
                // palabras sueltas: imágenes relacionadas con el tema
                task { wikipedia("en", q) }
                task { anilist(q) }
            }
            if (ov < 4 && (i < 2 || i >= plan.primaryCount)) { ov++; task { openverse(q) } }
        }
        val buckets = pool.invokeAll(tasks).map { f -> try { f.get() } catch (_: Throwable) { null } }
        if (buckets.all { it == null }) throw IOException("sin respuesta")
        val lists = buckets.filterNotNull()
        val seen = HashSet<String>()
        val merged = ArrayList<CoverResult>()
        var idx = 0
        while (merged.size < 400 && lists.any { idx < it.size }) {
            for (l in lists) l.getOrNull(idx)?.let { if (!isAdult(it.label) && seen.add(it.fullUrl)) merged.add(it) }
            idx++
        }
        return CoverOutcome(qs, merged)
    }

    // ───────────────────────── imágenes ─────────────────────────
    fun thumb(url: String): Bitmap? {
        thumbs.get(url)?.let { return it }
        return try {
            val f = fetch(url, referer = originOf(url))
            if (!isImage(f)) null else Covers.decodeBytes(f.bytes, 400)?.also { thumbs.put(url, it) }
        } catch (_: Throwable) { null }
    }

    private fun originOf(u: String): String? = try { URL(u).let { "${it.protocol}://${it.host}/" } } catch (_: Throwable) { null }

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("\\/", "/").replace("\\u002F", "/").replace("\\u0026", "&")

    /** Direcciones de imagen que aparecen en una página web, la mejor primero. */
    private fun pageImages(html: String, base: String): List<String> {
        val found = LinkedHashSet<String>()
        Regex("https:\\\\?/\\\\?/i\\.pinimg\\.com\\\\?/[A-Za-z0-9_./\\\\-]+?\\.(?:jpg|jpeg|png|webp)")
            .findAll(html).map { unescape(it.value) }.toList()
            .sortedBy { if (it.contains("/originals/")) 0 else if (it.contains("/736x/")) 1 else 2 }
            .take(3).forEach { found.add(it) }
        val metas = listOf(
            "<meta[^>]+(?:property|name)=[\"'](?:og:image(?::secure_url)?|twitter:image(?::src)?)[\"'][^>]*content=[\"']([^\"']+)[\"']",
            "<meta[^>]+content=[\"']([^\"']+)[\"'][^>]+(?:property|name)=[\"'](?:og:image(?::secure_url)?|twitter:image(?::src)?)[\"']",
            "<link[^>]+rel=[\"']image_src[\"'][^>]+href=[\"']([^\"']+)[\"']"
        )
        for (m in metas) Regex(m, RegexOption.IGNORE_CASE).findAll(html).forEach { found.add(unescape(it.groupValues[1])) }
        return found.mapNotNull { s -> try { URL(URL(base), s).toString() } catch (_: Throwable) { null } }.take(6)
    }

    /**
     * Obtiene los bytes de una imagen desde: un enlace directo, un enlace de página (Pinterest, etc.),
     * un enlace de Google Imágenes o una imagen "data:". Devuelve null si no se pudo. Fuera del hilo principal.
     */
    fun fetchImage(input: String, depth: Int = 0): ByteArray? {
        val u = input.trim()
        if (u.startsWith("data:image")) {
            return try { Base64.decode(u.substringAfter("base64,"), Base64.DEFAULT) } catch (_: Throwable) { null }
        }
        if (!u.startsWith("http")) return null
        try {
            val uri = Uri.parse(u)
            val host = uri.host.orEmpty()
            if (host.contains("google.") && depth < 3) {
                val inner = uri.getQueryParameter("imgurl") ?: if (uri.path == "/url") uri.getQueryParameter("url") else null
                if (inner != null) fetchImage(inner, depth + 1)?.let { return it }
            }
        } catch (_: Throwable) {}
        val f = try { fetch(u, referer = originOf(u)) } catch (_: Throwable) { return null }
        if (isImage(f)) return f.bytes
        if (depth >= 2) return null
        val html = String(f.bytes, Charsets.UTF_8)
        for (cand in pageImages(html, f.finalUrl)) {
            val b = try { fetch(cand, referer = f.finalUrl).takeIf { isImage(it) }?.bytes } catch (_: Throwable) { null }
            if (b != null) return b
        }
        return null
    }
}
