package com.blackpool2026.muse.data

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * Sello de Muse: cada MP3 lleva dentro (etiqueta ID3 MUSE_ADDED) la fecha en que entró a la biblioteca.
 * Aquí se guarda lo leído de cada archivo (clave ruta|tamaño; 0 = sin sello) para no releerlo siempre.
 */
object Stamps {
    @Volatile private var map: Map<String, Long> = emptyMap()
    @Volatile private var loaded = false

    fun key(s: Song) = "${s.path}|${s.size}"

    @Synchronized fun ensureLoaded(ctx: Context) {
        if (loaded) return
        loaded = true
        try {
            val f = File(ctx.filesDir, "stamps.json")
            if (f.exists()) {
                val o = JSONObject(f.readText())
                val m = HashMap<String, Long>()
                for (k in o.keys()) m[k] = o.optLong(k, 0L)
                map = m
            }
        } catch (_: Throwable) {}
    }

    /** Fecha del sello en segundos, o null si la canción no tiene. */
    fun dateOf(s: Song): Long? = map[key(s)]?.takeIf { it > 0 }

    /** MP3 que se leyeron y no traen sello. */
    fun unstamped(all: List<Song>): List<Song> =
        all.filter { TagWriter.isMp3(it) && map[key(it)] == 0L }

    /** Lee el sello de los MP3 que aún no se habían revisado. Devuelve true si apareció algún sello nuevo. Bloqueante. */
    @Synchronized fun readNew(ctx: Context, all: List<Song>): Boolean {
        ensureLoaded(ctx)
        val cur = HashMap(map)
        var found = false
        var changed = false
        for (s in all) {
            if (!TagWriter.isMp3(s)) continue
            val k = key(s)
            if (cur.containsKey(k)) continue
            val d = try { ctx.contentResolver.openInputStream(s.uri)?.use { Id3.readStamp(it) } } catch (_: Throwable) { null }
            cur[k] = d ?: 0L
            changed = true
            if (d != null) found = true
        }
        // olvida archivos que ya no existen
        val live = all.mapTo(HashSet()) { key(it) }
        if (cur.keys.retainAll(live)) changed = true
        if (changed) {
            map = cur
            try {
                val o = JSONObject()
                for ((k, v) in cur) o.put(k, v)
                File(ctx.filesDir, "stamps.json").writeText(o.toString())
            } catch (_: Throwable) {}
        }
        return found
    }
}
