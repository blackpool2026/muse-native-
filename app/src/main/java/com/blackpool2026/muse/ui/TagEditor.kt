package com.blackpool2026.muse.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blackpool2026.muse.MuseViewModel
import com.blackpool2026.muse.data.Covers
import com.blackpool2026.muse.data.Id3
import com.blackpool2026.muse.data.Song
import com.blackpool2026.muse.data.TagWriter
import com.blackpool2026.muse.data.UNKNOWN_ALBUM
import com.blackpool2026.muse.data.UNKNOWN_ARTIST
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
private fun Field(label: String, value: String, hint: String, onChange: (String) -> Unit, number: Boolean = false) {
    val t = LocalMuse.current
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        MText(label, 12, FontWeight.SemiBold, t.textDim)
        Spacer(Modifier.height(4.dp))
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = TextStyle(color = t.text, fontSize = 16.sp),
            cursorBrush = SolidColor(t.accent),
            keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(t.card)
                        .border(1.dp, t.stroke, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    if (value.isEmpty()) MText(hint, 16, color = t.textDim)
                    inner()
                }
            }
        )
    }
}

private fun withCover(e: Id3.Edit, cover: ByteArray?): Id3.Edit =
    Id3.Edit(e.title, e.artist, e.album, e.albumArtist, e.year, e.genre, e.track, cover, e.removeCover)

