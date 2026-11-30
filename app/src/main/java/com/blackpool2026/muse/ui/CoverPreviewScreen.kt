package com.blackpool2026.muse.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import com.blackpool2026.muse.MuseViewModel

/** Vista previa antes de guardar: recortar un cuadrado arrastrando, o mostrar la imagen entera. */
@Composable
fun CoverPreview(vm: MuseViewModel) {
    val t = LocalMuse.current
    val bmp = vm.coverStaged ?: return
    BackHandler { vm.cancelPreview() }
    val img = remember(bmp) { bmp.asImageBitmap() }
    var fit by remember(bmp) { mutableStateOf(false) }
    var ox by remember(bmp) { mutableFloatStateOf(0f) }
    var oy by remember(bmp) { mutableFloatStateOf(0f) }
    var boxPx by remember { mutableIntStateOf(1) }
    val ratio = bmp.width.toFloat() / bmp.height
    val square = kotlin.math.abs(ratio - 1f) < 0.03f

    Box(
        Modifier.fillMaxSize().background(t.bar.copy(alpha = 1f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    ) {
        Column(Modifier.fillMaxSize()) {
            TopBar("Ajustar portada", { vm.cancelPreview() })
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(18.dp))
                        .border(1.dp, t.stroke, RoundedCornerShape(18.dp))
                        .onSizeChanged { boxPx = it.width.coerceAtLeast(1) }
                        .pointerInput(fit, ratio, boxPx) {
                            if (!fit && !square) detectDragGestures { change, drag ->
                                change.consume()
                                if (ratio > 1f) {
                                    val range = boxPx * ratio - boxPx
                                    if (range > 1f) ox = (ox - 2f * drag.x / range).coerceIn(-1f, 1f)
                                } else {
                                    val range = boxPx / ratio - boxPx
                                    if (range > 1f) oy = (oy - 2f * drag.y / range).coerceIn(-1f, 1f)
                                }
                            }
                        }
                ) {
                    if (fit) {
                        Image(img, null, Modifier.fillMaxSize().blur(28.dp), contentScale = ContentScale.Crop)
                        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
                        Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    } else {
                        Image(
                            img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                            alignment = BiasAlignment(ox, oy)
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                if (!square) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("Recortar", !fit) { fit = false }
                        Pill("Imagen entera", fit) { fit = true }
                    }
                    Spacer(Modifier.height(8.dp))
                    MText(
                        if (fit) "Se verá la imagen completa sobre un fondo difuminado."
                        else "Arrastra la imagen para elegir qué parte queda en la portada.",
                        13, color = t.textDim, maxLines = 3
                    )
                } else {
                    MText("La imagen ya es cuadrada.", 13, color = t.textDim)
                }
                Spacer(Modifier.height(18.dp))
                SwitchRow(
                    "Guardar también en el archivo de música",
                    "Así la portada no se pierde al desinstalar. Solo funciona con MP3.", vm.coverEmbed
                ) { vm.coverEmbed = it }
                Spacer(Modifier.height(10.dp))
                ActionButton("Guardar portada", I.Check, { vm.confirmCover(fit, ox, oy) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
