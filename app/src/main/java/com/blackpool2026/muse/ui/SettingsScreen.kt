package com.blackpool2026.muse.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.blackpool2026.muse.MuseViewModel
import com.blackpool2026.muse.Route
import com.blackpool2026.muse.data.Covers
import com.blackpool2026.muse.data.fmtSize

@Composable
fun SettingsScreen(vm: MuseViewModel, route: Route) {
    when (route) {
        Route.Themes -> ThemesScreen(vm)
        Route.Eq -> EqScreen(vm)
        Route.FolderPicker -> FolderPickerScreen(vm)
        Route.Help -> HelpScreen(vm)
        Route.Stats -> StatsScreen(vm)
        else -> SettingsMain(vm)
    }
}

/** Ejecuta su contenido tal cual; permite escribir las filas de un grupo con el mismo aspecto que una lista. */
@Composable
private fun row(content: @Composable () -> Unit) = content()

/** Título de grupo: texto pequeño con una línea fina a su lado. */
@Composable
fun GroupHeader(text: String) {
    val t = LocalMuse.current
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MText(text.uppercase(), 12, FontWeight.Bold, t.accent)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).height(1.dp).background(t.stroke))
    }
}

/** Tarjeta translúcida que agrupa varias filas de ajustes. */
@Composable
fun GlassCard(content: @Composable ColumnScope.() -> Unit) {
    val t = LocalMuse.current
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp).clip(shape).background(t.card).border(1.dp, t.stroke, shape),
        content = content
    )
}

@Composable
fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val t = LocalMuse.current
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            MText(title, 16, FontWeight.Medium)
            if (sub.isNotEmpty()) MText(sub, 13, color = t.textDim, maxLines = 2)
        }
        Switch(
            checked, onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = t.onAccent, checkedTrackColor = t.accent,
                uncheckedThumbColor = t.textDim, uncheckedTrackColor = t.card, uncheckedBorderColor = t.stroke
            )
        )
    }
}

