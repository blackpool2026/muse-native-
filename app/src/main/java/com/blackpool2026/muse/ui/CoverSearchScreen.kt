package com.blackpool2026.muse.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.blackpool2026.muse.MuseViewModel
import com.blackpool2026.muse.data.CoverResult
import com.blackpool2026.muse.data.CoverSearch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URLEncoder

private const val PAGE = 8

private fun openUrl(ctx: Context, url: String) {
    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    catch (_: Throwable) { Toast.makeText(ctx, "No se pudo abrir el navegador", Toast.LENGTH_SHORT).show() }
}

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

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CoverSearchScreen(vm: MuseViewModel) {
    val t = LocalMuse.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    BackHandler { vm.cancelCover() }

    var query by remember { mutableStateOf(vm.coverQuery) }
    var results by remember { mutableStateOf<List<CoverResult>>(emptyList()) }
    var shown by remember { mutableIntStateOf(PAGE) }
    // 0 cargando, 1 listo, 2 sin conexión, 3 error de red, 4 sin resultados
    var state by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<CoverResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()

    LaunchedEffect(tick) {
        state = 0; selected = null; shown = PAGE
        if (!CoverSearch.isOnline(ctx)) { state = 2; return@LaunchedEffect }
        try {
            results = withContext(Dispatchers.IO) { CoverSearch.search(query) }
            state = if (results.isEmpty()) 4 else 1
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) { state = 3 }
    }

    val google = "https://www.google.com/search?tbm=isch&q=" + URLEncoder.encode(query + " portada", "UTF-8")
    val pinterest = "https://www.pinterest.com/search/pins/?q=" + URLEncoder.encode(query + " cover", "UTF-8")

    Box(
        Modifier.fillMaxSize().background(t.bar.copy(alpha = 1f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    ) {
        Column(Modifier.fillMaxSize()) {
            TopBar("Buscar portada", { vm.cancelCover() })
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    SearchField(query, { query = it }, "Título o artista", Modifier.weight(1f))
                    IconBtn(I.Search, { tick++ }, t.accent)
                }
                Spacer(Modifier.height(16.dp))

                Box(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) {
                    when (state) {
                        0 -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = t.accent, strokeWidth = 3.dp, modifier = Modifier.size(32.dp))
                            Spacer(Modifier.height(12.dp))
                            MText("Buscando portadas…", 14, color = t.textDim)
                        }
                        1 -> {
                            val n = minOf(shown, results.size)
                            val hasMore = n < results.size
                            LazyRow(
                                state = listState,
                                flingBehavior = rememberSnapFlingBehavior(listState),
                                contentPadding = PaddingValues(horizontal = 32.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(results.take(n)) { r ->
                                    val sel = selected?.fullUrl == r.fullUrl
                                    Column(Modifier.width(240.dp)) {
                                        Box(
                                            Modifier.size(240.dp).clip(RoundedCornerShape(16.dp))
                                                .border(if (sel) 3.dp else 1.dp, if (sel) t.accent else t.stroke, RoundedCornerShape(16.dp))
                                                .clickable { selected = r }
                                        ) {
                                            RemoteThumb(r.thumbUrl, Modifier.fillMaxSize())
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
                                        Modifier.width(240.dp).size(240.dp).clip(RoundedCornerShape(16.dp))
                                            .background(t.card).border(1.dp, t.stroke, RoundedCornerShape(16.dp))
                                            .clickable {
                                                if (hasMore) {
                                                    val old = n
                                                    shown += PAGE
                                                    scope.launch { listState.animateScrollToItem(old) }
                                                } else openUrl(ctx, google)
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                                            Ic(if (hasMore) I.Down else I.Search, t.accent, 40.dp)
                                            Spacer(Modifier.height(10.dp))
                                            MText(
                                                if (hasMore) "Buscar más resultados" else "Buscar en Google Imágenes",
                                                15, FontWeight.SemiBold, maxLines = 2
                                            )
                                        }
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
                                    else -> "No encontré portadas con ese texto. Prueba con menos palabras o usa Google o Pinterest abajo."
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
                            if (busy) "Descargando…" else "Usar como portada", I.Check,
                            { if (!busy) { busy = true; vm.applyCoverUrl(s.fullUrl) { busy = false } } },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else if (state == 1) {
                        MText("Desliza y toca la imagen que más te guste.", 13, color = t.textDim, maxLines = 2)
                    }

                    Spacer(Modifier.height(22.dp))
                    MText("¿No aparece la que buscas?", 14, FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    MText(
                        "Busca en Google o Pinterest, mantén pulsada la imagen y elige \"Copiar dirección de la imagen\". " +
                            "Vuelve aquí y toca \"Pegar enlace\".", 12, color = t.textDim, maxLines = 5
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionButton("Google", I.Search, { openUrl(ctx, google) }, false, Modifier.weight(1f))
                        ActionButton("Pinterest", I.Search, { openUrl(ctx, pinterest) }, false, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionButton("Pegar enlace", I.Add, {
                            val link = clipboard.getText()?.text?.trim().orEmpty()
                            if (link.startsWith("http://") || link.startsWith("https://")) {
                                if (!busy) { busy = true; vm.applyCoverUrl(link) { busy = false } }
                            } else Toast.makeText(ctx, "Primero copia la dirección de una imagen", Toast.LENGTH_LONG).show()
                        }, true, Modifier.weight(1f))
                        ActionButton("Galería", I.Image, { vm.coverFromGallery() }, false, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun RemoteThumb(url: String, modifier: Modifier) {
    val t = LocalMuse.current
    var bmp by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(url) { mutableStateOf(false) }
    LaunchedEffect(url) {
        val b = withContext(Dispatchers.IO) { CoverSearch.thumb(url) }
        if (b != null) bmp = b.asImageBitmap() else failed = true
    }
    Box(modifier.background(t.card), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else if (failed) Ic(I.Image, t.textDim, 32.dp)
        else CircularProgressIndicator(color = t.accent, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
    }
}
