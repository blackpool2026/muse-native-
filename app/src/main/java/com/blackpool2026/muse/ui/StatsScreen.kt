package com.blackpool2026.muse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.blackpool2026.muse.MuseViewModel
import com.blackpool2026.muse.data.Song

private fun hours(ms: Long): String {
    val totalMin = ms / 60_000L
    val h = totalMin / 60
    val m = totalMin % 60
    return if (h > 0) "${h} h ${m} min" else "${m} min"
}

private class StatsData(
    val totalPlays: Int, val listenedMs: Long, val libMs: Long,
    val topSongs: List<Pair<Song, Int>>, val topArtists: List<Pair<String, Int>>,
    val topAlbums: List<Pair<String, Int>>, val neverPlayed: Int
)

@Composable
private fun StatCard(value: String, label: String, modifier: Modifier = Modifier) {
    val t = LocalMuse.current
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(t.card)
            .border(1.dp, t.stroke, RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 14.dp)
    ) {
        MText(value, 20, FontWeight.Bold, t.accent)
        Spacer(Modifier.height(2.dp))
        MText(label, 12, color = t.textDim, maxLines = 2)
    }
}

@Composable
private fun RankRow(pos: Int, song: Song?, title: String, sub: String, count: Int) {
    val t = LocalMuse.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        MText("$pos", 16, FontWeight.Bold, if (pos == 1) t.accent else t.textDim, Modifier.width(28.dp))
        if (song != null) {
            CoverImage(song, 44.dp)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            MText(title, 14, FontWeight.Medium)
            if (sub.isNotBlank()) MText(sub, 12, color = t.textDim)
        }
        MText(if (count == 1) "1 vez" else "$count veces", 12, FontWeight.SemiBold, t.accent)
    }
}

/** "Tu resumen": cuánta música tienes, cuánto has escuchado y qué es lo que más suena. */
@Composable
fun StatsScreen(vm: MuseViewModel) {
    val t = LocalMuse.current
    val data = remember(vm.songs, vm.plays, vm.favorites, vm.playlists) {
        val plays = vm.plays
        val byId = vm.songs.associateBy { it.id }
        var totalPlays = 0
        var listenedMs = 0L
        val artistPlays = HashMap<String, Int>()
        val albumPlays = HashMap<String, Int>()
        for ((id, n) in plays) {
            val song = byId[id] ?: continue
            totalPlays += n
            listenedMs += song.durationMs * n
            artistPlays[song.artist] = (artistPlays[song.artist] ?: 0) + n
            albumPlays[song.album] = (albumPlays[song.album] ?: 0) + n
        }
        val topSongs = plays.entries.filter { byId.containsKey(it.key) && it.value > 0 }
            .sortedByDescending { it.value }.take(10).map { byId.getValue(it.key) to it.value }
        StatsData(
            totalPlays, listenedMs, vm.songs.sumOf { it.durationMs }, topSongs,
            artistPlays.entries.sortedByDescending { it.value }.take(5).map { it.key to it.value },
            albumPlays.entries.sortedByDescending { it.value }.take(5).map { it.key to it.value },
            vm.songs.count { (plays[it.id] ?: 0) == 0 }
        )
    }
    val topSongs = data.topSongs
    val topArtists = data.topArtists
    val topAlbums = data.topAlbums

    Column(Modifier.fillMaxSize()) {
        TopBar("Tu resumen", { vm.pop() })
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatCard("${vm.songs.size}", "canciones en tu biblioteca", Modifier.weight(1f))
                        StatCard(hours(data.libMs), "de música guardada", Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatCard("${data.totalPlays}", "reproducciones en total", Modifier.weight(1f))
                        StatCard(hours(data.listenedMs), "escuchadas en Muse", Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatCard("${vm.favorites.size}", "favoritas", Modifier.weight(1f))
                        StatCard("${data.neverPlayed}", "aún sin escuchar", Modifier.weight(1f))
                    }
                }
            }
            item { BatteryCard() }
            if (topSongs.isEmpty()) {
                item {
                    MText(
                        "Todavía no hay datos. Escucha música (más de 15 segundos por canción) y aquí verás tus favoritas del momento.",
                        14, color = t.textDim, modifier = Modifier.padding(16.dp), maxLines = 5
                    )
                }
            } else {
                item { SectionTitle("Canciones más escuchadas") }
                topSongs.forEachIndexed { i, (s, n) ->
                    item(key = "song${s.id}") { RankRow(i + 1, s, s.title, s.artist, n) }
                }
                item { SectionTitle("Artistas favoritos") }
                topArtists.forEachIndexed { i, e ->
                    item(key = "artist$i") { RankRow(i + 1, null, e.first, "", e.second) }
                }
                item { SectionTitle("Álbumes más escuchados") }
                topAlbums.forEachIndexed { i, e ->
                    item(key = "album$i") { RankRow(i + 1, null, e.first, "", e.second) }
                }
            }
        }
    }
}


@Composable
private fun BatteryCard() {
    val t = LocalMuse.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val rate = remember { com.blackpool2026.muse.player.BatteryStats.ratePerHour(ctx) }
    val hrs = remember { com.blackpool2026.muse.player.BatteryStats.measuredHours(ctx) }
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth()
            .clip(RoundedCornerShape(16.dp)).background(t.card)
            .border(1.dp, t.stroke, RoundedCornerShape(16.dp)).padding(14.dp)
    ) {
        MText("Consumo de batería", 15, FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        if (rate == null) {
            MText(
                "Midiendo… Muse calcula su consumo comparando la batería al empezar y al pausar (sesiones de más de 15 min, sin cargador). " +
                    "Llevas %.1f h medidas; hacen falta unos 45 min.".format(hrs),
                13, color = t.textDim, maxLines = 6
            )
        } else {
            val verdict = when { rate < 3f -> "Bajo"; rate < 6f -> "Normal"; else -> "Alto" }
            MText("%.1f %% por hora · %s".format(rate, verdict), 20, FontWeight.Bold, t.accent)
            Spacer(Modifier.height(4.dp))
            MText(
                if (rate < 6f) "Muse gasta poca batería. Ya ahorra solo: el reloj interno se frena con la pantalla apagada o en pausa y la barra de progreso no se actualiza en segundo plano."
                else "Es un consumo alto. Baja la amplificación (+30 dB trabaja más el procesador), apaga el control por voz manos libres y mantén la pantalla apagada mientras suena.",
                13, color = t.textDim, maxLines = 6
            )
        }
    }
}
