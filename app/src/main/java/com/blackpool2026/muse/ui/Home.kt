package com.blackpool2026.muse.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.blackpool2026.muse.Route
import com.blackpool2026.muse.data.Covers
import com.blackpool2026.muse.data.Playlist
import com.blackpool2026.muse.data.Song
import com.blackpool2026.muse.data.Store
import com.blackpool2026.muse.data.fmtTime
import com.blackpool2026.muse.data.plural
import com.blackpool2026.muse.data.sortKey
import com.blackpool2026.muse.player.PlayerUi

private val TAB_TITLES = listOf("Canciones", "Álbumes", "Artistas", "Listas", "Favoritas")

@Composable
fun TopBar(title: String, onBack: (() -> Unit)?, subtitle: String? = null, actions: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) IconBtn(I.Back, onBack) else Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            MText(title, 22, FontWeight.Bold)
            if (subtitle != null) MText(subtitle, 12, color = LocalMuse.current.textDim)
        }
        actions()
    }
}

@Composable
fun HomeScreen(vm: MuseViewModel, ui: PlayerUi) {
    val t = LocalMuse.current
    val favList = remember(vm.songs, vm.favorites, vm.settings, vm.plays) {
        vm.sortSongs(vm.songs.filter { vm.favorites.contains(it.id) })
    }
    val active: List<Song> = when (vm.tab) { 0 -> vm.visible; 4 -> favList; else -> emptyList() }
    // Tutoriales: salen solos la primera vez que se usa cada parte de la app.
    LaunchedEffect(vm.settings.onboarded, vm.songs.isNotEmpty()) {
        if (vm.settings.onboarded && vm.songs.isNotEmpty()) vm.tip("basics")
    }
    LaunchedEffect(vm.tab) { if (vm.tab == 3) vm.tip("lists") }
    LaunchedEffect(vm.selection.isNotEmpty()) { if (vm.selection.isNotEmpty()) vm.tip("select") }
    Column(Modifier.fillMaxSize()) {
        if (vm.selection.isNotEmpty()) SelectionTop(vm, active)
        else HomeTop(vm)
        if (vm.searchOpen && vm.tab == 0) {
            SearchField(
                vm.query, { vm.setQuery(it) }, "Buscar título, artista o álbum",
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
        if (vm.selection.isEmpty() && !vm.searchOpen && vm.songs.isNotEmpty()) BatteryHint()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AnimatedContent(
                targetState = vm.tab,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(
                        animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset.VisibilityThreshold)
                    ) { w -> dir * w / 6 } + fadeIn(tween(240))) togetherWith
                        (slideOutHorizontally(
                            animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset.VisibilityThreshold)
                        ) { w -> -dir * w / 6 } + fadeOut(tween(140)))
                },
                label = "tabs"
            ) { tab ->
                Box(Modifier.fillMaxSize()) {
                    when (tab) {
                        0 -> if (vm.songs.isEmpty()) LibraryEmpty(vm)
                        else if (vm.visible.isEmpty()) EmptyState(I.Search, "Sin resultados", "No hay canciones que coincidan con la búsqueda.")
                        else SongListView(vm, ui, vm.visible)
                        1 -> AlbumsTab(vm)
                        2 -> ArtistsTab(vm)
                        3 -> PlaylistsTab(vm)
                        else -> if (favList.isEmpty()) EmptyState(I.Heart, "Sin favoritas", "Toca el corazón en el reproductor para marcar canciones.")
                        else SongListView(vm, ui, favList)
                    }
                }
            }
        }
    }
}

