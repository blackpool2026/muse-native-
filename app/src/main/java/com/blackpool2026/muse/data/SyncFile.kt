package com.blackpool2026.muse.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Archivo muse-sync.json: lo que NO viaja dentro de los MP3 (favoritas, listas, artistas asignados).
 * Formato compartido con Muse para Windows. Cada canción se identifica por su sello (MUSE_ID) o,
 * si no lo tiene, por su título normalizado ("fp:titulo").
 */
object SyncFile {
    fun fp(title: String): String? {
        val n = norm(title).filter { it.isLetterOrDigit() }
        return if (n.isEmpty()) null else "fp:$n"
    }

    fun sidOf(s: Song): String? = Stamps.idOf(s) ?: fp(s.title)

    class Result(var favs: Int = 0, var lists: Int = 0, var artists: Int = 0, var missing: Int = 0)

    fun export(songs: List<Song>, favorites: Set<Long>, playlists: List<Playlist>): String {
        val byId = songs.associateBy { it.id }
        val o = JSONObject()
        o.put("muse", 1).put("from", "android").put("time", System.currentTimeMillis() / 1000)
        val fav = JSONArray()
        favorites.mapNotNull { byId[it]?.let(::sidOf) }.distinct().forEach { fav.put(it) }
        o.put("favorites", fav)
        val pl = JSONArray()
        for (p in playlists) {
            val a = JSONArray()
            p.ids.mapNotNull { byId[it]?.let(::sidOf) }.forEach { a.put(it) }
            pl.put(JSONObject().put("name", p.name).put("songs", a))
        }
        o.put("playlists", pl)
        val ar = JSONObject()
        for (s in songs) {
            val a = ArtistFix.artistOf(s) ?: continue
            val id = sidOf(s) ?: continue
            ar.put(id, a)
        }
        o.put("artists", ar)
        return o.toString()
    }

    /** Une lo recibido con lo que ya hay. Nunca borra nada. Devuelve null si el archivo no es de Muse. */
    fun merge(text: String, songs: List<Song>, apply: (favs: Set<Long>, lists: List<Pair<String, List<Long>>>, artists: Map<Long, String>) -> Unit): Result? {
        val o = try { JSONObject(text) } catch (_: Throwable) { return null }
        if (o.optInt("muse", 0) != 1) return null
        val bySid = HashMap<String, MutableList<Song>>()
        for (s in songs) { sidOf(s)?.let { bySid.getOrPut(it) { ArrayList() }.add(s) } }
        val r = Result()
        fun find(sid: String): List<Song> = bySid[sid] ?: emptyList()
        val favs = HashSet<Long>()
        o.optJSONArray("favorites")?.let { a ->
            for (i in 0 until a.length()) {
                val f = find(a.optString(i))
                if (f.isEmpty()) r.missing++ else f.forEach { favs.add(it.id) }
            }
        }
        val lists = ArrayList<Pair<String, List<Long>>>()
        o.optJSONArray("playlists")?.let { a ->
            for (i in 0 until a.length()) {
                val p = a.optJSONObject(i) ?: continue
                val name = p.optString("name").trim()
                if (name.isEmpty()) continue
                val ids = ArrayList<Long>()
                p.optJSONArray("songs")?.let { sa ->
                    for (j in 0 until sa.length()) {
                        val f = find(sa.optString(j))
                        if (f.isEmpty()) r.missing++ else ids.add(f[0].id)
                    }
                }
                lists.add(name to ids)
            }
        }
        val arts = HashMap<Long, String>()
        o.optJSONObject("artists")?.let { ao ->
            for (k in ao.keys()) {
                val name = ao.optString(k).trim()
                if (name.isEmpty()) continue
                val f = find(k).filter { it.artist == UNKNOWN_ARTIST }
                f.forEach { arts[it.id] = name }
            }
        }
        apply(favs, lists, arts)
        r.favs = favs.size; r.lists = lists.size; r.artists = arts.size
        return r
    }
}
