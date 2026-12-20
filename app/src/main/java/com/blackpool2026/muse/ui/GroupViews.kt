package com.blackpool2026.muse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed as staggeredItemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.blackpool2026.muse.data.Song
import com.blackpool2026.muse.data.sortKey

/** Un álbum, artista o lista que se dibuja con los mismos estilos de vista que las canciones. */
data class GroupItem(val key: String, val title: String, val sub: String, val cover: Song?)

val GROUP_VIEW_NAMES = listOf("Lista", "Cuadrícula", "Mosaico", "Galería", "Círculos", "Compacta", "Bento")

/** Una tarjeta según el estilo elegido (0 lista, 1 cuadrícula, 2 mosaico, 3 galería, 4 círculos, 5 compacta, 6 bento). */
@Composable
fun GroupCard(mode: Int, g: GroupItem, index: Int, circleRows: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val t = LocalMuse.current
    when (mode) {
        1 -> Column(modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(6.dp)) {
            BoxSquare { CoverImage(g.cover, 150.dp, Modifier.fillMaxSize(), RoundedCornerShape(14.dp)) }
            Spacer(Modifier.height(6.dp))
            MText(g.title, 13, FontWeight.Medium)
            MText(g.sub, 12, color = t.textDim)
        }
        2, 6 -> {
            val ratio = if (mode == 6) (if (index % 5 == 0) 1.9f else 1f) else when (index % 4) { 0 -> 1f; 1 -> 0.82f; 2 -> 0.92f; else -> 1.12f }
            val shape = RoundedCornerShape(18.dp)
            Box(modifier.fillMaxWidth().aspectRatio(ratio).clip(shape).clickable(onClick = onClick)) {
                CoverBackdrop(g.cover, Modifier.fillMaxSize(), 0f, 0.dp, 360)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.25f to Color.Transparent, 0.6f to Color.Black.copy(alpha = 0.55f), 1f to Color.Black.copy(alpha = 0.92f))))
                Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
                    MText(g.title, 14, FontWeight.Bold, Color.White, maxLines = 2)
                    MText(g.sub, 11, color = Color.White.copy(alpha = 0.78f))
                }
            }
        }
        3 -> {
            val shape = RoundedCornerShape(20.dp)
            Box(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp).height(84.dp).clip(shape).clickable(onClick = onClick)) {
                CoverBackdrop(g.cover, Modifier.fillMaxSize(), 0.5f, 14.dp, 240)
                Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    CoverImage(g.cover, 56.dp, shape = if (circleRows) CircleShape else RoundedCornerShape(14.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        MText(g.title, 16, FontWeight.Bold, Color.White)
                        MText(g.sub, 12, color = Color.White.copy(alpha = 0.8f))
                    }
                }
            }
        }
        4 -> Column(modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            BoxSquare { CoverImage(g.cover, 150.dp, Modifier.fillMaxSize(), CircleShape) }
            Spacer(Modifier.height(8.dp))
            MText(g.title, 13, FontWeight.Medium)
            MText(g.sub, 12, color = t.textDim)
        }
        5 -> Row(
            modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CoverImage(g.cover, 38.dp, shape = if (circleRows) CircleShape else RoundedCornerShape(8.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                MText(g.title, 14, FontWeight.Medium)
                MText(g.sub, 11, color = t.textDim)
            }
        }
        else -> Row(
            modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CoverImage(g.cover, 52.dp, shape = if (circleRows) CircleShape else RoundedCornerShape(12.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                MText(g.title, 16, FontWeight.Medium)
                MText(g.sub, 13, color = t.textDim)
            }
        }
    }
}

private fun letterOf(g: GroupItem?): String =
    g?.title?.let { sortKey(it) }?.firstOrNull()?.uppercaseChar()?.let { c -> if (c.isLetter()) c.toString() else "#" } ?: "#"

