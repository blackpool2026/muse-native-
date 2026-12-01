package com.blackpool2026.muse.data

import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

/**
 * Orden aleatorio "inteligente": mezcla al azar, pero las canciones que no has oído hace tiempo
 * (o nunca) tienen mucha más probabilidad de salir pronto, y las que oíste hace poco quedan al
 * final. Además evita, cuando se puede, dos canciones seguidas del mismo artista.
 */
object SmartShuffle {

    /** Peso de una canción: crece con el tiempo desde que se escuchó; nunca escuchada = el mayor. */
    fun weight(lastPlayedMs: Long?, now: Long): Double {
        if (lastPlayedMs == null) return 8.0
        val hours = ((now - lastPlayedMs).coerceAtLeast(0L)) / 3_600_000.0
        return 0.15 + min(hours / 24.0, 14.0) * 0.5
    }

    /**
     * Devuelve una permutación de 0 until ids.size que empieza por [current]; el resto va en
     * orden aleatorio ponderado por [weight].
     */
    fun order(
        ids: LongArray, artists: Array<String>, current: Int,
        lastPlayed: Map<Long, Long>, now: Long = System.currentTimeMillis(), rnd: Random = Random.Default
    ): IntArray {
        val n = ids.size
        if (n == 0) return IntArray(0)
        val cur = current.coerceIn(0, n - 1)
        // Clave de Efraimidis-Spirakis: u^(1/peso); ordenar de mayor a menor da una mezcla ponderada.
        val keyed = ArrayList<Pair<Int, Double>>(n)
        for (i in 0 until n) {
            if (i == cur) continue
            val w = weight(lastPlayed[ids[i]], now)
            val u = rnd.nextDouble().coerceAtLeast(1e-12)
            keyed.add(i to u.pow(1.0 / w))
        }
        keyed.sortByDescending { it.second }
        val seq = IntArray(keyed.size) { keyed[it].first }
        spreadArtists(seq, artists, artists[cur])
        val out = IntArray(n)
        out[0] = cur
        for (i in seq.indices) out[i + 1] = seq[i]
        return out
    }

    private fun same(a: String, b: String) =
        a.isNotEmpty() && a != UNKNOWN_ARTIST && a.equals(b, ignoreCase = true)

    /** Si dos seguidas son del mismo artista, cambia la segunda por una cercana de otro artista. */
    private fun spreadArtists(seq: IntArray, artists: Array<String>, first: String) {
        for (i in seq.indices) {
            val prev = if (i == 0) first else artists[seq[i - 1]]
            if (!same(artists[seq[i]], prev)) continue
            val limit = min(seq.size - 1, i + 30)
            for (j in i + 1..limit) {
                if (!same(artists[seq[j]], prev)) {
                    val t = seq[i]; seq[i] = seq[j]; seq[j] = t
                    break
                }
            }
        }
    }
}
