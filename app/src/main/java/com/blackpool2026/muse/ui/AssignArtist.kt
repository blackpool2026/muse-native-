package com.blackpool2026.muse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blackpool2026.muse.MuseViewModel
import com.blackpool2026.muse.data.UNKNOWN_ARTIST
import com.blackpool2026.muse.data.plural

/** Pone un artista a muchas canciones "Artista desconocido" de una sola vez, sin ir una por una. */
@Composable
fun AssignArtistScreen(vm: MuseViewModel) {
    val t = LocalMuse.current
    val unknown = remember(vm.songs) { vm.songs.filter { it.artist == UNKNOWN_ARTIST } }
    var name by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf<Set<Long>?>(null) }   // null = todas
    var inFile by remember { mutableStateOf(false) }
    val sel = picked ?: unknown.mapTo(HashSet()) { it.id }
    val chosen = unknown.filter { sel.contains(it.id) }
    val suggestions = remember(vm.artists, name) {
        vm.artists.filter { it.name != UNKNOWN_ARTIST && (name.isBlank() || it.name.contains(name, ignoreCase = true)) }.take(10).map { it.name }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("Asignar artista", { vm.pop() }, plural(unknown.size, "canción sin artista", "canciones sin artista"))
        if (unknown.isEmpty()) {
            EmptyState(I.Person, "Todo en orden", "No hay canciones con artista desconocido.")
            return@Column
        }
        Column(Modifier.weight(1f)) {
            MText("Artista para las canciones marcadas", 12, FontWeight.Bold, t.accent, Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            BasicTextField(
                value = name, onValueChange = { name = it }, singleLine = true,
                textStyle = TextStyle(color = t.text, fontSize = 17.sp), cursorBrush = SolidColor(t.accent),
                decorationBox = { inner ->
                    Box(
                        Modifier.padding(horizontal = 14.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(t.card)
                            .border(1.dp, t.stroke, RoundedCornerShape(14.dp)).padding(14.dp)
                    ) {
                        if (name.isEmpty()) MText("Escribe el nombre del artista", 16, color = t.textDim)
                        inner()
                    }
                }
            )
            if (suggestions.isNotEmpty()) {
                Spacer(Modifier.size(8.dp))
                LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(suggestions) { a -> Pill(a, name.trim().equals(a, ignoreCase = true)) { name = a } }
                }
            }
            SwitchRow(
                "Guardar también en el archivo",
                "Escribe el artista dentro de los MP3 (pide permiso). Si no, solo cambia en Muse.",
                inFile
            ) { inFile = it }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                MText("${chosen.size} de ${unknown.size} marcadas", 13, color = t.textDim, modifier = Modifier.weight(1f))
                ActionButton(if (chosen.size == unknown.size) "Ninguna" else "Todas", null, {
                    picked = if (chosen.size == unknown.size) emptySet() else null
                }, filled = false)
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(unknown, key = { it.id }) { s ->
                    val on = sel.contains(s.id)
                    Row(
                        Modifier.fillMaxWidth().clickable { picked = if (on) sel - s.id else sel + s.id }.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(24.dp).clip(CircleShape).background(if (on) t.accent else t.card)
                                .border(1.dp, if (on) t.accent else t.stroke, CircleShape),
                            contentAlignment = Alignment.Center
                        ) { if (on) Ic(I.Check, t.onAccent, 16.dp) }
                        Spacer(Modifier.width(12.dp))
                        CoverImage(s, 42.dp, shape = RoundedCornerShape(10.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            MText(s.title, 15, FontWeight.Medium)
                            MText(s.album, 12, color = t.textDim)
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(14.dp).navigationBarsPadding()) {
            ActionButton(
                if (name.isBlank()) "Escribe un artista" else "Asignar a \"${name.trim()}\" (${chosen.size})", I.Check,
                { if (name.isNotBlank() && chosen.isNotEmpty()) { vm.assignArtist(chosen, name, inFile); vm.pop() } },
                filled = name.isNotBlank() && chosen.isNotEmpty(), modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
