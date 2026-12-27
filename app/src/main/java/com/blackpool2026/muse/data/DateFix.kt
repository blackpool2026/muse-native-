package com.blackpool2026.muse.data

import android.content.Context
import org.json.JSONObject
import java.io.File

/** Fechas de "agregada" recibidas de la PC (o puestas a mano). Mandan sobre el sello y MediaStore. Segundos. */
object DateFix {
    @Volatile private var map: Map<String, Long> = emptyMap()
    @Volatile private var loaded = false

    fun key(s: Song) = "${s.path}|${s.size}"

    @Synchronized fun ensureLoaded(ctx: Context) {
        if (loaded) return
        loaded = true
        try {
            val f = File(ctx.filesDir, "date-fix.json")
            if (f.exists()) {
                val o = JSONObject(f.readText())
                val m = HashMap<String, Long>()
                for (k in o.keys()) m[k] = o.optLong(k, 0L)
                map = m
            }
        } catch (_: Throwable) {}
    }

    fun dateOf(s: Song): Long? = map[key(s)]?.takeIf { it > 0 }

    @Synchronized fun set(ctx: Context, items: Map<Song, Long>) {
        ensureLoaded(ctx)
        val cur = HashMap(map)
        for ((s, d) in items) cur[key(s)] = d
        map = cur
        try {
            val o = JSONObject()
            for ((k, v) in cur) o.put(k, v)
            File(ctx.filesDir, "date-fix.json").writeText(o.toString())
        } catch (_: Throwable) {}
    }
}
