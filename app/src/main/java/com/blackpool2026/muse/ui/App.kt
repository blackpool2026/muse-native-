package com.blackpool2026.muse.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AColor
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.blackpool2026.muse.MuseViewModel
import com.blackpool2026.muse.Route
import com.blackpool2026.muse.data.Library
import com.blackpool2026.muse.player.PlayerUi
import kotlinx.coroutines.delay

@Composable
fun MuseRoot(vm: MuseViewModel, askPerm: () -> Unit, openSettings: () -> Unit) {
    val ctxRoot = LocalContext.current
    val st = vm.settings
    val imgRes = if (st.themeId == Themes.CUSTOM_IMAGE) 0 else (Themes.find(st.themeId)?.imageRes ?: 0)
    val isImg = st.themeId == Themes.CUSTOM_IMAGE || imgRes != 0
    // Brillo medio de la imagen de fondo, para elegir texto claro u oscuro automáticamente.
    val luma by produceState(0.25f, st.themeId, st.imgRev, imgRes) {
        value = if (!isImg) 0.25f else withContext(Dispatchers.IO) {
            sampleLuma(ctxRoot, imgRes, if (st.themeId == Themes.CUSTOM_IMAGE) vm.custom else null)
        }
    }
    val t = remember(vm.settings, vm.custom, luma) { resolveTheme(vm.settings, vm.custom, luma) }
    val act = ctxRoot as? ComponentActivity
    LaunchedEffect(t.dark) {
        val style = if (t.dark) SystemBarStyle.dark(AColor.TRANSPARENT)
        else SystemBarStyle.light(AColor.TRANSPARENT, AColor.TRANSPARENT)
        act?.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
    val bar = t.bar.copy(alpha = 1f)
    val scheme = remember(t) {
        if (t.dark) darkColorScheme(
            primary = t.accent, onPrimary = t.onAccent, background = bar, onBackground = t.text,
            surface = bar, onSurface = t.text, surfaceVariant = bar, onSurfaceVariant = t.textDim,
            surfaceContainer = bar, surfaceContainerHigh = bar, surfaceContainerHighest = bar
        ) else lightColorScheme(
            primary = t.accent, onPrimary = t.onAccent, background = bar, onBackground = t.text,
            surface = bar, onSurface = t.text, surfaceVariant = bar, onSurfaceVariant = t.textDim,
            surfaceContainer = bar, surfaceContainerHigh = bar, surfaceContainerHighest = bar
        )
    }
    val reduceFx = remember(st.fxMode) { resolveReduced(ctxRoot, st.fxMode) }
    CompositionLocalProvider(LocalMuse provides t, LocalReduceFx provides reduceFx) {
        MaterialTheme(colorScheme = scheme) {
            Box(Modifier.fillMaxSize()) {
                MuseBackground(t)
                if (vm.hasPerm) LiveBackdrop(vm, t)
                if (!vm.hasPerm) PermissionScreen(askPerm, openSettings) else MainContent(vm)
            }
        }
    }
}

/** Brillo medio (0..1) de una imagen, leyéndola en pequeño. */
private fun sampleLuma(ctx: Context, res: Int, path: String?): Float = try {
    fun decode(o: BitmapFactory.Options): Bitmap? =
        if (res != 0) BitmapFactory.decodeResource(ctx.resources, res, o) else BitmapFactory.decodeFile(path, o)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    decode(bounds)
    var s = 1
    while (bounds.outWidth / (s * 2) >= 64) s *= 2
    val b = decode(BitmapFactory.Options().apply { inSampleSize = s })
    if (b == null) 0.25f else {
        val sm = Bitmap.createScaledBitmap(b, 16, 16, true)
        var sum = 0f
        for (x in 0 until 16) for (y in 0 until 16) {
            val p = sm.getPixel(x, y)
            sum += (0.299f * AColor.red(p) + 0.587f * AColor.green(p) + 0.114f * AColor.blue(p)) / 255f
        }
        sum / 256f
    }
} catch (_: Throwable) { 0.25f }

@Composable
fun PermissionScreen(askPerm: () -> Unit, openSettings: () -> Unit) {
    val t = LocalMuse.current
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Ic(I.Note, t.accent, 84.dp)
        Spacer(Modifier.height(20.dp))
        MText("Muse", 34, FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        MText(
            "Para mostrar tu música, Muse necesita permiso para leer los archivos de audio de tu teléfono. " +
                "También te pedirá permiso para mostrar los controles en la notificación.",
            15, color = t.textDim, maxLines = 6
        )
        Spacer(Modifier.height(28.dp))
        ActionButton("Dar permiso", I.Check, askPerm)
        Spacer(Modifier.height(12.dp))
        ActionButton("Abrir ajustes del sistema", I.Settings, openSettings, filled = false)
    }
}

@Composable
fun MainContent(vm: MuseViewModel) {
    val ui by vm.conn.state.collectAsState()
    val route = vm.current
    // Selector de imagen para portadas personalizadas (lo piden varios menús).
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.applyCover(uri) else vm.cancelCover()
    }
    LaunchedEffect(vm.coverStep) { if (vm.coverTargets != null && vm.coverStep == 1) coverPicker.launch("image/*") }
    val writeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        vm.permissionResult(r.resultCode == android.app.Activity.RESULT_OK)
    }
    LaunchedEffect(vm.permissionRequest) {
        vm.permissionRequest?.let {
            try { writeLauncher.launch(IntentSenderRequest.Builder(it).build()) } catch (_: Throwable) { vm.permissionResult(false) }
        }
    }
    LaunchedEffect(vm.hasPerm, vm.allFolders.size, vm.settings.onboarded) {
        if (!vm.settings.onboarded && vm.allFolders.isNotEmpty() && vm.current == null) vm.push(Route.FolderPicker)
    }
    BackHandler(enabled = vm.playerOpen || route != null || vm.selection.isNotEmpty() || vm.searchOpen) {
        when {
            vm.playerOpen -> vm.playerOpen = false
            vm.selection.isNotEmpty() -> vm.clearSelection()
            route != null -> vm.pop()
            vm.searchOpen -> { vm.searchOpen = false; vm.setQuery("") }
        }
    }
    val wide = isWide()
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize()) {
            if (wide) SideNav(vm)
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    AnimatedContent(
                        targetState = route,
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = {
                            val spr = spring<IntOffset>(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset.VisibilityThreshold)
                            if (targetState != null) {
                                // Entrar a una pantalla: llega desde la derecha y la anterior se aparta un poco.
                                (slideInHorizontally(spr) { w -> w / 4 } + fadeIn(tween(260))) togetherWith
                                    (slideOutHorizontally(spr) { w -> -w / 8 } + fadeOut(tween(160)))
                            } else {
                                // Volver: la pantalla actual sale hacia la derecha.
                                (slideInHorizontally(spr) { w -> -w / 8 } + fadeIn(tween(260))) togetherWith
                                    (slideOutHorizontally(spr) { w -> w / 4 } + fadeOut(tween(160)))
                            }
                        },
                        label = "route"
                    ) { r ->
                        if (r == null) HomeScreen(vm, ui)
                        else when (r) {
                            Route.Settings, Route.Themes, Route.Eq, Route.FolderPicker, Route.Help, Route.Stats -> SettingsScreen(vm, r)
                            else -> DetailScreen(vm, ui, r)
                        }
                    }
                }
                if (wide) DesktopPlayerBar(vm, ui) else MiniPlayer(vm, ui)
                if (!wide) {
                    if (route == null) BottomNav(vm) else Spacer(Modifier.navigationBarsPadding())
                }
            }
        }
        AnimatedVisibility(
            visible = vm.playerOpen,
            enter = slideInVertically(
                spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset.VisibilityThreshold)
            ) { it } + fadeIn(tween(220)),
            exit = slideOutVertically(
                spring(dampingRatio = 0.95f, stiffness = Spring.StiffnessMedium, visibilityThreshold = IntOffset.VisibilityThreshold)
            ) { it } + fadeOut(tween(180))
        ) {
            if (wide) {
                // En pantalla ancha el reproductor grande es una ventana centrada sobre un fondo atenuado.
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))
                        .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { vm.playerOpen = false },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier.widthIn(max = 620.dp).fillMaxHeight()
                            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { }
                    ) { PlayerScreen(vm, ui) }
                }
            } else PlayerScreen(vm, ui)
        }
        val ids = vm.pickerIds
        if (ids != null) PlaylistPicker(vm, ids)
        if (vm.coverTargets != null) {
            if (vm.coverStaged != null) CoverPreview(vm)
            else when (vm.coverStep) {
                0 -> CoverChooser(vm)
                2 -> CoverSearchScreen(vm)
                3 -> CoverWebScreen(vm)
                else -> {}
            }
            if (vm.coverBusy) BusyOverlay()
        }
        vm.tagEditSongs?.let { TagEditor(vm, it) }
        vm.tagProgress?.let { TagProgressCard(vm, it) }
        vm.pendingTutorial?.let { TutorialDialog(vm, it) }
    }
}

