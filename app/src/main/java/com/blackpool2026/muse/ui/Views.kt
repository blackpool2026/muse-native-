package com.blackpool2026.muse.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed as staggeredItemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.blackpool2026.muse.MuseViewModel
import com.blackpool2026.muse.data.Song
import com.blackpool2026.muse.data.fmtTime
import com.blackpool2026.muse.player.PlayerUi
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Estilos de vista de la lista de canciones (el número se guarda en Ajustes.viewMode). */
val VIEW_NAMES = listOf("Lista", "Cuadrícula", "Mosaico", "Galería", "Círculos", "Compacta", "Estantes", "Destacada", "Revista", "Bento")

/** Vistas alternativas (2 en adelante). Las dos primeras, lista y cuadrícula, siguen en SongListView. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AltSongViews(
    vm: MuseViewModel, ui: PlayerUi, list: List<Song>, mode: Int,
    lab: (Int) -> String, hdr: Int, header: (@Composable () -> Unit)?
) {
    val selecting = vm.selection.isNotEmpty()
    val tap: (Int) -> Unit = { i ->
        val sg = list[i]
        if (selecting) vm.toggleSelect(sg.id) else vm.play(list, i)
    }
    val long: (Int) -> Unit = { i -> vm.toggleSelect(list[i].id) }

    when (mode) {
        2 -> { // Mosaico: tarjetas de distinta altura
            val st = rememberLazyStaggeredGridState()
            FastScrollBox(list.size, { st.firstVisibleItemIndex }, { st.scrollToItem(it) }, lab, Modifier.fillMaxSize(), offset = hdr) {
                LazyVerticalStaggeredGrid(
                    StaggeredGridCells.Fixed(2), state = st,
                    contentPadding = PaddingValues(10.dp, 6.dp, 10.dp, 96.dp),
                    verticalItemSpacing = 8.dp, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (header != null) item(span = StaggeredGridItemSpan.FullLine) { header() }
                    staggeredItemsIndexed(list, key = { _, s -> s.id }) { i, song ->
                        MosaicCard(
                            song, i, ui.mediaId == song.id, vm.selection.contains(song.id),
                            { tap(i) }, { long(i) }, Modifier.appear(i)
                        )
                    }
                }
            }
        }
        3 -> { // Galería: bandas anchas con la portada de fondo
            val ls = rememberLazyListState()
            FastScrollBox(list.size, { ls.firstVisibleItemIndex }, { ls.scrollToItem(it) }, lab, Modifier.fillMaxSize(), offset = hdr) {
                LazyColumn(Modifier.fillMaxSize(), state = ls, contentPadding = PaddingValues(bottom = 96.dp)) {
                    if (header != null) item { header() }
                    itemsIndexed(list, key = { _, s -> s.id }) { i, song ->
                        BannerRow(
                            vm, ui, song, ui.mediaId == song.id, vm.selection.contains(song.id),
                            { tap(i) }, { long(i) }, Modifier.appear(i)
                        )
                    }
                }
            }
        }
        4 -> { // Círculos
            val gs = rememberLazyGridState()
            FastScrollBox(list.size, { gs.firstVisibleItemIndex }, { gs.scrollToItem(it) }, lab, Modifier.fillMaxSize(), offset = hdr) {
                LazyVerticalGrid(
                    GridCells.Fixed(2), state = gs, contentPadding = PaddingValues(12.dp, 6.dp, 12.dp, 96.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (header != null) item(span = { GridItemSpan(maxLineSpan) }) { header() }
                    gridItemsIndexed(list, key = { _, s -> s.id }) { i, song ->
                        CircleCard(
                            song, ui.mediaId == song.id, vm.selection.contains(song.id),
                            { tap(i) }, { long(i) }, Modifier.appear(i)
                        )
                    }
                }
            }
        }
        5 -> { // Compacta: filas delgadas
            val ls = rememberLazyListState()
            FastScrollBox(list.size, { ls.firstVisibleItemIndex }, { ls.scrollToItem(it) }, lab, Modifier.fillMaxSize(), offset = hdr) {
                LazyColumn(Modifier.fillMaxSize(), state = ls, contentPadding = PaddingValues(bottom = 96.dp)) {
                    if (header != null) item { header() }
                    itemsIndexed(list, key = { _, s -> s.id }) { i, song ->
                        CompactRow(song, null, ui.mediaId == song.id, vm.selection.contains(song.id), { tap(i) }, { long(i) })
                    }
                }
            }
        }
        6 -> { // Estantes: una fila horizontal por artista
            val groups = remember(list) {
                list.withIndex().groupBy { it.value.artist.ifBlank { "Desconocido" } }.entries
                    .sortedByDescending { it.value.size }.map { it.key to it.value }
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                items(groups, key = { it.first }) { g ->
                    Column(Modifier.padding(top = 8.dp)) {
                        MText(g.first, 16, FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(g.second, key = { it.value.id }) { iv ->
                                val song = iv.value
                                val i = iv.index
                                val t = LocalMuse.current
                                Column(
                                    Modifier.width(116.dp).clip(RoundedCornerShape(14.dp))
                                        .combinedClickable(onClick = { tap(i) }, onLongClick = { long(i) })
                                ) {
                                    Box(
                                        Modifier.size(116.dp).clip(RoundedCornerShape(14.dp)).border(
                                            if (ui.mediaId == song.id || vm.selection.contains(song.id)) 2.5.dp else 0.dp, t.accent, RoundedCornerShape(14.dp)
                                        )
                                    ) { CoverImage(song, 116.dp, shape = RoundedCornerShape(14.dp)) }
                                    MText(song.title, 12, FontWeight.Medium, if (ui.mediaId == song.id) t.accent else t.text, Modifier.padding(top = 5.dp))
                                    MText(fmtTime(song.durationMs), 11, color = t.textDim)
                                }
                            }
                        }
                    }
                }
            }
        }
        7 -> { // Destacada: cabecera grande con la canción actual y filas compactas debajo
            val ls = rememberLazyListState()
            val heroIdx = list.indexOfFirst { it.id == ui.mediaId }.coerceAtLeast(0)
            FastScrollBox(list.size, { ls.firstVisibleItemIndex }, { ls.scrollToItem(it) }, lab, Modifier.fillMaxSize(), offset = hdr + 1) {
                LazyColumn(Modifier.fillMaxSize(), state = ls, contentPadding = PaddingValues(bottom = 96.dp)) {
                    if (header != null) item { header() }
                    if (list.isNotEmpty()) item { HeroCard(vm, list, heroIdx, ui.mediaId == list[heroIdx].id && ui.playing) }
                    itemsIndexed(list, key = { _, s -> s.id }) { i, song ->
                        CompactRow(song, null, ui.mediaId == song.id, vm.selection.contains(song.id), { tap(i) }, { long(i) })
                    }
                }
            }
        }
        8 -> { // Revista: números grandes y títulos en mayúsculas
            val ls = rememberLazyListState()
            FastScrollBox(list.size, { ls.firstVisibleItemIndex }, { ls.scrollToItem(it) }, lab, Modifier.fillMaxSize(), offset = hdr) {
                LazyColumn(Modifier.fillMaxSize(), state = ls, contentPadding = PaddingValues(bottom = 96.dp)) {
                    if (header != null) item { header() }
                    itemsIndexed(list, key = { _, s -> s.id }) { i, song ->
                        CompactRow(song, i + 1, ui.mediaId == song.id, vm.selection.contains(song.id), { tap(i) }, { long(i) })
                    }
                }
            }
        }
        else -> { // Bento: bloques anchos y cuadrados combinados
            val gs = rememberLazyGridState()
            FastScrollBox(list.size, { gs.firstVisibleItemIndex }, { gs.scrollToItem(it) }, lab, Modifier.fillMaxSize(), offset = hdr) {
                LazyVerticalGrid(
                    GridCells.Fixed(2), state = gs, contentPadding = PaddingValues(10.dp, 6.dp, 10.dp, 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (header != null) item(span = { GridItemSpan(maxLineSpan) }) { header() }
                    gridItemsIndexed(
                        list, key = { _, s -> s.id },
                        span = { i, _ -> if (i % 5 == 0) GridItemSpan(maxLineSpan) else GridItemSpan(1) }
                    ) { i, song ->
                        MosaicCard(
                            song, i, ui.mediaId == song.id, vm.selection.contains(song.id),
                            { tap(i) }, { long(i) }, Modifier.appear(i), if (i % 5 == 0) 1.9f else 1f
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MosaicCard(
    song: Song, index: Int, playing: Boolean, selected: Boolean,
    onClick: () -> Unit, onLong: () -> Unit, modifier: Modifier, ratioOverride: Float? = null
) {
    val t = LocalMuse.current
    val shape = RoundedCornerShape(18.dp)
    val ratio = ratioOverride ?: when (index % 4) { 0 -> 1f; 1 -> 0.82f; 2 -> 0.92f; else -> 1.12f }
    val ring = if (selected || playing) t.accent else Color.Transparent
    Box(
        modifier.fillMaxWidth().aspectRatio(ratio).clip(shape)
            .border(if (selected || playing) 2.5.dp else 0.dp, ring, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLong)
    ) {
        CoverBackdrop(song, Modifier.fillMaxSize(), 0f, 0.dp, 360)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.25f to Color.Transparent, 0.6f to Color.Black.copy(alpha = 0.55f), 1f to Color.Black.copy(alpha = 0.92f))))
        Box(
            Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(50))
                .background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 8.dp, vertical = 3.dp)
        ) { MText((if (playing) "▶  " else "") + fmtTime(song.durationMs), 11, FontWeight.Medium, Color.White) }
        Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
            MText(song.title, 13, FontWeight.Bold, Color.White, maxLines = 2)
            MText(song.artist, 11, color = Color.White.copy(alpha = 0.75f))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BannerRow(
    vm: MuseViewModel, ui: PlayerUi, song: Song, playing: Boolean, selected: Boolean,
    onClick: () -> Unit, onLong: () -> Unit, modifier: Modifier
) {
    val t = LocalMuse.current
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp).height(92.dp).clip(shape)
            .border(if (selected || playing) 2.dp else 1.dp, if (selected || playing) t.accent else t.stroke, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLong)
    ) {
        CoverBackdrop(song, Modifier.fillMaxSize(), 0.5f, 3.dp, 360)
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                MText(song.title, 17, FontWeight.Bold, Color.White)
                MText(song.artist, 12, color = Color.White.copy(alpha = 0.78f))
            }
            Spacer(Modifier.width(8.dp))
            if (playing) { PlayingBars(t.accent); Spacer(Modifier.width(8.dp)) }
            MText(fmtTime(song.durationMs), 12, FontWeight.Medium, Color.White.copy(alpha = 0.85f))
        }
        if (playing) PlayLine(vm, ui)
    }
}

/** Línea fina de progreso en el borde inferior de la canción que suena. */
@Composable
private fun BoxScope.PlayLine(vm: MuseViewModel, ui: PlayerUi) {
    val t = LocalMuse.current
    val pos by rememberPosition(vm, ui)
    val frac = if (ui.durationMs > 0) (pos.toFloat() / ui.durationMs).coerceIn(0f, 1f) else 0f
    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.25f))) {
        Box(Modifier.fillMaxWidth(frac).height(3.dp).background(t.accent))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CircleCard(
    song: Song, playing: Boolean, selected: Boolean,
    onClick: () -> Unit, onLong: () -> Unit, modifier: Modifier
) {
    val t = LocalMuse.current
    Column(
        modifier.fillMaxWidth().padding(6.dp).clip(RoundedCornerShape(20.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLong).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f)
                .shadow(8.dp, CircleShape, ambientColor = t.accent, spotColor = t.accent)
                .border(if (selected || playing) 3.5.dp else 2.dp, if (selected || playing) t.accent else t.stroke, CircleShape)
                .padding(5.dp)
        ) {
            BoxSquare { CoverImage(song, 150.dp, Modifier.fillMaxSize(), CircleShape) }
        }
        Spacer(Modifier.height(8.dp))
        MText(song.title, 13, FontWeight.SemiBold, if (playing) t.accent else t.text, Modifier.fillMaxWidth())
        MText(song.artist, 11, color = t.textDim, modifier = Modifier.fillMaxWidth())
    }
}

