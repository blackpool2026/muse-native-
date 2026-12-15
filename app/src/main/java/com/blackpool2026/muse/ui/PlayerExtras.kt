package com.blackpool2026.muse.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blackpool2026.muse.MuseViewModel
import com.blackpool2026.muse.data.Covers
import com.blackpool2026.muse.data.Song
import kotlinx.coroutines.withContext

/** Portada a todo el ancho (recorta lo que sobre) para el modo de pantalla completa. */
@Composable
fun FullCover(song: Song?, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val px = 1000
    val key = song?.coverKey
    val rev = Covers.customRev
    var bmp by remember(key, rev) { mutableStateOf<ImageBitmap?>(song?.let { Covers.peek(it, px) }?.asImageBitmap()) }
    LaunchedEffect(key, rev) {
        if (song != null && bmp == null) {
            val b = withContext(CoverDispatcher) { Covers.get(ctx, song, px) }
            if (b != null) bmp = b.asImageBitmap()
        }
    }
    Crossfade(bmp, modifier, animationSpec = tween(450), label = "fullcover") { b ->
        if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Box(Modifier.fillMaxSize()) { Placeholder(song?.title ?: "muse", 360.dp) }
    }
}

/** Letras de la canción: sincronizadas (línea activa resaltada, toque para saltar) o texto plano. */
@Composable
fun LyricsPane(
    vm: MuseViewModel, song: Song?, posMs: Long, offsetMs: Long, onOffset: (Long) -> Unit,
    onImport: () -> Unit, modifier: Modifier = Modifier
) {
    val t = LocalMuse.current
    LaunchedEffect(song?.id) { if (song != null) vm.loadLyrics(song) }
    val state = vm.lyricsState
    val ly = vm.lyrics
    Box(modifier) {
        when {
            ly != null && ly.synced -> {
                val lines = ly.lines
                val now = posMs + offsetMs
                var active = -1
                for (i in lines.indices) { if (lines[i].t <= now) active = i else break }
                val list = rememberLazyListState()
                LaunchedEffect(active, song?.id) {
                    if (active >= 0) {
                        val h = list.layoutInfo.viewportSize.height
                        list.animateScrollToItem(active, -(h / 3))
                    } else list.scrollToItem(0)
                }
                LazyColumn(
                    Modifier.fillMaxSize(), state = list,
                    contentPadding = PaddingValues(top = 120.dp, bottom = 220.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(lines) { i, l ->
                        val isActive = i == active
                        val col by animateColorAsState(
                            if (isActive) t.accent else t.text.copy(alpha = if (i < active) 0.35f else 0.6f), tween(250), label = "lyr"
                        )
                        Text(
                            l.text.ifBlank { "♪" }, color = col,
                            fontSize = if (isActive) 25.sp else 21.sp,
                            lineHeight = if (isActive) 32.sp else 28.sp,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .clickable { vm.conn.seekTo((l.t - offsetMs).coerceAtLeast(0L)) }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            ly != null -> {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 100.dp, bottom = 200.dp)) {
                    Text(
                        ly.plain, color = t.text, fontSize = 18.sp, lineHeight = 28.sp,
                        fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            else -> {
                Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                ) {
                    when (state) {
                        1, 0 -> MText("Buscando letras…", 16, FontWeight.Medium, t.textDim)
                        else -> {
                            MText(if (state == 4) "Sin conexión para buscar la letra" else "No encontré letra para esta canción", 17, FontWeight.Bold, maxLines = 2)
                            Spacer(Modifier.height(6.dp))
                            MText(
                                if (state == 4) "Conéctate a internet o importa un archivo .lrc."
                                else "Puedes importar un archivo .lrc o .txt, o reintentar la búsqueda.",
                                13, color = t.textDim, maxLines = 3
                            )
                            Spacer(Modifier.height(14.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ActionButton("Importar .lrc", I.Add, onImport)
                                ActionButton("Reintentar", I.Refresh, { song?.let { vm.loadLyrics(it, true) } }, filled = false)
                            }
                        }
                    }
                }
            }
        }
        // ajuste de desfase para letras con tiempos
        if (ly != null && ly.synced) {
            Row(
                Modifier.align(Alignment.TopEnd).padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                MiniChip("−0.5 s") { onOffset(offsetMs - 500L) }
                if (offsetMs != 0L) MText(String.format("%+.1f s", offsetMs / 1000f), 11, color = t.accent)
                MiniChip("+0.5 s") { onOffset(offsetMs + 500L) }
            }
        }
    }
}

@Composable
private fun MiniChip(text: String, onClick: () -> Unit) {
    val t = LocalMuse.current
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(t.card.copy(alpha = 0.85f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) { MText(text, 11, FontWeight.Medium) }
}
