package com.blackpool2026.muse.ui

import android.annotation.SuppressLint
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.blackpool2026.muse.MuseViewModel
import java.net.URLEncoder

/**
 * Navegador de imágenes dentro de Muse (Google, Bing o DuckDuckGo). Se toca una imagen para verla
 * en grande y se mantiene pulsada para usarla como portada: no hace falta copiar ni pegar nada.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CoverWebScreen(vm: MuseViewModel) {
    val t = LocalMuse.current
    val ctx = LocalContext.current
    val q = vm.coverWebQuery
    var engine by remember { mutableIntStateOf(0) }
    var picked by remember { mutableStateOf<String?>(null) }

    fun urlFor(e: Int): String {
        val enc = URLEncoder.encode(q, "UTF-8")
        return when (e) {
            0 -> "https://www.google.com/search?tbm=isch&safe=active&q=$enc"
            1 -> "https://www.bing.com/images/search?adlt=strict&q=$enc"
            else -> "https://duckduckgo.com/?q=$enc&iax=images&ia=images&kp=1"
        }
    }

    val web = remember {
        WebView(ctx).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            webViewClient = WebViewClient()
            setOnLongClickListener { v ->
                val r = (v as WebView).hitTestResult
                val extra = r.extra
                if ((r.type == WebView.HitTestResult.IMAGE_TYPE || r.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) &&
                    !extra.isNullOrEmpty()
                ) { picked = extra; true } else false
            }
            loadUrl(urlFor(0))
        }
    }
    DisposableEffect(Unit) { onDispose { try { web.destroy() } catch (_: Throwable) {} } }

    BackHandler { if (web.canGoBack()) web.goBack() else vm.coverFromWeb() }

    Box(
        Modifier.fillMaxSize().background(t.bar.copy(alpha = 1f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    ) {
        Column(Modifier.fillMaxSize()) {
            TopBar("Buscar en la web", { if (web.canGoBack()) web.goBack() else vm.coverFromWeb() }) {
                IconBtn(I.Close, { vm.coverFromWeb() })
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Google", "Bing", "DuckDuckGo").forEachIndexed { i, n ->
                    Pill(n, engine == i) { engine = i; web.loadUrl(urlFor(i)) }
                }
            }
            Spacer(Modifier.height(6.dp))
            MText(
                "Toca una imagen para verla en grande y mantenla pulsada para usarla como portada.",
                12, color = t.textDim, modifier = Modifier.padding(horizontal = 16.dp), maxLines = 2
            )
            Spacer(Modifier.height(6.dp))
            AndroidView(factory = { web }, modifier = Modifier.weight(1f).fillMaxWidth())
        }
    }

    val p = picked
    if (p != null) {
        MuseDialog("Usar esta imagen", { picked = null }, "Usar", {
            picked = null
            vm.stageFromUrl(p, null, 3)
        }) {
            MText("¿Quieres usarla como portada? Podrás recortarla antes de guardar.", 14, maxLines = 4)
        }
    }
}