/** Fila delgada. Con [number] se convierte en una fila de revista: número grande y título en mayúsculas. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactRow(
    song: Song, number: Int?, playing: Boolean, selected: Boolean, onClick: () -> Unit, onLong: () -> Unit
) {
    val t = LocalMuse.current
    Row(
        Modifier.fillMaxWidth()
            .background(if (selected) t.accent.copy(alpha = 0.2f) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLong)
            .padding(horizontal = 14.dp, vertical = if (number != null) 10.dp else 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (number != null) {
            MText(number.toString().padStart(2, '0'), 30, FontWeight.Black, if (playing) t.accent else t.textDim, Modifier.width(60.dp))
            Column(Modifier.weight(1f)) {
                MText(song.title.uppercase(), 15, FontWeight.ExtraBold, if (playing) t.accent else t.text, maxLines = 2)
                MText(song.artist + " · " + fmtTime(song.durationMs), 12, color = t.textDim)
            }
            Spacer(Modifier.width(10.dp))
            CoverImage(song, 60.dp, shape = RoundedCornerShape(10.dp))
        } else {
            CoverImage(song, 42.dp, shape = RoundedCornerShape(9.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                MText(song.title, 14, FontWeight.Medium, if (playing) t.accent else t.text)
                MText(song.artist, 11, color = t.textDim)
            }
            Spacer(Modifier.width(8.dp))
            MText(fmtTime(song.durationMs), 11, color = t.textDim)
        }
    }
}

/** Cabecera grande de la vista Destacada: portada ancha, título y botón de reproducir. */
@Composable
private fun HeroCard(vm: MuseViewModel, list: List<Song>, idx: Int, playing: Boolean) {
    val t = LocalMuse.current
    val song = list[idx]
    val shape = RoundedCornerShape(26.dp)
    Box(
        Modifier.fillMaxWidth().padding(12.dp).height(210.dp).clip(shape).border(1.dp, t.stroke, shape)
    ) {
        CoverBackdrop(song, Modifier.fillMaxSize(), 0.4f, 2.dp, 480)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.25f to Color.Transparent, 0.6f to Color.Black.copy(alpha = 0.5f), 1f to Color.Black.copy(alpha = 0.88f))))
        Column(Modifier.align(Alignment.BottomStart).padding(18.dp).fillMaxWidth(0.72f)) {
            MText(if (playing) "SONANDO AHORA" else "DESTACADA", 11, FontWeight.Bold, t.accent)
            MText(song.title, 22, FontWeight.Bold, Color.White, maxLines = 2)
            MText(song.artist, 13, color = Color.White.copy(alpha = 0.8f))
        }
        Box(
            Modifier.align(Alignment.BottomEnd).padding(16.dp).size(54.dp)
                .bounceClick({ vm.play(list, idx) }, CircleShape).background(t.accent),
            contentAlignment = Alignment.Center
        ) { Ic(I.Play, t.onAccent, 28.dp) }
    }
}
