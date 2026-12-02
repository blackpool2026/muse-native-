package com.blackpool2026.muse.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Barra seguidora: una línea fina con flechas arriba/abajo y una perilla blanca.
 * Se mueve sola al desplazar la lista y se puede arrastrar para saltar a cualquier posición.
 * Muestra una burbuja con la letra / posición mientras se arrastra.
 *
 * @param total      número total de elementos de la lista
 * @param firstVisible índice del primer elemento visible (incluye cabecera si la hay)
 * @param offset     elementos que van antes de la lista real (cabecera)
 * @param scrollTo   salta a un índice
 * @param label      texto de la burbuja para el elemento n
 */
@Composable
fun FastScrollBox(
    total: Int,
    firstVisible: () -> Int,
    scrollTo: suspend (Int) -> Unit,
    label: (Int) -> String,
    modifier: Modifier = Modifier,
    offset: Int = 0,
    content: @Composable () -> Unit
) {
    Box(modifier) {
        content()
        if (total > 12) Track(total, firstVisible, scrollTo, label, offset)
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.Track(
    total: Int, firstVisible: () -> Int, scrollTo: suspend (Int) -> Unit,
    label: (Int) -> String, offset: Int
) {
    val t = LocalMuse.current
    val scope = rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    var dragFrac by remember { mutableStateOf(0f) }
    var lastMove by remember { mutableStateOf(0L) }
    var idle by remember { mutableStateOf(false) }
    val cur = (firstVisible() - offset).coerceIn(0, (total - 1).coerceAtLeast(0))
    val frac = if (dragging) dragFrac else if (total > 1) cur / (total - 1f) else 0f
    LaunchedEffect(cur, dragging) {
        idle = false
        lastMove = System.currentTimeMillis()
        if (!dragging) { delay(1600); idle = true }
    }
    val alpha by animateFloatAsState(if (dragging || !idle) 1f else 0.28f, tween(300), label = "fsAlpha")
    val density = LocalDensity.current
    val knob = 30.dp
    val chev = 22.dp
    BoxWithConstraints(
        Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(40.dp)
            .padding(top = 10.dp, bottom = 10.dp)
    ) {
        val trackPx = with(density) { (maxHeight - chev * 2 - knob).toPx() }.coerceAtLeast(1f)
        val chevPx = with(density) { chev.toPx() }
        // Zona táctil: franja completa
        Box(
            Modifier.fillMaxHeight().width(40.dp)
                .pointerInput(total) {
                    detectDragGestures(
                        onDragStart = { o ->
                            dragging = true
                            val f = ((o.y - chevPx - with(density) { knob.toPx() } / 2) / trackPx).coerceIn(0f, 1f)
                            dragFrac = f
                            scope.launch { scrollTo(offset + (f * (total - 1)).roundToInt()) }
                        },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                        onDrag = { change, _ ->
                            change.consume()
                            val f = ((change.position.y - chevPx - with(density) { knob.toPx() } / 2) / trackPx).coerceIn(0f, 1f)
                            dragFrac = f
                            scope.launch { scrollTo(offset + (f * (total - 1)).roundToInt()) }
                        }
                    )
                }
        )
        // Línea + flechas
        Canvas(Modifier.fillMaxHeight().width(40.dp).alpha(alpha)) {
            val cx = size.width / 2
            val line = Color.White.copy(alpha = 0.55f)
            drawLine(line, Offset(cx, chevPx), Offset(cx, size.height - chevPx), 2.dp.toPx(), StrokeCap.Round)
            val w = 6.dp.toPx(); val h = 4.dp.toPx(); val sw = 2.2.dp.toPx()
            val yTop = chevPx * 0.55f
            drawLine(line, Offset(cx - w, yTop + h), Offset(cx, yTop), sw, StrokeCap.Round)
            drawLine(line, Offset(cx + w, yTop + h), Offset(cx, yTop), sw, StrokeCap.Round)
            val yBot = size.height - chevPx * 0.55f
            drawLine(line, Offset(cx - w, yBot - h), Offset(cx, yBot), sw, StrokeCap.Round)
            drawLine(line, Offset(cx + w, yBot - h), Offset(cx, yBot), sw, StrokeCap.Round)
        }
        // Perilla
        val knobY = chevPx + frac * trackPx
        Box(
            Modifier.align(Alignment.TopCenter)
                .offset { IntOffset(0, knobY.roundToInt()) }
                .alpha(alpha)
                .size(if (dragging) 34.dp else knob)
                .shadow(6.dp, CircleShape)
                .clip(CircleShape)
                .background(Color.White)
        )
        // Burbuja
        if (dragging) {
            val txt = label((frac * (total - 1)).roundToInt().coerceIn(0, total - 1))
            Box(
                Modifier.align(Alignment.TopEnd)
                    .offset { IntOffset(-with(density) { 50.dp.toPx() }.roundToInt(), (knobY - with(density) { 6.dp.toPx() }).roundToInt()) }
                    .shadow(6.dp, RoundedCornerShape(14.dp))
                    .clip(RoundedCornerShape(14.dp))
                    .background(t.accent)
                    .widthIn(min = 44.dp)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) { MText(txt, 18, FontWeight.Bold, Color.Black, maxLines = 1) }
        }
    }
}