/** Botón para volver a escuchar lo último: la canción y la lista que se estaban reproduciendo. */
@Composable
fun ResumeCard(vm: MuseViewModel, ui: PlayerUi) {
    val t = LocalMuse.current
    val info = remember(ui.mediaId, ui.queue.size, ui.playing, vm.songs.size) { vm.resumeInfo(ui) }
    if (info == null || ui.playing) return
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp)).background(t.card).border(1.dp, t.stroke, RoundedCornerShape(16.dp))
            .clickable { vm.resume() }.padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CoverImage(info.song, 54.dp, shape = RoundedCornerShape(12.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            MText("CONTINUAR ESCUCHANDO", 11, FontWeight.Bold, t.accent)
            MText(info.song.title, 15, FontWeight.SemiBold, maxLines = 1)
            MText(
                (if (info.label.isNotBlank()) info.label else "Última lista") + " · " +
                    (if (info.count == 1) "1 canción" else "${info.count} canciones"),
                12, color = t.textDim, maxLines = 1
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(Modifier.size(44.dp).clip(CircleShape).background(t.accent), contentAlignment = Alignment.Center) {
            Ic(I.Play, t.onAccent, 22.dp)
        }
    }
}

/** Aviso único: sin esta exención, algunos teléfonos cierran la música en segundo plano. */
@Composable
fun BatteryHint() {
    val t = LocalMuse.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("hints", android.content.Context.MODE_PRIVATE) }
    var hidden by remember { mutableStateOf(prefs.getBoolean("battery_hint", false)) }
    val ignoring = remember(hidden) {
        try {
            (ctx.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager)
                .isIgnoringBatteryOptimizations(ctx.packageName)
        } catch (_: Throwable) { true }
    }
    if (hidden || ignoring) return
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp)).background(t.card).border(1.dp, t.stroke, RoundedCornerShape(16.dp))
            .clickable {
                prefs.edit().putBoolean("battery_hint", true).apply()
                hidden = true
                openBattery(ctx)
            }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            MText("Que la música no se corte", 14, FontWeight.SemiBold, maxLines = 1)
            MText("Toca para permitir a Muse seguir sonando con la pantalla apagada.", 12, color = t.textDim, maxLines = 2)
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.clip(CircleShape).clickable {
            prefs.edit().putBoolean("battery_hint", true).apply(); hidden = true
        }.padding(8.dp)) { Ic(I.Close, t.textDim, 18.dp) }
    }
}

/** Mezclas rápidas: un toque y suena una selección en aleatorio inteligente (sin repetir lo reciente). */
@Composable
fun QuickMixes(vm: MuseViewModel) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Pill("🔀 Mezcla inteligente", false) { vm.mix("smart") }
        Pill("✨ Nunca escuchadas", false) { vm.mix("new") }
        Pill("🕰 Redescubrir", false) { vm.mix("old") }
        Pill("⚡ Cortas", false) { vm.mix("short") }
        Pill("⭐ Favoritas", false) { vm.mix("fav") }
    }
}

