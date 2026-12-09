package com.blackpool2026.muse.ui

import android.app.ActivityManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay

/** Sistema de movimiento de Muse: resortes suaves en todo, y un modo de efectos reducidos. */

/** True cuando los efectos pesados (fondo vivo, entradas escalonadas, rebotes) deben apagarse. */
val LocalReduceFx = compositionLocalOf { false }

/** Modo: 0 = automático (reduce en teléfonos justos), 1 = reducidos, 2 = completos. */
fun resolveReduced(ctx: Context, mode: Int): Boolean = when (mode) {
    1 -> true
    2 -> false
    else -> try {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        am.isLowRamDevice || android.os.Build.VERSION.SDK_INT < 28
    } catch (_: Throwable) { false }
}

/** Pulsación con rebote: el elemento se encoge un poco al tocarlo y vuelve con un resorte. */
fun Modifier.bounceClick(onClick: () -> Unit, shape: Shape = RectangleShape): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val reduce = LocalReduceFx.current
    val sc by animateFloatAsState(
        if (pressed && !reduce) 0.9f else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "press"
    )
    this
        .graphicsLayer { scaleX = sc; scaleY = sc }
        .clip(shape)
        .clickable(interactionSource = src, indication = LocalIndication.current, onClick = onClick)
}

/** Entrada escalonada de las primeras filas de una lista: aparecen subiendo con un resorte suave. */
fun Modifier.appear(index: Int): Modifier = composed {
    val reduce = LocalReduceFx.current
    if (reduce || index > 11) this
    else {
        val a = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            delay(index * 35L)
            a.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow))
        }
        this.graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 48f }
    }
}

/** Icono que se transforma al cambiar (play ↔ pausa, corazón, lista ↔ cuadrícula): rebote y fundido. */
@Composable
fun AnimIc(icon: I, tint: Color, size: Dp) {
    AnimatedContent(
        targetState = icon,
        transitionSpec = {
            (fadeIn(tween(170)) + scaleIn(
                animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
                initialScale = 0.55f
            )) togetherWith fadeOut(tween(90))
        },
        label = "animIc"
    ) { ic -> Ic(ic, tint, size) }
}
