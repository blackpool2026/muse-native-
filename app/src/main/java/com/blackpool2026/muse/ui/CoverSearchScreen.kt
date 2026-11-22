package com.blackpool2026.muse.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.blackpool2026.muse.MuseViewModel
import com.blackpool2026.muse.data.CoverResult
import com.blackpool2026.muse.data.CoverSearch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Primer paso: de dónde sacar la portada. */
@Composable
fun CoverChooser(vm: MuseViewModel) {
    val t = LocalMuse.current
    MuseDialog("Cambiar portada", { vm.cancelCover() }) {
        Column {
            ActionButton("Buscar en internet", I.Search, { vm.coverFromWeb() }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            ActionButton("Elegir de mi galería", I.Image, { vm.coverFromGallery() }, filled = false, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            MText("Necesitas conexión a internet solo para buscar.", 12, color = t.textDim, maxLines = 2)
        }
    }
}

/** Capa oscura con ruedita mientras se descarga o guarda algo. */
@Composable
fun BusyOverlay() {
    val t = LocalMuse.current
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = t.accent, strokeWidth = 3.dp, modifier = Modifier.size(36.dp))
            Spacer(Modifier.height(12.dp))
            MText("Un momento…", 14, color = Color.White)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CoverSearchScreen(vm: MuseViewModel) {
    val t = LocalMuse.current
    val ctx = LocalContext.current
    BackHandler { vm.cancelCover() }

    var query by remember { mutableStateOf(vm.coverQuery) }
    var useArtist by remember { mutableStateOf(true) }
    var results by remember { mutableStateOf<List<CoverResult>>(emptyList()) }
    var usedQueries by remember { mutableStateOf<List<String>>(emptyList()) }
    var failed by remember { mutableStateOf<Set<String>>(emptySet()) }
    var filter by remember { mutableStateOf("Todas") }
    // 0 cargando, 1 listo, 2 sin conexión, 3 error de red, 4 sin resultados
    var state by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<CoverResult?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()

    LaunchedEffect(tick) {
        state = 0; selected = null; filter = "Todas"; failed = emptySet()
        if (!CoverSearch.isOnline(ctx)) { state = 2; return@LaunchedEffect }
        try {
            val art = if (useArtist) vm.coverArtist else ""
            val o = withContext(Dispatchers.IO) { CoverSearch.search(query, art) }
            usedQueries = o.queries
            results = o.results
            state = if (results.isEmpty()) 4 else 1
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) { state = 3 }
    }

    val visible = results.filter { it.thumbUrl !in failed }
    val groups = listOf("Anime y manga", "Cine y series", "Videojuegos", "Música", "Imágenes").filter { g -> visible.any { it.group == g } }
    val shown = if (filter == "Todas") visible else visible.filter { it.group == filter }

    Box(
        Modifier.fillMaxSize().background(t.bar.copy(alpha = 1f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    ) {
        Column(Modifier.fillMaxSize()) {
            TopBar("Buscar portada", { vm.cancelCover() })
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    SearchField(query, { query = it; useArtist = false }, "Título, personaje, juego, película…", Modifier.weight(1f))
                    IconBtn(I.Search, { tick++ }, t.accent)
                }
                if (usedQueries.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    MText(
                        "Buscando: " + usedQueries.joinToString(" · "), 12, color = t.textDim,
                        modifier = Modifier.padding(horizontal = 16.dp), maxLines = 2
                    )
                }
                Spacer(Modifier.height(10.dp))

                if (state == 1 && groups.size > 1) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Pill("Todas (${visible.size})", filter == "Todas") { filter = "Todas" }
                        groups.forEach { g ->
                            Pill("$g (${visible.count { it.group == g }})", filter == g) { filter = g }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }

                Box(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) {
                    when (state) {
                        0 -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = t.accent, strokeWidth = 3.dp, modifier = Modifier.size(32.dp))
                            Spacer(Modifier.height(12.dp))
                            MText("Buscando portadas…", 14, color = t.textDim)
                        }
                        1 -> LazyRow(
                            state = listState,
                            flingBehavior = rememberSnapFlingBehavior(listState),
                            contentPadding = PaddingValues(horizontal = 32.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(shown, key = { it.fullUrl }) { r ->
                                val sel = selected?.fullUrl == r.fullUrl
                                Column(Modifier.width(240.dp)) {
                                    Box(
                                        Modifier.size(240.dp).clip(RoundedCornerShape(16.dp))
                                            .border(if (sel) 3.dp else 1.dp, if (sel) t.accent else t.stroke, RoundedCornerShape(16.dp))
                                            .clickable { selected = r }
                                    ) {
                                        RemoteThumb(r.thumbUrl, Modifier.fillMaxSize()) { failed = failed + r.thumbUrl }
                                        if (sel) Box(
                                            Modifier.align(Alignment.TopEnd).padding(8.dp).size(28.dp)
                                                .clip(RoundedCornerShape(50)).background(t.accent),
                                            contentAlignment = Alignment.Center
                                        ) { Ic(I.Check, t.onAccent, 18.dp) }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    MText(r.label, 12, color = t.textDim, maxLines = 1)
                                    MText(r.source, 11, color = t.textDim, maxLines = 1)
                                }
                            }
                            item {
                                Box(
                                    Modifier.size(240.dp).clip(RoundedCornerShape(16.dp))
                                        .background(t.card).border(1.dp, t.stroke, RoundedCornerShape(16.dp))
                                        .clickable { vm.coverBrowser(CoverSearch.primaryQuery(query, if (useArtist) vm.coverArtist else "")) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                                        Ic(I.Search, t.accent, 40.dp)
                                        Spacer(Modifier.height(10.dp))
                                        MText("Buscar más en Google o Bing", 15, FontWeight.SemiBold, maxLines = 2)
                                    }
                                }
                            }
                        }
                        else -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 32.dp)) {
                            Ic(I.Search, t.textDim, 44.dp)
                            Spacer(Modifier.height(10.dp))
                            MText(
                                when (state) {
                                    2 -> "Sin conexión a internet. Conéctate y vuelve a intentarlo."
                                    3 -> "No se pudo conectar con los buscadores. Revisa tu conexión."
                                    else -> "No encontré portadas con ese texto. Prueba otras palabras o usa el buscador web de abajo."
                                }, 14, color = t.textDim, maxLines = 4
                            )
                            Spacer(Modifier.height(14.dp))
                            ActionButton("Reintentar", I.Refresh, { tick++ })
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Column(Modifier.padding(horizontal = 16.dp)) {
                    val s = selected
                    if (s != null) {
                        ActionButton(
                            "Revisar y usar", I.Check,
                            { vm.stageFromUrl(s.fullUrl, s.thumbUrl, 2) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else if (state == 1) {
                        MText("${shown.size} resultados. Desliza y toca la imagen que más te guste.", 13, color = t.textDim, maxLines = 2)
                    }

                    Spacer(Modifier.height(22.dp))
                    MText("¿No aparece la que buscas?", 14, FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    MText(
                        "Abre el buscador web dentro de Muse: toca una imagen para verla en grande y mantenla pulsada para usarla.",
                        12, color = t.textDim, maxLines = 4
                    )
                    Spacer(Modifier.height(10.dp))
                    ActionButton(
                        "Buscar en Google o Bing", I.Search,
                        { vm.coverBrowser(CoverSearch.primaryQuery(query, if (useArtist) vm.coverArtist else "")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionButton("Pegar imagen", I.Add, { vm.stageFromClipboard() }, false, Modifier.weight(1f))
                        ActionButton("Galería", I.Image, { vm.coverFromGallery() }, false, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(6.dp))
                    MText(
                        "\"Pegar imagen\" acepta una imagen copiada o el enlace de una imagen o de una página.",
                        12, color = t.textDim, maxLines = 3
                    )
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun RemoteThumb(url: String, modifier: Modifier, onFail: () -> Unit) {
    val t = LocalMuse.current
    var bmp by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(url) {
        val b = withContext(Dispatchers.IO) { CoverSearch.thumb(url) }
        if (b != null) bmp = b.asImageBitmap() else onFail()
    }
    Box(modifier.background(t.card), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else CircularProgressIndicator(color = t.accent, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
    }
}