@Composable
fun HomeTop(vm: MuseViewModel) {
    var sortOpen by remember { mutableStateOf(false) }
    var viewOpen by remember { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    val s = vm.settings
    val count = when (vm.tab) {
        0 -> vm.songs.size; 1 -> vm.albums.size; 2 -> vm.artists.size; 3 -> vm.playlists.size; else -> vm.favorites.size
    }
    val shown = remember(vm.tab, vm.songs, vm.favorites, vm.settings, vm.plays, vm.visible) {
        if (vm.tab == 4) vm.sortSongs(vm.songs.filter { vm.favorites.contains(it.id) }) else vm.visible
    }
    val totalMs = shown.sumOf { it.durationMs }
    val sub = when (vm.tab) {
        0, 4 -> plural(shown.size, "canción", "canciones") + (if (totalMs >= 3_600_000L) " · ${totalMs / 3_600_000L} h" else "")
        1 -> plural(count, "álbum", "álbumes")
        2 -> plural(count, "artista", "artistas")
        else -> plural(count, "lista", "listas")
    }
    var playOpen by remember { mutableStateOf(false) }
    TopBar(TAB_TITLES[vm.tab], null, sub) {
        if (vm.tab == 0) IconBtn(I.Search, {
            vm.searchOpen = !vm.searchOpen
            if (!vm.searchOpen) vm.setQuery("")
        }, box = 40.dp)
        if (vm.tab == 0 || vm.tab == 4) {
            Box {
                IconBtn(I.Spark, { playOpen = true }, box = 40.dp)
                MuseMenu(playOpen, { playOpen = false }) {
                    MenuItem("▶  Reproducir") { playOpen = false; if (shown.isNotEmpty()) vm.play(shown, 0) }
                    MenuItem("🔀  Aleatorio") { playOpen = false; if (shown.isNotEmpty()) vm.playShuffle(shown) }
                    MenuItem("🧠  Mezcla inteligente") { playOpen = false; vm.mix("smart") }
                    MenuItem("✨  Nunca escuchadas") { playOpen = false; vm.mix("new") }
                    MenuItem("🕰  Redescubrir") { playOpen = false; vm.mix("old") }
                    MenuItem("⚡  Cortas") { playOpen = false; vm.mix("short") }
                    MenuItem("⭐  Favoritas") { playOpen = false; vm.mix("fav") }
                }
            }
        }
        if (vm.tab == 0 || vm.tab == 4) {
            Box {
                IconBtn(I.Sort, { sortOpen = true }, box = 40.dp)
                MuseMenu(sortOpen, { sortOpen = false }) {
                    listOf(
                        "title" to "Título", "artist" to "Artista", "album" to "Álbum",
                        "added" to "Fecha agregada", "duration" to "Duración", "plays" to "Más reproducidas"
                    ).forEach { (k, label) ->
                        val mark = if (s.sortKey == k) (if (s.sortAsc) "  ▲" else "  ▼") else ""
                        MenuItem(label + mark) { vm.setSort(k); sortOpen = false }
                    }
                }
            }
        }
        // El icono muestra lo que se obtiene al tocarlo: en lista aparece la cuadrícula y en cuadrícula, la lista.
        if (vm.tab == 0 || vm.tab == 4) Box {
            IconBtn(I.Grid, { viewOpen = true }, box = 40.dp)
            MuseMenu(viewOpen, { viewOpen = false }) {
                VIEW_NAMES.forEachIndexed { i, n ->
                    MenuItem((if (s.viewMode == i) "✓  " else "     ") + n) {
                        vm.update { it.copy(viewMode = i, grid = i == 1) }; viewOpen = false
                    }
                }
            }
        }
        Box {
            IconBtn(I.More, { moreOpen = true }, box = 40.dp)
            MuseMenu(moreOpen, { moreOpen = false }) {
                MenuItem("Buscar música nueva") { moreOpen = false; vm.scan(false); vm.toast("Buscando música…") }
                MenuItem("Re-escanear todo") { moreOpen = false; vm.scan(true); vm.toast("Re-escaneando…") }
                MenuItem("Temas") { moreOpen = false; vm.push(Route.Themes) }
                MenuItem("Ajustes") { moreOpen = false; vm.push(Route.Settings) }
            }
        }
    }
}

@Composable
fun LibraryEmpty(vm: MuseViewModel) {
    val t = LocalMuse.current
    if (vm.loading) {
        EmptyState(I.Refresh, "Buscando música…", "Esto sólo tarda unos segundos.")
    } else {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            EmptyState(
                I.Note, "No se encontró música",
                "Revisa que tus archivos estén en el teléfono, que dure más de ${vm.settings.minDurSec} s " +
                    "y prueba a re-escanear.",
                Modifier.weight(1f, fill = false)
            )
            ActionButton("Re-escanear", I.Refresh, { vm.scan(true) })
            Spacer(Modifier.height(10.dp))
            ActionButton(
                if (vm.settings.includeAll) "Sólo música" else "Incluir todo el audio", null,
                { vm.update { it.copy(includeAll = !it.includeAll) }; vm.scan(false) }, filled = false
            )
            Spacer(Modifier.height(10.dp))
            MText("Encontrados en total: ${vm.scanned}", 12, color = t.textDim)
        }
    }
}

