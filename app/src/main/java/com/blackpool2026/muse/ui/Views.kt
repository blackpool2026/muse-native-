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
val VIEW_NAMES = listOf("Lista", "Cuadrícula", "Mosaico", "Galería", "Círculos", "Carrusel")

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
        else -> CoverFlow(vm, list)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MosaicCard(
    song: Song, index: Int, playing: Boolean, selected: Boolean,
    onClick: () -> Unit, onLong: () -> Unit, modifier: Modifier
) {
    val t = LocalMuse.current
    val shape = RoundedCornerShape(18.dp)
    val ratio = when (index % 4) { 0 -> 1f; 1 -> 0.82f; 2 -> 0.92f; else -> 1.12f }
    val ring = if (selected || playing) t.accent else Color.Transparent
    Box(
        modifier.fillMaxWidth().aspectRatio(ratio).clip(shape)
            .border(if (selected || playing) 2.5.dp else 0.dp, ring, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLong)
    ) {
        CoverBackdrop(song, Modifier.fillMaxSize(), 0f, 0.dp, 360)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f))))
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

/** Carrusel de portadas: la actual al centro, las vecinas inclinadas; una barra permite saltar por la biblioteca. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CoverFlow(vm: MuseViewModel, list: List<Song>) {
    val t = LocalMuse.current
    if (list.isEmpty()) return
    val scope = rememberCoroutineScope()
    val selecting = vm.selection.isNotEmpty()
    val pager = rememberPagerState(initialPage = 0) { list.size }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val s = (maxWidth * 0.66f).coerceAtMost(maxHeight * 0.5f)
        val side = (maxWidth - s) / 2
        Column(Modifier.fillMaxSize().padding(bottom = 90.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(0.5f))
            HorizontalPager(
                state = pager, modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = side), pageSize = PageSize.Fixed(s),
                pageSpacing = -(s * 0.14f), verticalAlignment = Alignment.CenterVertically
            ) { page ->
                val sg = list[page]
                val shape = RoundedCornerShape(24.dp)
                Box(
                    Modifier.size(s)
                        .zIndex(1f - abs((page - pager.currentPage) - pager.currentPageOffsetFraction).coerceAtMost(1f))
                        .graphicsLayer {
                            val delta = (page - pager.currentPage) - pager.currentPageOffsetFraction
                            val a = abs(delta).coerceAtMost(1f)
                            val sc = 0.78f + 0.22f * (1f - a)
                            scaleX = sc; scaleY = sc
                            alpha = 0.6f + 0.4f * (1f - a)
                            rotationY = -delta.coerceIn(-1f, 1f) * 26f
                            cameraDistance = 14f * density
                        }
                        .shadow(16.dp, shape, ambientColor = t.accent, spotColor = t.accent)
                        .clip(shape)
                        .combinedClickable(
                            onClick = {
                                when {
                                    selecting -> vm.toggleSelect(sg.id)
                                    pager.currentPage == page -> vm.play(list, page)
                                    else -> scope.launch { pager.animateScrollToPage(page) }
                                }
                            },
                            onLongClick = { vm.toggleSelect(sg.id) }
                        )
                ) { CoverImage(sg, s, shape = shape) }
            }
            Spacer(Modifier.height(18.dp))
            val cur = list.getOrNull(pager.currentPage)
            MText(cur?.title ?: "", 18, FontWeight.Bold, modifier = Modifier.padding(horizontal = 24.dp).fillMaxWidth())
            MText(cur?.artist ?: "", 13, color = t.textDim, modifier = Modifier.padding(horizontal = 24.dp).fillMaxWidth())
            Spacer(Modifier.height(4.dp))
            MText(
                "${pager.currentPage + 1} / ${list.size}" + (cur?.let { " · " + fmtTime(it.durationMs) } ?: ""),
                12, color = t.textDim
            )
            Slider(
                value = pager.currentPage.toFloat(),
                onValueChange = { v -> scope.launch { pager.scrollToPage(v.roundToInt().coerceIn(0, list.size - 1)) } },
                valueRange = 0f..(list.size - 1).coerceAtLeast(1).toFloat(),
                modifier = Modifier.padding(horizontal = 24.dp),
                colors = SliderDefaults.colors(thumbColor = t.accent, activeTrackColor = t.accent, inactiveTrackColor = t.stroke)
            )
            Spacer(Modifier.height(4.dp))
            ActionButton("Reproducir", I.Play, { vm.play(list, pager.currentPage) })
            Spacer(Modifier.weight(0.5f))
        }
    }
}
