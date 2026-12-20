package com.blackpool2026.muse.data

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * Artistas puestos a mano por el usuario (por ejemplo a canciones "Artista desconocido").
 * Se guarda en Muse (clave ruta|tamaño) y manda sobre lo que diga MediaStore.
 */
object ArtistFix {
    @Volatile private var map: Map<String, String> = emptyMap()
    @Volatile private var loaded = false

    fun key(s: Song) = "${s.path}|${s.size}"

    @Synchronized fun ensureLoaded(ctx: Context) {
        if (loaded) return
        loaded = true
        try {
            val f = File(ctx.filesDir, "artist-fix.json")
            if (f.exists()) {
                val o = JSONObject(f.readText())
                val m = HashMap<String, String>()
                for (k in o.keys()) m[k] = o.optString(k, "")
                map = m
            }
        } catch (_: Throwable) {}
    }

    fun artistOf(s: Song): String? = map[key(s)]?.takeIf { it.isNotBlank() }

    @Synchronized fun set(ctx: Context, songs: List<Song>, artist: String) {
        ensureLoaded(ctx)
        val cur = HashMap(map)
        for (s in songs) cur[key(s)] = artist.trim()
        map = cur
        try {
            val o = JSONObject()
            for ((k, v) in cur) o.put(k, v)
            File(ctx.filesDir, "artist-fix.json").writeText(o.toString())
        } catch (_: Throwable) {}
    }
}