@Composable
fun ActionRow(vm: MuseViewModel, list: List<Song>) {
    val total = list.sumOf { it.durationMs }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        ActionButton("Reproducir", I.Play, { vm.play(list, 0) })
        Spacer(Modifier.width(6.dp))
        ActionButton("Aleatorio", I.Shuffle, { vm.playShuffle(list) }, filled = false)
        Spacer(Modifier.weight(1f))
        MText(if (total >= 3_600_000L) "${list.size} · ${total / 3_600_000L} h" else "${list.size} · ${fmtTime(total)}", 12, color = LocalMuse.current.textDim)
    }
}

// ───────────────────────── lista de canciones ─────────────────────────
@Composable
fun SongListView(
    vm: MuseViewModel, ui: PlayerUi, list: List<Song>,
    playlist: Playlist? = null, header: (@Composable () -> Unit)? = null
) {
    val selecting = vm.selection.isNotEmpty()
    val hdr = if (header != null) 1 else 0
    val key = vm.settings.sortKey
    val lab: (Int) -> String = { i ->
        val sg = list.getOrNull(i)
        when (key) {
            "title" -> sg?.title?.trim()?.firstOrNull()?.uppercaseChar()?.let { if (it.isLetter()) it.toString() else "#" } ?: "#"
            "artist" -> sg?.artist?.trim()?.firstOrNull()?.uppercaseChar()?.let { if (it.isLetter()) it.toString() else "#" } ?: "#"
            "album" -> sg?.album?.trim()?.firstOrNull()?.uppercaseChar()?.let { if (it.isLetter()) it.toString() else "#" } ?: "#"
            else -> "${i + 1}"
        }
    }
    val mode = if (playlist == null) vm.settings.viewMode.let { if (it == 6 && header != null) 0 else it } else 0
    if (mode >= 2) {
        AltSongViews(vm, ui, list, mode, lab, hdr, header)
    } else if (mode == 1) {
        val gs = rememberLazyGridState()
        FastScrollBox(list.size, { gs.firstVisibleItemIndex }, { gs.scrollToItem(it) }, lab, Modifier.fillMaxSize(), offset = hdr) {
            LazyVerticalGrid(
                GridCells.Adaptive(130.dp), state = gs, contentPadding = PaddingValues(8.dp, 8.dp, 8.dp, 88.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (header != null) item(span = { GridItemSpan(maxLineSpan) }) { header() }
                gridItemsIndexed(list, key = { _, s -> s.id }) { i, song ->
                    SongCard(
                        song, ui.mediaId == song.id, vm.selection.contains(song.id),
                        onClick = { if (selecting) vm.toggleSelect(song.id) else vm.play(list, i) },
                        onLong = { vm.toggleSelect(song.id) },
                        modifier = Modifier.appear(i)
                    )
                }
            }
        }
    } else {
        val ls = rememberLazyListState()
        FastScrollBox(list.size, { ls.firstVisibleItemIndex }, { ls.scrollToItem(it) }, lab, Modifier.fillMaxSize(), offset = hdr) {
            LazyColumn(Modifier.fillMaxSize(), state = ls, contentPadding = PaddingValues(bottom = 88.dp)) {
                if (header != null) item { header() }
                itemsIndexed(list, key = { _, s -> s.id }) { i, song ->
                    SongRow(
                        song = song,
                        playing = ui.mediaId == song.id,
                        isPlayingNow = ui.mediaId == song.id && ui.playing,
                        selected = vm.selection.contains(song.id),
                        selecting = selecting,
                        fav = vm.favorites.contains(song.id),
                        onClick = { if (selecting) vm.toggleSelect(song.id) else vm.play(list, i) },
                        onLong = { vm.toggleSelect(song.id) },
                        menu = { dismiss -> SongMenu(vm, song, playlist, i, list.size, dismiss) },
                        modifier = Modifier.appear(i)
                    )
                }
            }
        }
    }
}

@Composable
fun SongMenu(vm: MuseViewModel, song: Song, playlist: Playlist?, index: Int, count: Int, dismiss: () -> Unit) {
    MenuItem("Reproducir siguiente") { vm.conn.playNext(listOf(song)); vm.toast("Sonará a continuación"); dismiss() }
    MenuItem("Añadir a la cola") { vm.conn.addToQueue(listOf(song)); vm.toast("Añadida a la cola"); dismiss() }
    MenuItem("Añadir a una lista") { vm.pickerIds = listOf(song.id); dismiss() }
    MenuItem(if (vm.favorites.contains(song.id)) "Quitar de favoritas" else "Añadir a favoritas") {
        vm.toggleFav(song.id); dismiss()
    }
    MenuItem("Ir al álbum") { dismiss(); vm.push(Route.Album(song.albumKey)) }
    MenuItem("Ir al artista") { dismiss(); vm.push(Route.Artist(song.artist)) }
    MenuItem("Cambiar portada") { dismiss(); vm.requestCover(listOf(song)) }
    MenuItem("Editar información") { dismiss(); vm.editInfo(listOf(song)) }
    if (Covers.hasCustom(song.id)) MenuItem("Quitar portada propia") { dismiss(); vm.removeCover(listOf(song)) }
    if (playlist != null) {
        MenuItem("Quitar de esta lista") { Store.removeFromPlaylist(playlist.id, song.id); dismiss() }
        if (index > 0) MenuItem("Subir") { Store.moveInPlaylist(playlist.id, index, index - 1); dismiss() }
        if (index < count - 1) MenuItem("Bajar") { Store.moveInPlaylist(playlist.id, index, index + 1); dismiss() }
    }
}

// ───────────────────────── barra de selección ─────────────────────────
@Composable
fun SelectionTop(vm: MuseViewModel, list: List<Song>) {
    val t = LocalMuse.current
    val sel = vm.selectedSongs(list)
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().height(60.dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconBtn(I.Close, { vm.clearSelection() })
        Column(Modifier.weight(1f)) {
            MText("${sel.size} seleccionadas", 16, FontWeight.Bold)
            MText(fmtTime(sel.sumOf { it.durationMs }), 12, color = t.textDim)
        }
        var moreOpen by remember { mutableStateOf(false) }
        IconBtn(I.Play, { vm.play(sel, 0); vm.clearSelection() }, t.accent)
        IconBtn(I.Lists, { vm.pickerIds = sel.map { it.id } })
        IconBtn(I.Heart, { vm.addFavs(sel); vm.clearSelection() })
        IconBtn(I.SelectAll, { vm.selectAll(list) })
        Box {
            IconBtn(I.More, { moreOpen = true })
            MuseMenu(moreOpen, { moreOpen = false }) {
                MenuItem("Añadir a la cola") {
                    moreOpen = false; vm.conn.addToQueue(sel); vm.toast("Añadidas a la cola"); vm.clearSelection()
                }
                MenuItem("Poner portada a la selección") { moreOpen = false; vm.requestCover(sel); vm.clearSelection() }
                MenuItem("Editar información de la selección") { moreOpen = false; vm.editInfo(sel); vm.clearSelection() }
                if (sel.any { Covers.hasCustom(it.id) })
                    MenuItem("Quitar portadas propias") { moreOpen = false; vm.removeCover(sel); vm.clearSelection() }
            }
        }
    }
}

// ───────────────────────── pestañas ─────────────────────────
@Composable
fun AlbumsTab(vm: MuseViewModel) {
    if (vm.albums.isEmpty()) { EmptyState(I.Album, "Sin álbumes", "Cuando haya música aparecerá aquí."); return }
    val gs = rememberLazyGridState()
    FastScrollBox(vm.albums.size, { gs.firstVisibleItemIndex }, { gs.scrollToItem(it) },
        { i -> vm.albums.getOrNull(i)?.name?.let { sortKey(it) }?.firstOrNull()?.uppercaseChar()?.let { c -> if (c.isLetter()) c.toString() else "#" } ?: "#" },
        Modifier.fillMaxSize()) {
    LazyVerticalGrid(GridCells.Adaptive(150.dp), state = gs, contentPadding = PaddingValues(8.dp, 8.dp, 8.dp, 88.dp), modifier = Modifier.fillMaxSize()) {
        gridItems(vm.albums, key = { it.key }) { a ->
            Column(
                Modifier.clip(RoundedCornerShape(12.dp)).clickable { vm.push(Route.Album(a.key)) }.padding(6.dp)
            ) {
                BoxSquare { CoverImage(a.songs.first(), 150.dp, Modifier.fillMaxSize(), RoundedCornerShape(12.dp)) }
                Spacer(Modifier.height(6.dp))
                MText(a.name, 13, FontWeight.Medium)
                MText("${a.artist} · ${plural(a.songs.size, "canción", "canciones")}", 12, color = LocalMuse.current.textDim)
            }
        }
    }
    }
}

@Composable
fun ArtistsTab(vm: MuseViewModel) {
    val t = LocalMuse.current
    if (vm.artists.isEmpty()) { EmptyState(I.Person, "Sin artistas", "Cuando haya música aparecerá aquí."); return }
    val ls = rememberLazyListState()
    FastScrollBox(vm.artists.size, { ls.firstVisibleItemIndex }, { ls.scrollToItem(it) },
        { i -> vm.artists.getOrNull(i)?.name?.let { sortKey(it) }?.firstOrNull()?.uppercaseChar()?.let { c -> if (c.isLetter()) c.toString() else "#" } ?: "#" },
        Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), state = ls) {
        itemsIndexed(vm.artists, key = { _, a -> a.name }) { _, a ->
            Row(
                Modifier.fillMaxWidth().clickable { vm.push(Route.Artist(a.name)) }.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CoverImage(a.songs.first(), 52.dp, shape = CircleShape)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    MText(a.name, 16, FontWeight.Medium)
                    MText("${plural(a.songs.size, "canción", "canciones")} · ${plural(a.albums, "álbum", "álbumes")}", 13, color = t.textDim)
                }
            }
        }
    }
    }
}

