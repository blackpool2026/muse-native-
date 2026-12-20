package com.blackpool2026.muse.data

/** Busca canciones repetidas: mismo título (sin símbolos ni mayúsculas) y duración casi igual. */
object Duplicates {
    private fun key(s: Song): String = norm(s.title).filter { it.isLetterOrDigit() }

    fun find(songs: List<Song>): List<List<Song>> {
        val out = ArrayList<List<Song>>()
        for ((k, g) in songs.groupBy { key(it) }) {
            if (k.length < 2 || g.size < 2) continue
            val sorted = g.sortedBy { it.durationMs }
            var cur = ArrayList<Song>()
            for (s in sorted) {
                if (cur.isNotEmpty() && s.durationMs - cur.last().durationMs > 3000) {
                    if (cur.size > 1) out.add(cur)
                    cur = ArrayList()
                }
                cur.add(s)
            }
            if (cur.size > 1) out.add(cur)
        }
        return out.map { grp -> grp.sortedWith(compareByDescending<Song> { it.size }.thenBy { it.dateAdded }) }
            .sortedBy { norm(it[0].title) }
    }

    /** La que se conserva por defecto: la de mayor tamaño (mejor calidad); el resto se marca para borrar. */
    fun defaultMarked(groups: List<List<Song>>): Set<Long> = groups.flatMap { it.drop(1) }.mapTo(HashSet()) { it.id }
}
