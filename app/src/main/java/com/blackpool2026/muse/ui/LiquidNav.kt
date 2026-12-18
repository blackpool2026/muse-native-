package com.blackpool2026.muse.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.blackpool2026.muse.MuseViewModel
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Barra inferior «líquida»: la sección activa va en un círculo de color que flota dentro de una curva de la barra.
 * Al cambiar de sección el círculo se desliza con un resorte y la curva lo sigue, estirándose un poco al moverse.
 */
@Composable
fun BottomNav(vm: MuseViewModel) {
    val t = LocalMuse.current
    val density = LocalDensity.current
    val reduce = LocalReduceFx.current
    val items = listOf(
        I.Home to "Inicio", I.Note to "Canciones", I.Album to "Álbumes", I.Person to "Artistas", I.Lists to "Listas", I.Heart to "Favoritas"
    )
    Column(Modifier.fillMaxWidth()) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(72.dp)) {
            val wPx = with(density) { maxWidth.toPx() }
            val itemW = wPx / items.size
            val cx = remember { Animatable(itemW * (vm.tab + 0.5f)) }
            LaunchedEffect(vm.tab, wPx) {
                cx.animateTo(
                    itemW * (vm.tab + 0.5f),
                    spring(dampingRatio = if (reduce) 1f else 0.62f, stiffness = Spring.StiffnessLow)
                )
            }
            // Barra con la muesca curva bajo el círculo.
            Canvas(Modifier.fillMaxSize()) {
                val x = cx.value
                val stretch = min(1f, abs(x - itemW * (vm.tab + 0.5f)) / itemW)
                val d = 47.dp.toPx() * (1f - 0.3f * stretch)
                val hw = 54.dp.toPx()
                val s = 30.dp.toPx()
                val p = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(x - hw, 0f)
                    cubicTo(x - hw + s, 0f, x - s, d, x, d)
                    cubicTo(x + s, d, x + hw - s, 0f, x + hw, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(p, t.bar)
            }
            // Secciones.
            Row(Modifier.fillMaxSize()) {
                items.forEachIndexed { i, item ->
                    val sel = vm.tab == i
                    val tint by animateColorAsState(if (sel) t.accent else t.textDim, tween(260), label = "navTint")
                    val iconA by animateFloatAsState(if (sel) 0f else 1f, tween(200), label = "navIcon")
                    Box(
                        Modifier.weight(1f).fillMaxHeight().bounceClick({ vm.tab = i; vm.clearSelection() }),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Box(
                            Modifier.align(Alignment.Center).offset(y = (-8).dp)
                                .graphicsLayer { alpha = iconA; scaleX = 0.6f + 0.4f * iconA; scaleY = 0.6f + 0.4f * iconA }
                        ) { Ic(item.first, tint, 24.dp) }
                        MText(
                            item.second, 11, if (sel) FontWeight.Bold else FontWeight.Normal, tint,
                            Modifier.padding(bottom = 8.dp)
                        )
                    }
                }
            }
            // Círculo de la sección activa.
            Box(
                Modifier
                    .offset { IntOffset((cx.value - 26.dp.toPx()).roundToInt(), (-11).dp.roundToPx()) }
                    .graphicsLayer {
                        val m = min(1f, abs(cx.value - itemW * (vm.tab + 0.5f)) / itemW)
                        scaleX = 1f + 0.16f * m
                        scaleY = 1f - 0.10f * m
                    }
                    .size(52.dp)
                    .shadow(12.dp, CircleShape, ambientColor = t.accent, spotColor = t.accent)
                    .clip(CircleShape)
                    .background(t.accent),
                contentAlignment = Alignment.Center
            ) { AnimIc(items[vm.tab.coerceIn(0, items.size - 1)].first, t.onAccent, 26.dp) }
        }
        // Zona de la barra de navegación del sistema, del mismo color.
        Spacer(Modifier.fillMaxWidth().background(t.bar).navigationBarsPadding())
    }
}