/** Editor de información (título, artista, álbum...) que guarda dentro de los archivos MP3. */
@Composable
fun TagEditor(vm: MuseViewModel, songs: List<Song>) {
    val t = LocalMuse.current
    val ctx = LocalContext.current
    BackHandler { vm.closeEditor() }
    val single = songs.size == 1
    val mp3count = songs.count { TagWriter.isMp3(it) }

    var loading by remember(songs) { mutableStateOf(single) }
    var base by remember(songs) { mutableStateOf(Id3.Info()) }
    var title by remember(songs) { mutableStateOf("") }
    var artist by remember(songs) { mutableStateOf("") }
    var album by remember(songs) { mutableStateOf("") }
    var albumArtist by remember(songs) { mutableStateOf("") }
    var year by remember(songs) { mutableStateOf("") }
    var genre by remember(songs) { mutableStateOf("") }
    var track by remember(songs) { mutableStateOf("") }
    var embed by remember(songs) { mutableStateOf(true) }

    LaunchedEffect(songs) {
        if (!single) return@LaunchedEffect
        val s = songs[0]
        val i = withContext(Dispatchers.IO) { TagWriter.read(ctx, s.uri) }
        val b = Id3.Info(
            title = i.title.ifEmpty { s.title },
            artist = i.artist.ifEmpty { if (s.artist == UNKNOWN_ARTIST) "" else s.artist },
            album = i.album.ifEmpty { if (s.album == UNKNOWN_ALBUM) "" else s.album },
            albumArtist = i.albumArtist,
            year = i.year.ifEmpty { if (s.year > 0) s.year.toString() else "" },
            genre = i.genre,
            track = i.track.ifEmpty { if (s.track > 0) s.track.toString() else "" }
        )
        base = b
        title = b.title; artist = b.artist; album = b.album; albumArtist = b.albumArtist
        year = b.year; genre = b.genre; track = b.track
        loading = false
    }

    fun pick(new: String, old: String): String? =
        if (single) (if (new.trim() != old.trim()) new.trim() else null)
        else (if (new.isNotBlank()) new.trim() else null)

    Box(
        Modifier.fillMaxSize().background(t.bar.copy(alpha = 1f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    ) {
        Column(Modifier.fillMaxSize()) {
            TopBar("Editar información", { vm.closeEditor() })
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                Spacer(Modifier.height(8.dp))
                if (single) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CoverImage(songs[0], 88.dp, shape = RoundedCornerShape(14.dp))
                        Spacer(Modifier.width(14.dp))
                        Column {
                            ActionButton("Cambiar portada", I.Image, { vm.closeEditor(); vm.requestCover(songs) }, false)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                } else {
                    MText(
                        "${songs.size} canciones. Lo que dejes vacío no se cambia; lo que escribas se aplica a todas.",
                        13, color = t.textDim, maxLines = 3
                    )
                    Spacer(Modifier.height(12.dp))
                }
                if (mp3count < songs.size) {
                    MText(
                        if (mp3count == 0) "Estos archivos no son MP3: no se pueden modificar."
                        else "${songs.size - mp3count} de ${songs.size} no son MP3 y se quedarán igual.",
                        13, color = t.textDim, maxLines = 3
                    )
                    Spacer(Modifier.height(12.dp))
                }

                if (loading) {
                    MText("Leyendo etiquetas…", 14, color = t.textDim)
                } else {
                    if (single) Field("Título", title, "Título de la canción", { title = it })
                    Field("Artista", artist, if (single) "Artista" else "(sin cambios)", { artist = it })
                    Field("Álbum", album, if (single) "Álbum" else "(sin cambios)", { album = it })
                    Field("Artista del álbum", albumArtist, if (single) "Opcional" else "(sin cambios)", { albumArtist = it })
                    Field("Año", year, if (single) "Ej. 2024" else "(sin cambios)", { year = it.filter { c -> c.isDigit() }.take(4) }, true)
                    Field("Género", genre, if (single) "Ej. Rap, Rock, Anime" else "(sin cambios)", { genre = it })
                    if (single) Field("Número de pista", track, "Ej. 3 o 3/12", { track = it })

                    if (songs.any { Covers.hasCustom(it.id) }) {
                        SwitchRow(
                            "Guardar mi portada en el archivo",
                            "Así no se pierde al desinstalar la app.", embed
                        ) { embed = it }
                    }
                    Spacer(Modifier.height(6.dp))
                    MText(
                        "Se modifica el propio archivo MP3. Muse hace antes una copia temporal, comprueba el resultado y restaura el original si algo falla.",
                        12, color = t.textDim, maxLines = 5
                    )
                    Spacer(Modifier.height(14.dp))
                    if (mp3count > 0) ActionButton("Guardar en el archivo", I.Check, {
                        val e = Id3.Edit(
                            title = if (single) pick(title, base.title) else null,
                            artist = pick(artist, base.artist),
                            album = pick(album, base.album),
                            albumArtist = pick(albumArtist, base.albumArtist),
                            year = pick(year, base.year),
                            genre = pick(genre, base.genre),
                            track = if (single) pick(track, base.track) else null
                        )
                        val textChange = e.title != null || e.artist != null || e.album != null || e.albumArtist != null ||
                            e.year != null || e.genre != null || e.track != null
                        val items = songs.map { s ->
                            val c = if (embed && Covers.hasCustom(s.id)) Covers.customBytes(s.id) else null
                            s to withCover(e, c)
                        }.filter { (_, ed) -> textChange || ed.cover != null }
                        if (items.isEmpty()) Toast.makeText(ctx, "No cambiaste nada", Toast.LENGTH_SHORT).show()
                        else { vm.closeEditor(); vm.writeTags(items) }
                    }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

/** Avance de un guardado en archivos: tarjeta centrada sobre un fondo atenuado, para que no se mezcle con nada. */
@Composable
fun BoxScope.TagProgressCard(vm: MuseViewModel, p: MuseViewModel.TagProgress) {
    val t = LocalMuse.current
    Box(
        Modifier.matchParentSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f))
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.padding(horizontal = 28.dp).fillMaxWidth()
                .clip(RoundedCornerShape(24.dp)).background(t.bar).border(1.dp, t.stroke, RoundedCornerShape(24.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            MText(p.label, 17, FontWeight.Bold, maxLines = 2)
            Spacer(Modifier.height(14.dp))
            LinearProgressIndicator(
                progress = { if (p.total == 0) 0f else p.done.toFloat() / p.total },
                color = t.accent, trackColor = t.stroke, modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            val pct = if (p.total == 0) 0 else p.done * 100 / p.total
            MText("${p.done} de ${p.total} · $pct %", 14, FontWeight.SemiBold, t.accent)
            if (p.failed > 0) MText("${p.failed} sin guardar", 12, color = t.textDim)
            Spacer(Modifier.height(8.dp))
            MText("Mantén Muse abierta hasta que termine.", 12, color = t.textDim, maxLines = 2)
            Spacer(Modifier.height(14.dp))
            ActionButton("Cancelar", I.Close, { vm.cancelTagWrite() }, false)
        }
    }
}
