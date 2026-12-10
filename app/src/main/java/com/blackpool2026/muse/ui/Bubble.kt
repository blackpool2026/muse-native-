package com.blackpool2026.muse.ui

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.blackpool2026.muse.MuseViewModel
import com.blackpool2026.muse.data.Library
import com.blackpool2026.muse.data.Song
import com.blackpool2026.muse.player.PlayerUi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Mini reproductor en forma de burbuja: la portada con un anillo de progreso, que se arrastra por la pantalla
 * y se pega al borde. Al tocarla se abre una píldora con los controles; se cierra sola a los pocos segundos.
 */
@Composable
fun MiniBubble(vm: MuseViewModel, ui: PlayerUi) {
    val t = LocalMuse.current
    @Suppress("UNUSED_VARIABLE") val refresh = vm.songs
    val song = Library.byId[ui.mediaId] ?: return
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("muse_ui", Context.MODE_PRIVATE) }
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val reduce = LocalReduceFx.current
    val pos by rememberPosition(vm, ui)
    val frac = if (ui.durationMs > 0) (pos.toFloat() / ui.durationMs).coerceIn(0f, 1f) else 0f

    var expanded by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(expanded, tick) { if (expanded) { delay(4500); expanded = false } }
    LaunchedEffect(vm.playerOpen) { if (vm.playerOpen) expanded = false }

    // En reposo (pausada unos segundos o recién abierta la app) la burbuja se encoge y se esconde a medias en el borde.
    var rest by remember { mutableStateOf(!ui.playing) }
    LaunchedEffect(ui.playing, expanded, tick) {
        if (ui.playing) rest = false
        else if (!expanded) { delay(6000); rest = true }
    }
    val restF by animateFloatAsState(
        if (rest && !expanded) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow), label = "rest"
    )

    val rot = remember { Animatable(0f) }
    LaunchedEffect(ui.playing, reduce) {
        if (ui.playing && !reduce) {
            while (true) rot.animateTo(rot.value + 360f, tween(14000, easing = LinearEasing))
        }
    }

    val fx = remember { Animatable(prefs.getFloat("bfx", 1f)) }
    val fy = remember { Animatable(prefs.getFloat("bfy", 1f)) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val sizePx = with(density) { 60.dp.toPx() }
        val mPx = with(density) { 12.dp.toPx() }
        val spanX = (with(density) { maxWidth.toPx() } - sizePx - 2 * mPx).coerceAtLeast(1f)
        val spanY = (with(density) { maxHeight.toPx() } - sizePx - 2 * mPx).coerceAtLeast(1f)

        AnimatedContent(
            targetState = expanded,
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopStart,
            transitionSpec = {
                (fadeIn(tween(150)) + scaleIn(
                    animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.6f
                )) togetherWith (fadeOut(tween(100)) + scaleOut(targetScale = 0.6f))
            },
            label = "bubble"
        ) { open ->
            if (open) {
                Box(
                    Modifier
                        .offset { IntOffset(0, (fy.value * spanY + mPx).roundToInt()) }
                        .padding(horizontal = 12.dp)
                        .fillMaxWidth()
                        .height(60.dp)
                        .shadow(10.dp, RoundedCornerShape(30.dp))
                        .clip(RoundedCornerShape(30.dp))
                        .background(t.bar)
                        .border(1.dp, t.stroke, RoundedCornerShape(30.dp))
                ) {
                CoverBackdrop(song, Modifier.matchParentSize(), 0.5f)
                Row(Modifier.fillMaxSize().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.clickable { vm.playerOpen = true }) { RingCover(song, 50.dp, frac, ui.playing) { 0f } }
                    Column(Modifier.weight(1f).clickable { vm.playerOpen = true }.padding(horizontal = 10.dp)) {
                        MText(song.title, 14, FontWeight.SemiBold)
                        MText(song.artist, 12, color = t.textDim)
                    }
                    IconBtn(I.Prev, { vm.conn.prev(); tick++ })
                    IconBtn(if (ui.playing) I.Pause else I.Play, { vm.conn.toggle(); tick++ }, t.accent, 30.dp, 48.dp)
                    IconBtn(I.Next, { vm.conn.next(); tick++ })
                }
                }
            } else {
                Box(
                    Modifier
                        .offset { IntOffset((fx.value * spanX + mPx).roundToInt(), (fy.value * spanY + mPx).roundToInt()) }
                        .graphicsLayer {
                            val r = if (reduce) (if (rest) 1f else 0f) else restF
                            scaleX = 1f - 0.35f * r; scaleY = scaleX
                            alpha = 1f - 0.55f * r
                            translationX = (if (fx.value > 0.5f) 1f else -1f) * r * (sizePx * 0.42f + mPx)
                        }
                        .shadow(10.dp, CircleShape, ambientColor = t.accent, spotColor = t.accent)
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = { rest = false; expanded = true }, onLongPress = { rest = false; vm.playerOpen = true })
                        }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { rest = false },
                                onDragEnd = {
                                    scope.launch {
                                        fx.animateTo(
                                            if (fx.value > 0.5f) 1f else 0f,
                                            spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow)
                                        )
                                        prefs.edit().putFloat("bfx", fx.value).putFloat("bfy", fy.value).apply()
                                    }
                                },
                                onDrag = { change, d ->
                                    change.consume()
                                    scope.launch {
                                        fx.snapTo((fx.value + d.x / spanX).coerceIn(0f, 1f))
                                        fy.snapTo((fy.value + d.y / spanY).coerceIn(0f, 1f))
                                    }
                                }
                            )
                        }
                ) { RingCover(song, 60.dp, frac, ui.playing) { rot.value } }
            }
        }
    }
}

/** Portada redonda con anillo de progreso alrededor; en pausa muestra un play encima. */
@Composable
private fun RingCover(song: Song, size: Dp, frac: Float, playing: Boolean, rotation: () -> Float) {
    val t = LocalMuse.current
    Box(Modifier.size(size).clip(CircleShape).background(t.bar), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 3.dp.toPx()
            val tl = Offset(w / 2, w / 2)
            val sz = Size(this.size.width - w, this.size.height - w)
            drawArc(t.stroke, 0f, 360f, false, tl, sz, style = Stroke(w))
            drawArc(t.accent, -90f, 360f * frac, false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
        }
        Box(Modifier.size(size - 11.dp).graphicsLayer { rotationZ = rotation() }) {
            CoverImage(song, size - 11.dp, shape = CircleShape)
        }
        if (!playing) {
            Box(
                Modifier.size(size - 11.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.38f)),
                contentAlignment = Alignment.Center
            ) { Ic(I.Play, Color.White, size / 2.6f) }
        }
    }
}
