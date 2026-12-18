package com.blackpool2026.muse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.blackpool2026.muse.MuseViewModel
import com.blackpool2026.muse.Route
import com.blackpool2026.muse.data.Library
import com.blackpool2026.muse.data.fmtTime
import com.blackpool2026.muse.player.PlayerUi

/** Pantalla ancha (PC, Chromebook, tableta, ventana grande): se usa la interfaz de escritorio. */
@Composable
fun isWide(): Boolean = LocalConfiguration.current.screenWidthDp >= 840

private fun goTab(vm: MuseViewModel, tab: Int) {
    while (vm.pop()) { /* vuelve a la pantalla principal */ }
    vm.tab = tab
    vm.playerOpen = false
    vm.clearSelection()
}

private fun goRoute(vm: MuseViewModel, r: Route) {
    while (vm.pop()) { /* vuelve a la pantalla principal */ }
    vm.playerOpen = false
    vm.push(r)
}

@Composable
private fun NavRow(icon: I, label: String, selected: Boolean, onClick: () -> Unit) {
    val t = LocalMuse.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) t.accent.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Ic(icon, if (selected) t.accent else t.textDim, 22.dp)
        Spacer(Modifier.width(14.dp))
        MText(label, 15, if (selected) FontWeight.Bold else FontWeight.Medium, if (selected) t.accent else t.text)
    }
}

/** Barra lateral de navegación (equivale a la barra inferior del móvil). */
@Composable
fun SideNav(vm: MuseViewModel) {
    val t = LocalMuse.current
    val home = vm.current == null
    Column(
        Modifier.width(236.dp).fillMaxHeight().background(t.bar)
            .statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(vertical = 14.dp)
    ) {
        MText("Muse", 26, FontWeight.ExtraBold, t.accent, Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        Spacer(Modifier.height(10.dp))
        NavRow(I.Home, "Inicio", home && vm.tab == 0) { goTab(vm, 0) }
        NavRow(I.Note, "Canciones", home && vm.tab == 1) { goTab(vm, 1) }
        NavRow(I.Album, "Álbumes", home && vm.tab == 2) { goTab(vm, 2) }
        NavRow(I.Person, "Artistas", home && vm.tab == 3) { goTab(vm, 3) }
        NavRow(I.Lists, "Listas", home && vm.tab == 4) { goTab(vm, 4) }
        NavRow(I.Heart, "Favoritas", home && vm.tab == 5) { goTab(vm, 5) }
        Spacer(Modifier.height(14.dp))
        MText("MÁS", 11, FontWeight.Bold, t.textDim, Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
        NavRow(I.Info, "Tu resumen", vm.current == Route.Stats) { goRoute(vm, Route.Stats) }
        NavRow(I.Palette, "Temas", vm.current == Route.Themes) { goRoute(vm, Route.Themes) }
        NavRow(I.Tune, "Ecualizador", vm.current == Route.Eq) { goRoute(vm, Route.Eq) }
        NavRow(I.Settings, "Ajustes", vm.current == Route.Settings) { goRoute(vm, Route.Settings) }
        Spacer(Modifier.height(18.dp))
        MText(
            "Atajos de teclado\nEspacio: pausa / reproducir\nCtrl + → / ←: siguiente / anterior\nCtrl + F: buscar\nCtrl + S: aleatorio\nEsc: volver",
            11, color = t.textDim, modifier = Modifier.padding(horizontal = 24.dp), maxLines = 8
        )
    }
}

/** Barra de reproducción de escritorio: portada, controles, progreso y acceso al reproductor grande. */
@Composable
fun DesktopPlayerBar(vm: MuseViewModel, ui: PlayerUi) {
    val t = LocalMuse.current
    @Suppress("UNUSED_VARIABLE") val refresh = vm.songs
    val song = Library.byId[ui.mediaId] ?: return
    val pos by rememberPosition(vm, ui)
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val dur = ui.durationMs.coerceAtLeast(1L)
    val frac = if (dragging) dragValue else (pos.toFloat() / dur).coerceIn(0f, 1f)
    val shown = if (dragging) (dragValue * dur).toLong() else pos
    Column(Modifier.fillMaxWidth().background(t.bar)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(t.stroke))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clickable { vm.playerOpen = true }, verticalAlignment = Alignment.CenterVertically) {
                CoverImage(song, 60.dp, shape = RoundedCornerShape(10.dp))
                Spacer(Modifier.width(14.dp))
                Column {
                    MText(song.title, 15, FontWeight.SemiBold)
                    MText(song.artist, 13, color = t.textDim)
                }
            }
            Column(Modifier.weight(1.6f), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconBtn(I.Shuffle, { vm.conn.toggleShuffle() }, if (ui.shuffle) t.accent else t.textDim, 22.dp, 40.dp)
                    IconBtn(I.Prev, { vm.conn.prev() }, size = 26.dp, box = 44.dp)
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(t.accent).clickable { vm.conn.toggle() },
                        contentAlignment = Alignment.Center
                    ) { Ic(if (ui.playing) I.Pause else I.Play, t.onAccent, 26.dp) }
                    IconBtn(I.Next, { vm.conn.next() }, size = 26.dp, box = 44.dp)
                    IconBtn(
                        if (ui.repeat == 1) I.RepeatOne else I.Repeat, { vm.conn.cycleRepeat() },
                        if (ui.repeat != 0) t.accent else t.textDim, 22.dp, 40.dp
                    )
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    MText(fmtTime(shown), 12, color = t.textDim, modifier = Modifier.width(44.dp))
                    Slider(
                        value = frac,
                        onValueChange = { dragging = true; dragValue = it },
                        onValueChangeFinished = { vm.conn.seekTo((dragValue * dur).toLong()); dragging = false },
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(thumbColor = t.accent, activeTrackColor = t.accent, inactiveTrackColor = t.stroke)
                    )
                    MText(fmtTime(ui.durationMs), 12, color = t.textDim, modifier = Modifier.width(44.dp))
                }
            }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                IconBtn(I.Queue, { vm.playerOpen = true }, t.text, 24.dp, 44.dp)
            }
        }
        Spacer(Modifier.navigationBarsPadding())
    }
}