/** Álbumes y artistas: listas largas con desplazamiento rápido A–Z. */
@Composable
fun GroupViews(items: List<GroupItem>, mode: Int, circleRows: Boolean, onClick: (GroupItem) -> Unit) {
    val label: (Int) -> String = { letterOf(items.getOrNull(it)) }
    when (mode) {
        1, 4 -> {
            val gs = rememberLazyGridState()
            FastScrollBox(items.size, { gs.firstVisibleItemIndex }, { gs.scrollToItem(it) }, label, Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    if (mode == 1) GridCells.Adaptive(150.dp) else GridCells.Fixed(2), state = gs,
                    contentPadding = PaddingValues(8.dp, 8.dp, 8.dp, 96.dp), modifier = Modifier.fillMaxSize()
                ) {
                    gridItemsIndexed(items, key = { _, g -> g.key }) { i, g -> GroupCard(mode, g, i, circleRows, { onClick(g) }, Modifier.appear(i)) }
                }
            }
        }
        2 -> {
            val st = rememberLazyStaggeredGridState()
            FastScrollBox(items.size, { st.firstVisibleItemIndex }, { st.scrollToItem(it) }, label, Modifier.fillMaxSize()) {
                LazyVerticalStaggeredGrid(
                    StaggeredGridCells.Fixed(2), state = st, contentPadding = PaddingValues(10.dp, 6.dp, 10.dp, 96.dp),
                    verticalItemSpacing = 8.dp, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()
                ) {
                    staggeredItemsIndexed(items, key = { _, g -> g.key }) { i, g -> GroupCard(mode, g, i, circleRows, { onClick(g) }, Modifier.appear(i)) }
                }
            }
        }
        6 -> {
            val gs = rememberLazyGridState()
            FastScrollBox(items.size, { gs.firstVisibleItemIndex }, { gs.scrollToItem(it) }, label, Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    GridCells.Fixed(2), state = gs, contentPadding = PaddingValues(10.dp, 6.dp, 10.dp, 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    gridItemsIndexed(items, key = { _, g -> g.key }, span = { i, _ -> if (i % 5 == 0) GridItemSpan(2) else GridItemSpan(1) }) { i, g ->
                        GroupCard(mode, g, i, circleRows, { onClick(g) }, Modifier.appear(i))
                    }
                }
            }
        }
        else -> {
            val ls = rememberLazyListState()
            FastScrollBox(items.size, { ls.firstVisibleItemIndex }, { ls.scrollToItem(it) }, label, Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize(), state = ls, contentPadding = PaddingValues(bottom = 96.dp)) {
                    itemsIndexed(items, key = { _, g -> g.key }) { i, g -> GroupCard(mode, g, i, circleRows, { onClick(g) }, Modifier.appear(i)) }
                }
            }
        }
    }
}

/**
 * Para pocas tarjetas dentro de otra lista (listas y carpetas): se dibujan en filas, sin desplazamiento propio.
 * Cuadrícula y círculos usan 3 columnas (si no, los círculos salen enormes); mosaico y bento, 2.
 * Con [icon], el estilo "Lista" muestra ese icono en vez de la portada (carpetas).
 */
@Composable
fun GroupFlow(items: List<GroupItem>, mode: Int, circleRows: Boolean, icon: I? = null, onClick: (GroupItem) -> Unit) {
    if (items.isEmpty()) return
    when (mode) {
        0, 3, 5 -> Column {
            items.forEachIndexed { i, g ->
                if (icon != null && mode == 0) ListRow(icon, g.title, g.sub) { onClick(g) }
                else GroupCard(mode, g, i, circleRows, { onClick(g) })
            }
        }
        else -> {
            val cols = if (mode == 1 || mode == 4) 3 else 2
            val rows = mutableListOf<List<Pair<Int, GroupItem>>>()
            var i = 0
            while (i < items.size) {
                if (mode == 6 && i % 5 == 0) { rows += listOf(i to items[i]); i++ }
                else { val end = minOf(i + cols, items.size); rows += (i until end).map { it to items[it] }; i = end }
            }
            Column(Modifier.padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { r ->
                    val full = mode == 6 && r[0].first % 5 == 0
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        r.forEach { (idx, g) -> GroupCard(mode, g, idx, circleRows, { onClick(g) }, Modifier.weight(1f)) }
                        if (!full) repeat(cols - r.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}
