package com.blackpool2026.muse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.blackpool2026.muse.MuseViewModel
import com.blackpool2026.muse.data.Duplicates
import com.blackpool2026.muse.data.Song
import com.blackpool2026.muse.data.fmtSize
import com.blackpool2026.muse.data.fmtTime
import com.blackpool2026.muse.data.plural

/** Canciones repetidas agrupadas. Se conserva la de mayor tamaño y las demás quedan marcadas para borrar. */
@Composable
fun DuplicatesScreen(vm: MuseViewModel) {
    val t = LocalMuse.current
    val groups = remember(vm.songs) { Duplicates.find(vm.songs) }
    var marked by remember(groups) { mutableStateOf(Duplicates.defaultMarked(groups)) }
    var confirm by remember { mutableStateOf(false) }
    val all = remember(groups) { groups.flatten() }
    val sel = all.filter { marked.contains(it.id) }
    val bytes = sel.sumOf { it.size }

    if (confirm) MuseDialog("¿Borrar ${plural(sel.size, "canción", "canciones")}?", { confirm = false }, "Borrar", {
        confirm = false; vm.deleteSongs(sel)
    }) { MText("Se borrarán del teléfono (${fmtSize(bytes)}). Esto no se puede deshacer.", 14, maxLines = 4) }

    Column(Modifier.fillMaxSize()) {
        TopBar("Duplicadas", { vm.pop() }, if (groups.isEmpty()) "Sin repetidas" else plural(groups.size, "grupo", "grupos") + " de canciones repetidas")
        if (groups.isEmpty()) {
            EmptyState(I.Check, "Nada repetido", "No se encontraron canciones con el mismo título y duración.")
            return@Column
        }
        MText(
            "Muse conserva la de mayor tamaño de cada grupo. Revisa las marcadas antes de borrar.",
            12, color = t.textDim, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp), maxLines = 3
        )
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 8.dp)) {
            itemsIndexed(groups, key = { _, g -> g.first().id }) { _, g ->
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(18.dp)).background(t.card).border(1.dp, t.stroke, RoundedCornerShape(18.dp))
                        .padding(vertical = 6.dp)
                ) {
                    MText(g.first().title, 14, FontWeight.Bold, t.accent, Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
                    g.forEach { s -> DupRow(vm, s, marked.contains(s.id)) { marked = if (marked.contains(s.id)) marked - s.id else marked + s.id } }
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(14.dp).navigationBarsPadding()) {
            ActionButton(
                if (sel.isEmpty()) "Nada marcado" else "Borrar ${plural(sel.size, "marcada", "marcadas")} · ${fmtSize(bytes)}", I.Delete,
                { if (sel.isNotEmpty()) confirm = true }, filled = sel.isNotEmpty(), modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun DupRow(vm: MuseViewModel, s: Song, on: Boolean, toggle: () -> Unit) {
    val t = LocalMuse.current
    Row(Modifier.fillMaxWidth().clickable(onClick = toggle).padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(if (on) t.accent else t.card).border(1.dp, if (on) t.accent else t.stroke, CircleShape),
            contentAlignment = Alignment.Center
        ) { if (on) Ic(I.Check, t.onAccent, 16.dp) }
        Spacer(Modifier.width(12.dp))
        CoverImage(s, 40.dp, shape = RoundedCornerShape(10.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            MText(s.artist + " · " + fmtTime(s.durationMs) + " · " + fmtSize(s.size), 13, FontWeight.Medium)
            MText(s.path.substringBeforeLast('/').substringAfterLast('/') + (if (on) "" else "  ·  se conserva"), 12, color = if (on) t.textDim else t.accent)
        }
        IconBtn(I.Play, { vm.play(listOf(s), 0) }, t.textDim, 20.dp, 40.dp)
    }
}
