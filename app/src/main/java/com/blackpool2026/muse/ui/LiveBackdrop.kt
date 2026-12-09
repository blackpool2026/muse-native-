package com.blackpool2026.muse.ui

import android.graphics.Bitmap
import android.graphics.Color as AColor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.blackpool2026.muse.MuseViewModel
import com.blackpool2026.muse.data.Covers
import com.blackpool2026.muse.data.Library
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Fondo vivo: manchas de color sacadas de la portada de la canción actual que flotan despacio detrás de la app.
 * Sólo se mueven mientras suena música y se apagan con «Efectos reducidos».
 */
@Composable
fun LiveBackdrop(vm: MuseViewModel, t: MuseColors) {
    if (LocalReduceFx.current || !vm.settings.liveBg) return
    val ui by vm.conn.state.collectAsState()
    val ctx = LocalContext.current
    val song = Library.byId[ui.mediaId]
    val key = song?.coverKey
    val cols by produceState(listOf(t.accent, t.accent, t.accent), key, Covers.customRev, t.accent) {
        val s = song
        value = if (s == null) listOf(t.accent, t.accent, t.accent) else withContext(CoverDispatcher) {
            try {
                dominantColors(Covers.get(ctx, s, 48), t.accent)
            } catch (_: Throwable) { listOf(t.accent, t.accent, t.accent) }
        }
    }
    val c0 = animateColorAsState(cols[0], tween(1200), label = "bd0")
    val c1 = animateColorAsState(cols[1], tween(1200), label = "bd1")
    val c2 = animateColorAsState(cols[2], tween(1200), label = "bd2")
    val show = animateFloatAsState(if (song != null) 1f else 0f, tween(900), label = "bdShow")

    // Fase de la deriva: 0..1 y vuelve a empezar; las posiciones usan seno/coseno, así que el salto no se nota.
    val drift = remember { Animatable(0f) }
    LaunchedEffect(ui.playing) {
        if (ui.playing) {
            while (true) {
                drift.animateTo(1f, tween(45000, easing = LinearEasing))
                drift.snapTo(0f)
            }
        }
    }
    val base = if (t.dark) 0.50f else 0.32f
    val k = if (t.isImage) 0.7f else 1f
    Canvas(Modifier.fillMaxSize()) {
        val a = show.value * base * k
        if (a <= 0.01f) return@Canvas
        val p = drift.value * 6.2831855f
        val w = size.width
        val h = size.height
        val r = max(w, h) * 0.7f
        fun blob(c: Color, cx: Float, cy: Float, alpha: Float) {
            val center = Offset(cx, cy)
            drawCircle(
                brush = Brush.radialGradient(listOf(c.copy(alpha = alpha), Color.Transparent), center = center, radius = r),
                radius = r, center = center
            )
        }
        blob(c0.value, w * (0.15f + 0.12f * sin(p)), h * (0.10f + 0.07f * cos(p)), a)
        blob(c1.value, w * (0.95f + 0.10f * cos(p + 1.7f)), h * (0.55f + 0.10f * sin(p + 0.9f)), a * 0.85f)
        blob(c2.value, w * (0.30f + 0.14f * sin(p + 3.1f)), h * (1.00f + 0.06f * cos(p + 2.2f)), a * 0.75f)
    }
}

/** Tres colores vivos y distintos de una portada (minúscula), o variantes del acento si es gris. */
private fun dominantColors(bmp: Bitmap?, fallback: Color): List<Color> {
    if (bmp == null) return listOf(fallback, fallback, fallback)
    val sm = Bitmap.createScaledBitmap(bmp, 24, 24, true)
    val bins = 12
    val wSum = FloatArray(bins); val rS = FloatArray(bins); val gS = FloatArray(bins); val bS = FloatArray(bins)
    val hsv = FloatArray(3)
    for (x in 0 until 24) for (y in 0 until 24) {
        val px = sm.getPixel(x, y)
        AColor.colorToHSV(px, hsv)
        val wgt = hsv[1] * hsv[2] * hsv[2]
        if (wgt < 0.02f) continue
        val b = ((hsv[0] / 360f) * bins).toInt().coerceIn(0, bins - 1)
        wSum[b] += wgt
        rS[b] += AColor.red(px) * wgt; gS[b] += AColor.green(px) * wgt; bS[b] += AColor.blue(px) * wgt
    }
    val order = (0 until bins).sortedByDescending { wSum[it] }
    val picked = ArrayList<Int>()
    for (b in order) {
        if (wSum[b] <= 0f) break
        val far = picked.all { p -> val d = abs(p - b); minOf(d, bins - d) >= 2 }
        if (far) picked.add(b)
        if (picked.size == 3) break
    }
    if (picked.isEmpty()) return listOf(fallback, fallback.copy(alpha = 1f), fallback)
    val out = picked.map { b ->
        val w = wSum[b]
        val c = AColor.rgb((rS[b] / w).toInt().coerceIn(0, 255), (gS[b] / w).toInt().coerceIn(0, 255), (bS[b] / w).toInt().coerceIn(0, 255))
        AColor.colorToHSV(c, hsv)
        hsv[1] = (hsv[1] * 1.15f).coerceIn(0.35f, 1f)
        hsv[2] = hsv[2].coerceIn(0.55f, 1f)
        Color(AColor.HSVToColor(hsv))
    }
    return listOf(out[0], out.getOrElse(1) { out[0] }, out.getOrElse(2) { out[0] })
}