/** Posición de reproducción actualizada mientras suena. */
@Composable
fun rememberPosition(vm: MuseViewModel, ui: PlayerUi): State<Long> {
    val s = remember { mutableStateOf(0L) }
    LaunchedEffect(ui.playing, ui.mediaId) {
        s.value = vm.conn.position()
        while (ui.playing) {
            // Con la pantalla apagada o la app en segundo plano no se actualiza (ahorra batería).
            delay(if (vm.foreground) 400L else 2000L)
            if (vm.foreground) s.value = vm.conn.position()
        }
    }
    return s
}

@Composable
fun MiniPlayer(vm: MuseViewModel, ui: PlayerUi) {
    val t = LocalMuse.current
    @Suppress("UNUSED_VARIABLE") val refresh = vm.songs
    val song = Library.byId[ui.mediaId]
    if (song == null) return
    val pos by rememberPosition(vm, ui)
    val frac = if (ui.durationMs > 0) (pos.toFloat() / ui.durationMs).coerceIn(0f, 1f) else 0f
    Column(Modifier.fillMaxWidth().background(t.bar)) {
        Box(Modifier.fillMaxWidth().height(2.dp).background(t.stroke)) {
            Box(Modifier.fillMaxWidth(frac).height(2.dp).background(t.accent))
        }
        Row(
            Modifier.fillMaxWidth().clickable { vm.playerOpen = true }.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CoverImage(song, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                MText(song.title, 14, FontWeight.SemiBold)
                MText(song.artist, 12, color = t.textDim)
            }
            IconBtn(I.Prev, { vm.conn.prev() })
            IconBtn(if (ui.playing) I.Pause else I.Play, { vm.conn.toggle() }, t.accent, 30.dp, 48.dp)
            IconBtn(I.Next, { vm.conn.next() })
        }
    }
}

@Composable
fun BottomNav(vm: MuseViewModel) {
    val t = LocalMuse.current
    val items = listOf(
        Triple(I.Note, "Canciones", 0), Triple(I.Album, "Álbumes", 1), Triple(I.Person, "Artistas", 2),
        Triple(I.Lists, "Listas", 3), Triple(I.Heart, "Favoritas", 4)
    )
    Row(Modifier.fillMaxWidth().background(t.bar).navigationBarsPadding().padding(vertical = 6.dp)) {
        items.forEach { (icon, label, idx) ->
            val sel = vm.tab == idx
            val tint by animateColorAsState(if (sel) t.accent else t.textDim, tween(260), label = "navTint")
            val pop by animateFloatAsState(
                if (sel) 1.18f else 1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium), label = "navPop"
            )
            Column(
                Modifier.weight(1f).bounceClick({ vm.tab = idx; vm.clearSelection() }).padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.graphicsLayer { scaleX = pop; scaleY = pop }) { Ic(icon, tint, 24.dp) }
                MText(label, 11, if (sel) FontWeight.Bold else FontWeight.Normal, tint)
            }
        }
    }
}
