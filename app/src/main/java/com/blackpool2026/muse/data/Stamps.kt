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
    @Volatile private var ids: Map<String, String> = emptyMap()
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
            val fi = File(ctx.filesDir, "stamp-ids.json")
            if (fi.exists()) {
                val o = JSONObject(fi.readText())
                val m = HashMap<String, String>()
                for (k in o.keys()) m[k] = o.optString(k, "")
                ids = m
            }
        } catch (_: Throwable) {}
    }

    /** Identificador (MUSE_ID) del sello, o null. */
    fun idOf(s: Song): String? = ids[key(s)]?.takeIf { it.isNotBlank() }

    /** Fecha del sello en segundos, o null si la canción no tiene. */
    fun dateOf(s: Song): Long? = map[key(s)]?.takeIf { it > 0 }

    /** MP3 que se leyeron y no traen sello. */
    fun unstamped(all: List<Song>): List<Song> =
        all.filter { TagWriter.isMp3(it) && map[key(it)] == 0L }

    /** Lee el sello de los MP3 que aún no se habían revisado. Devuelve true si apareció algún sello nuevo. Bloqueante. */
    @Synchronized fun readNew(ctx: Context, all: List<Song>): Boolean {
        ensureLoaded(ctx)
        val cur = HashMap(map)
        val curIds = HashMap(ids)
        var found = false
        var changed = false
        for (s in all) {
            if (!TagWriter.isMp3(s)) continue
            val k = key(s)
            // ya revisado; solo se vuelve a leer si tenía fecha pero aún no se había guardado su identificador
            if (cur.containsKey(k) && (cur[k] == 0L || curIds.containsKey(k))) continue
            val r = try { ctx.contentResolver.openInputStream(s.uri)?.use { Id3.readStampFull(it) } } catch (_: Throwable) { null }
            cur[k] = r?.first ?: 0L
            curIds[k] = r?.second ?: ""
            changed = true
            if (r?.first != null) found = true
        }
        // olvida archivos que ya no existen
        val live = all.mapTo(HashSet()) { key(it) }
        if (cur.keys.retainAll(live)) changed = true
        if (curIds.keys.retainAll(live)) changed = true
        if (changed) {
            map = cur
            ids = curIds
            try {
                val o = JSONObject()
                for ((k, v) in cur) o.put(k, v)
                File(ctx.filesDir, "stamps.json").writeText(o.toString())
                val oi = JSONObject()
                for ((k, v) in curIds) oi.put(k, v)
                File(ctx.filesDir, "stamp-ids.json").writeText(oi.toString())
            } catch (_: Throwable) {}
        }
        return found
    }
}