@Composable
fun SettingsMain(vm: MuseViewModel) {
    val t = LocalMuse.current
    val ctx = LocalContext.current
    val s = vm.settings
    var minDlg by remember { mutableStateOf(false) }
    val durOpts = listOf(0, 15, 30, 60, 120)
    if (minDlg) ChoiceDialog(
        "Duración mínima", durOpts.map { if (it == 0) "Sin límite" else "$it segundos" },
        durOpts.indexOf(s.minDurSec), { minDlg = false }
    ) { i -> vm.update { it.copy(minDurSec = durOpts[i]) }; vm.rescanWithSettings(); minDlg = false }

    var textDlg by remember { mutableStateOf(false) }
    val textOpts = listOf("Automático (según el fondo)", "Claro", "Oscuro")
    if (textDlg) ChoiceDialog("Color del texto", textOpts, s.textMode, { textDlg = false }) { i ->
        vm.update { it.copy(textMode = i) }; textDlg = false
    }

    var fxDlg by remember { mutableStateOf(false) }
    val fxOpts = listOf("Automático (según tu teléfono)", "Reducidos (ahorra batería)", "Completos")
    var styleDlg by remember { mutableStateOf(false) }
    val styleOpts = listOf("Clásico con carrusel", "Pantalla completa con portada gigante")
    if (styleDlg) ChoiceDialog("Reproductor", styleOpts, s.playerStyle, { styleDlg = false }) { i ->
        vm.update { it.copy(playerStyle = i) }; styleDlg = false
    }
    var miniDlg by remember { mutableStateOf(false) }
    val miniOpts = listOf("Burbuja con anillo", "Barra de vidrio")
    if (miniDlg) ChoiceDialog("Mini reproductor", miniOpts, s.miniStyle, { miniDlg = false }) { i ->
        vm.update { it.copy(miniStyle = i) }; miniDlg = false
    }
    if (fxDlg) ChoiceDialog("Efectos visuales", fxOpts, s.fxMode, { fxDlg = false }) { i ->
        vm.update { it.copy(fxMode = i) }; fxDlg = false
    }

    var embedDlg by remember { mutableStateOf(false) }
    val coverCount = Covers.customIds().size
    if (embedDlg) MuseDialog("Guardar portadas en los archivos", { embedDlg = false }, "Guardar", {
        embedDlg = false; vm.embedAllCovers()
    }) {
        MText(
            "Se guardarán tus $coverCount portadas propias dentro de los archivos MP3, para que no se pierdan al desinstalar. " +
                "Android te pedirá permiso para modificarlos. Muse hace una copia temporal de cada archivo y restaura el original si algo falla.",
            14, maxLines = 8
        )
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.exportBackup(uri)
    }
    val datesLauncher = rememberLauncherForActivityResult(CreateInDownloads("application/json")) { uri ->
        if (uri != null) vm.exportDates(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importBackup(uri)
    }
    val syncOutLauncher = rememberLauncherForActivityResult(CreateInDownloads("application/json")) { uri ->
        if (uri != null) vm.exportSync(uri)
    }
    var syncAsk by remember { mutableStateOf(false) }
    var syncMode by remember { mutableStateOf(com.blackpool2026.muse.data.SyncFile.DateMode.OLDEST) }
    val syncInLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importSync(uri, syncMode)
    }
    if (syncAsk) {
        val modes = com.blackpool2026.muse.data.SyncFile.DateMode.values()
        val names = listOf("Copiar las de la PC", "La más antigua (recomendado)", "Mantener las mías")
        MuseDialog("Fechas de \"Agregada\"", { syncAsk = false }, "Elegir archivo", { syncAsk = false; syncInLauncher.launch(arrayOf("*/*")) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MText("Favoritas, listas y artistas siempre se unen sin borrar nada. ¿Y el orden por fecha?", 14, maxLines = 4)
                modes.forEachIndexed { i, m -> Pill(names[i], syncMode == m) { syncMode = m } }
                MText("La más antigua corrige canciones que aquí salen como nuevas sin empeorar las demás.", 12, color = LocalMuse.current.textDim, maxLines = 3)
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("Ajustes", { vm.pop() })
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item { Column { GroupHeader("Apariencia"); GlassCard {
            row { ListRow(I.Palette, "Temas", "Más de ${com.blackpool2026.muse.ui.Themes.all.size} temas por categoría") { vm.push(Route.Themes) } }
            row { ListRow(I.TextColor, "Color del texto", textOpts.getOrElse(s.textMode) { textOpts[0] }) { textDlg = true } }
            row { ListRow(I.Spark, "Efectos visuales", fxOpts.getOrElse(s.fxMode) { fxOpts[0] } + " · animaciones, rebotes y fondo vivo") { fxDlg = true } }
            row { ListRow(I.PlayCircle, "Reproductor", styleOpts.getOrElse(s.playerStyle) { styleOpts[0] } + " · también en el menú de tres puntos del reproductor") { styleDlg = true } }
            row { ListRow(I.MiniPlayer, "Mini reproductor", miniOpts.getOrElse(s.miniStyle) { miniOpts[0] } + " · cómo se ve al escuchar música") { miniDlg = true } }
            row { ListRow(I.Target, "Restablecer burbuja", "Devuelve la burbuja del mini reproductor a su sitio") { BubbleState.resetTick++; vm.toast("Burbuja restablecida") } }
            row { SwitchRow("Fondo vivo", "Colores de la portada moviéndose despacio detrás de la app (no actúa con efectos reducidos)", s.liveBg) { on -> vm.update { it.copy(liveBg = on) } } }
            } } }
            item { Column { GroupHeader("Biblioteca"); GlassCard {
            row { ListRow(I.Folder, "Carpetas", "Elige de dónde leer la música") { vm.push(Route.FolderPicker) } }
            row { ListRow(I.Tag, "Sellar canciones", if (vm.unstampedCount > 0) "${vm.unstampedCount} MP3 sin sello · guarda su fecha dentro del archivo" else "Todos los MP3 tienen sello · la fecha viaja con el archivo") { vm.stampSongs() } }
            row { ListRow(I.Search, "Buscar música nueva", "${vm.songs.size} canciones en la biblioteca") { vm.scan(false); vm.toast("Buscando música…") } }
            row { ListRow(I.Refresh, "Re-escanear todo", "Vuelve a leer todo y limpia el caché de portadas") { vm.scan(true); vm.toast("Re-escaneando…") } }
            row { ListRow(I.Timer, "Duración mínima", if (s.minDurSec == 0) "Sin límite" else "${s.minDurSec} segundos") { minDlg = true } }
            row {
                SwitchRow("Incluir todo el audio", "Notas de voz, grabaciones y audios que no son música", s.includeAll) { v ->
                    vm.update { it.copy(includeAll = v) }; vm.rescanWithSettings()
                }
            }
            } } }
            item { Column { GroupHeader("Reproducción"); GlassCard {
            row { ListRow(I.Tune, "Ecualizador y volumen", "Ecualizador, amplificación") { vm.push(Route.Eq) } }
            row { SwitchRow("Fotos de artistas", "Busca la foto del artista en Deezer para su pantalla (solo envía el nombre)", s.artistPhotos) { v -> vm.update { it.copy(artistPhotos = v) } } }
            row { SwitchRow("Letras desde internet", "Busca la letra en LRCLIB cuando la canción no la trae (solo envía título, artista y duración)", s.lyricsOnline) { v -> vm.update { it.copy(lyricsOnline = v) } } }
            row {
                SwitchRow("Omitir silencios", "Salta los silencios largos entre partes de una pista", s.skipSilence) { v ->
                    vm.update { it.copy(skipSilence = v) }; vm.applyFx()
                    com.blackpool2026.muse.player.PlaybackService.instance?.player?.skipSilenceEnabled = v
                }
            }
            row { ListRow(I.Battery, "Optimización de batería", "Evita que Android detenga la música en segundo plano") { openBattery(ctx) } }
            } } }
            item { Column { GroupHeader("Archivos y copia de seguridad"); GlassCard {
            row {
                ListRow(I.Image, "Guardar portadas en los archivos", "$coverCount portadas propias, dentro de los MP3") {
                    if (coverCount == 0) vm.toast("Aún no tienes portadas propias") else embedDlg = true
                }
            }
            row { ListRow(I.Upload, "Exportar copia de seguridad", "Favoritas, listas, estadísticas y ajustes") { exportLauncher.launch("muse-copia.json") } }
            row { ListRow(I.Calendar, "Exportar fechas de las canciones", "Se guarda en Descargas como muse-fechas.json; cópialo a la PC") { datesLauncher.launch("muse-fechas.json") } }
            row { ListRow(I.Share, "Sincronizar: enviar a la PC", "Favoritas, listas, artistas y fechas en Descargas como muse-sync-android.json") { syncOutLauncher.launch("muse-sync-android.json") } }
            row { ListRow(I.Download, "Sincronizar: recibir de la PC", "Une favoritas, listas, artistas y, si quieres, el orden por fecha, sin borrar nada") { syncAsk = true } }
            row { ListRow(I.Download, "Importar copia de seguridad", "Restaura lo que guardaste antes de desinstalar") { importLauncher.launch(arrayOf("*/*")) } }
            } } }
            item { Column { GroupHeader("Información"); GlassCard {
            row { ListRow(I.Chart, "Tu resumen", "Lo que más escuchas, horas de música y más") { vm.push(Route.Stats) } }
            row { ListRow(I.Help, "Ayuda y tutoriales", "Aprende lo básico y repasa los consejos") { vm.push(Route.Help) } }
            row {
                val (n, bytes) = Covers.cacheInfo()
                ListRow(I.Database, "Caché de portadas", "$n portadas · ${fmtSize(bytes)}") {
                    Covers.clearAll(); vm.toast("Caché limpiada")
                }
            }
            row { ListRow(I.Note, "Muse 3.14", "Reproductor nativo · com.blackpool2026.muse") {} }
            } } }
        }
    }
}

fun openBattery(ctx: Context) {
    try {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        val i = if (pm.isIgnoringBatteryOptimizations(ctx.packageName))
            Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        else Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
        ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Throwable) {
        try {
            ctx.startActivity(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Throwable) {}
    }
}

// ───────────────────────── temas ─────────────────────────
@Composable
fun ThemesScreen(vm: MuseViewModel) {
    val cur = vm.settings.themeId
    val groups = Themes.groups.filter { Themes.inGroup(it).isNotEmpty() || it == "Personalizado" }
    var group by remember {
        mutableStateOf(
            when (cur) {
                Themes.CUSTOM_COLOR, Themes.CUSTOM_IMAGE -> "Personalizado"
                else -> Themes.find(cur)?.group ?: groups.first()
            }
        )
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.setCustomImage(uri)
    }
    LaunchedEffect(Unit) { vm.tip("themes") }
    Column(Modifier.fillMaxSize()) {
        TopBar("Temas", { vm.pop() })
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) { groups.forEach { g -> Pill(g, g == group) { group = g } } }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            MText("Texto:", 13, FontWeight.Bold, LocalMuse.current.textDim)
            listOf("Auto", "Claro", "Oscuro").forEachIndexed { i, label ->
                Pill(label, vm.settings.textMode == i) { vm.update { it.copy(textMode = i) } }
            }
        }
        if (group == "Personalizado") {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                item { SectionTitle("Tu imagen de fondo") }
                item {
                    Column {
                        ImageTuning(vm, true) { picker.launch("image/*") }
                        if (cur == Themes.CUSTOM_IMAGE) MText(
                            "Imagen personalizada activa.", 13, color = LocalMuse.current.accent,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }
                item { SectionTitle("Tus colores") }
                item { CustomColorPanel(vm) }
            }
        } else {
            LazyVerticalGrid(
                GridCells.Adaptive(104.dp), contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (group == "Imagen" || group == "Abstractos") item(span = { GridItemSpan(maxLineSpan) }) {
                    ImageTuning(vm, false) {}
                }
                items(Themes.inGroup(group), key = { it.id }) { d ->
                    ThemeSwatch(d, d.id == cur) { vm.update { it.copy(themeId = d.id) } }
                }
            }
        }
    }
}

@Composable
fun ThemeSwatch(d: ThemeDef, selected: Boolean, onClick: () -> Unit) {
    val t = LocalMuse.current
    val shape = RoundedCornerShape(16.dp)
    val light = d.imageRes == 0 && Color(d.bg2).luminance() > 0.4f
    val tc = if (light) Color(0xFF16161A) else Color.White
    Box(
        Modifier.aspectRatio(0.78f).clip(shape)
            .border(if (selected) 2.5.dp else 1.dp, if (selected) t.accent else t.stroke, shape)
            .clickable(onClick = onClick)
    ) {
        if (d.imageRes != 0) {
            Image(painterResource(d.imageRes), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))))
        } else {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(d.bg1), Color(d.bg2), Color(d.bg3)))))
        }
        Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(Color(d.accent)).border(1.dp, tc.copy(alpha = 0.5f), CircleShape))
            Spacer(Modifier.width(1.dp))
            MText(d.name, 12, FontWeight.SemiBold, tc, Modifier.padding(top = 4.dp), 2)
        }
        if (selected) Box(
            Modifier.align(Alignment.TopEnd).padding(8.dp).size(22.dp).clip(CircleShape).background(t.accent),
            contentAlignment = Alignment.Center
        ) { Ic(I.Check, t.onAccent, 14.dp) }
    }
}

/** Como "crear documento", pero el selector se abre ya en la carpeta Descargas para no perder el archivo. */
class CreateInDownloads(mime: String) : ActivityResultContracts.CreateDocument(mime) {
    override fun createIntent(context: android.content.Context, input: String): android.content.Intent =
        super.createIntent(context, input).apply {
            putExtra(
                android.provider.DocumentsContract.EXTRA_INITIAL_URI,
                android.net.Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload")
            )
        }
}
