package com.blackpool2026.muse.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blackpool2026.muse.MuseViewModel
import com.blackpool2026.muse.Route
import com.blackpool2026.muse.data.Song
import com.blackpool2026.muse.data.Store
import com.blackpool2026.muse.data.UNKNOWN_ARTIST
import com.blackpool2026.muse.data.plural
import com.blackpool2026.muse.player.PlayerUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar

private class DiscoverData(
    val top: List<Song>, val recent: List<Song>, val rediscover: List<Song>,
    val mixes: List<Pair<String, List<Song>>>
)

private fun buildDiscover(vm: MuseViewModel, day: Long): DiscoverData {
    val songs = vm.songs
    val plays = vm.plays
    val last = Store.lastPlayed
    val now = System.currentTimeMillis()
    val top = songs.filter { (plays[it.id] ?: 0) > 0 }.sortedByDescending { plays[it.id] ?: 0 }.take(20)
    val recent = songs.sortedByDescending { it.dateAdded }.take(20)
    val old = 30L * 24 * 3600 * 1000
    val pool = songs.filter { s -> val l = last[s.id]; (plays[s.id] ?: 0) == 0 || (l != null && now - l > old) }
    val rediscover = pool.shuffled(java.util.Random(day)).take(20)
    val mixes = vm.artists.filter { it.name != UNKNOWN_ARTIST && it.songs.size >= 3 }
        .sortedByDescending { a -> a.songs.sumOf { plays[it.id] ?: 0 } * 1000L + a.songs.size }
        .take(6).map { it.name to it.songs }
    return DiscoverData(top, recent, rediscover, mixes)
}

/** Pantalla de inicio: lo que escuchas, lo nuevo y cosas para redescubrir. */
@Composable
fun DiscoverScreen(vm: MuseViewModel, ui: PlayerUi) {
    val t = LocalMuse.current
    if (vm.songs.isEmpty()) { LibraryEmpty(vm); return }
    val day = remember { System.currentTimeMillis() / 86_400_000L }
    val d = remember(vm.songs, vm.plays) { buildDiscover(vm, day) }
    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val greeting = if (hour < 12) "Buenos días" else if (hour < 20) "Buenas tardes" else "Buenas noches"
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                MText(greeting, 28, FontWeight.Bold)
                MText("${plural(vm.songs.size, "canción", "canciones")} en tu biblioteca", 13, color = t.textDim)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton("Reproducir algo", I.Play, { vm.playShuffle(vm.songs) })
                    ActionButton("Mezcla inteligente", I.Spark, { vm.mix("smart") }, filled = false)
                }
            }
        }
        item { ResumeCard(vm, ui) }
        if (vm.unstampedCount > 0 && !vm.stampBannerHidden) item { StampBanner(vm) }
        item { SongCarousel(vm, "Lo más escuchado", d.top) }
        item { SongCarousel(vm, "Redescubre", d.rediscover) }
        item { SongCarousel(vm, "Añadidas recientemente", d.recent) }
        if (d.mixes.isNotEmpty()) item {
            Column {
                SectionTitle("Mezclas para ti")
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(d.mixes, key = { _, m -> m.first }) { _, m ->
                        val shape = RoundedCornerShape(20.dp)
                        Box(Modifier.size(170.dp).clip(shape).clickable { vm.playShuffle(m.second) }) {
                            CoverImage(m.second.first(), 170.dp, shape = shape)
                            Box(
                                Modifier.fillMaxSize().background(
                                    Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))
                                )
                            )
                            Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
                                Text("Mezcla de", color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp)
                                Text(m.first, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SongCarousel(vm: MuseViewModel, title: String, list: List<Song>) {
    if (list.isEmpty()) return
    val t = LocalMuse.current
    Column {
        SectionTitle(title)
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(list, key = { _, s -> s.id }) { i, s ->
                Column(Modifier.width(140.dp).clip(RoundedCornerShape(16.dp)).clickable { vm.play(list, i) }) {
                    CoverImage(s, 140.dp, shape = RoundedCornerShape(16.dp))
                    MText(s.title, 13, FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                    MText(s.artist, 11, color = t.textDim)
                }
            }
        }
    }
}

/** Invita a guardar la fecha dentro de los MP3 que aún no tienen sello de Muse. */
@Composable
fun StampBanner(vm: MuseViewModel) {
    val t = LocalMuse.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp)).background(t.card).border(1.dp, t.stroke, RoundedCornerShape(16.dp))
            .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            MText("${plural(vm.unstampedCount, "canción", "canciones")} sin sello", 14, FontWeight.SemiBold)
            MText("Guarda su fecha de llegada dentro del archivo para no perderla al copiarla a otro dispositivo.", 12, color = t.textDim, maxLines = 3)
        }
        Spacer(Modifier.width(8.dp))
        ActionButton("Sellar", I.Check, { vm.stampSongs() })
        Box(Modifier.clip(CircleShape).clickable { vm.stampBannerHidden = true }.padding(8.dp)) { Ic(I.Close, t.textDim, 18.dp) }
    }
}

/** Cabecera de la pantalla de un artista: foto, estadísticas, canciones populares y álbumes. */
@Composable
fun ArtistHeader(vm: MuseViewModel, name: String, songs: List<Song>) {
    val t = LocalMuse.current
    var photo by remember(name) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(name, vm.settings.artistPhotos) {
        val f = vm.artistPhoto(name)
        if (f != null) photo = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(f.path)?.asImageBitmap() }
    }
    val plays = vm.plays
    val total = songs.sumOf { plays[it.id] ?: 0 }
    val albumKeys = songs.map { it.albumKey }.distinct()
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(250.dp)) {
            val p = photo
            if (p != null) Image(p, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else FullCover(songs.firstOrNull(), Modifier.fillMaxSize())
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.2f), 0.4f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.9f))
                )
            )
            Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                Text(name, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    "${plural(songs.size, "canción", "canciones")} · ${plural(albumKeys.size, "álbum", "álbumes")}" +
                        (if (total > 0) " · ${plural(total, "reproducción", "reproducciones")}" else ""),
                    color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp
                )
            }
        }
        ActionRow(vm, songs)
        val top = songs.sortedByDescending { plays[it.id] ?: 0 }.take(5)
        if (top.isNotEmpty()) {
            SectionTitle("Populares")
            top.forEachIndexed { i, s ->
                Row(
                    Modifier.fillMaxWidth().clickable { vm.play(top, i) }.padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MText("${i + 1}", 14, FontWeight.Bold, t.textDim, Modifier.width(22.dp))
                    CoverImage(s, 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        MText(s.title, 15, FontWeight.Medium)
                        MText(s.album, 12, color = t.textDim)
                    }
                    val n = plays[s.id] ?: 0
                    if (n > 0) MText(plural(n, "vez", "veces"), 12, color = t.textDim)
                }
            }
        }
        val albums = albumKeys.mapNotNull { k -> vm.albums.firstOrNull { it.key == k } }
        if (albums.size > 1) {
            SectionTitle("Álbumes")
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                itemsIndexed(albums, key = { _, a -> a.key }) { _, a ->
                    Column(Modifier.width(120.dp).clip(RoundedCornerShape(14.dp)).clickable { vm.push(Route.Album(a.key)) }) {
                        CoverImage(a.songs.first(), 120.dp, shape = RoundedCornerShape(14.dp))
                        MText(a.name, 12, FontWeight.SemiBold, modifier = Modifier.padding(top = 5.dp))
                        MText(plural(a.songs.size, "canción", "canciones"), 11, color = t.textDim)
                    }
                }
            }
        }
        SectionTitle("Todas las canciones")
    }
}