@Composable
fun ListRow(icon: I, title: String, sub: String, onClick: () -> Unit) {
    val t = LocalMuse.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(t.accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) { Ic(icon, t.accent, 22.dp) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            MText(title, 16, FontWeight.Medium)
            MText(sub, 13, color = t.textDim)
        }
    }
}

@Composable
fun PlaylistsTab(vm: MuseViewModel) {
    var creating by remember { mutableStateOf(false) }
    if (creating) TextInputDialog("Nueva lista", "", "Crear", { creating = false }) {
        vm.createPlaylist(it, emptyList()); creating = false
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 88.dp)) {
        item { SectionTitle("Inteligentes") }
        item { ListRow(I.Speed, "Más escuchadas", "Tus canciones más reproducidas") { vm.push(Route.Smart("top")) } }
        item { ListRow(I.Timer, "Reproducidas recientemente", "Lo último que escuchaste") { vm.push(Route.Smart("recent")) } }
        item { ListRow(I.Add, "Agregadas recientemente", "Las últimas 100 canciones nuevas") { vm.push(Route.Smart("added")) } }
        item {
            Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SectionTitle("Mis listas") }
                ActionButton("Nueva", I.Add, { creating = true }, filled = false)
            }
        }
        if (vm.playlists.isEmpty()) {
            item { MText("Aún no tienes listas. Crea una o añade canciones con la selección múltiple.", 13, color = LocalMuse.current.textDim, modifier = Modifier.padding(16.dp), maxLines = 3) }
        }
        itemsIndexed(vm.playlists, key = { _, p -> p.id }) { _, p ->
            ListRow(I.Lists, p.name, plural(p.ids.size, "canción", "canciones")) { vm.push(Route.Playlist(p.id)) }
        }
        item { SectionTitle("Carpetas") }
        itemsIndexed(vm.folders, key = { _, f -> f.path }) { _, f ->
            ListRow(I.Folder, f.name, plural(f.songs.size, "canción", "canciones")) { vm.push(Route.Folder(f.path)) }
        }
    }
}
