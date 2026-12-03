package com.blackpool2026.muse

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.blackpool2026.muse.data.AlbumInfo
import com.blackpool2026.muse.data.ArtistInfo
import com.blackpool2026.muse.data.CoverSearch
import com.blackpool2026.muse.data.Covers
import com.blackpool2026.muse.data.FolderInfo
import com.blackpool2026.muse.data.Id3
import com.blackpool2026.muse.data.TagWriter
import com.blackpool2026.muse.data.Library
import com.blackpool2026.muse.data.Playlist
import com.blackpool2026.muse.data.Settings
import com.blackpool2026.muse.data.Song
import com.blackpool2026.muse.data.Store
import com.blackpool2026.muse.data.UNKNOWN_ARTIST
import com.blackpool2026.muse.data.norm
import com.blackpool2026.muse.player.AudioFx
import com.blackpool2026.muse.player.PlayerConnection
import com.blackpool2026.muse.player.PlayerUi
import com.blackpool2026.muse.player.Voice
import com.blackpool2026.muse.widget.MuseWidget
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.Collator
import java.util.Locale

sealed class Route {
    data class Album(val key: Long) : Route()
    data class Artist(val name: String) : Route()
    data class Folder(val path: String) : Route()
    data class Playlist(val id: Long) : Route()
    data class Smart(val kind: String) : Route()
    data object Settings : Route()
    data object Themes : Route()
    data object Eq : Route()
    data object FolderPicker : Route()
    data object Help : Route()
    data object Stats : Route()
}

class MuseViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Context = app
    val conn = PlayerConnection(app)

    var songs by mutableStateOf<List<Song>>(emptyList()); private set
    var visible by mutableStateOf<List<Song>>(emptyList()); private set
    var albums by mutableStateOf<List<AlbumInfo>>(emptyList()); private set
    var artists by mutableStateOf<List<ArtistInfo>>(emptyList()); private set
    var folders by mutableStateOf<List<FolderInfo>>(emptyList()); private set
    var allFolders by mutableStateOf<List<FolderInfo>>(emptyList()); private set
    var scanned by mutableStateOf(0); private set
    var loading by mutableStateOf(false); private set
    var settings by mutableStateOf(Store.settings); private set
    var favorites by mutableStateOf(Store.favorites); private set
    var playlists by mutableStateOf<List<Playlist>>(Store.playlists); private set
    var plays by mutableStateOf(Store.plays); private set
    var hasPerm by mutableStateOf(Library.hasPermission(app))
    @set:JvmName("assignQuery")
    var query by mutableStateOf("")
    var tab by mutableStateOf(0)
    var playerOpen by mutableStateOf(false)
    var selection by mutableStateOf<Set<Long>>(emptySet())
    val route = mutableListOf<Route>()
    var routeTick by mutableStateOf(0); private set
    var custom by mutableStateOf(customImageFile().absolutePath); private set
    var pickerIds by mutableStateOf<List<Long>?>(null)
    var searchOpen by mutableStateOf(false)

    private var recomputeJob: Job? = null
    private val collator: Collator = Collator.getInstance(Locale("es")).apply { strength = Collator.PRIMARY }

    init {
        conn.connect()
        viewModelScope.launch {
            Store.rev.collect {
                settings = Store.settings
                favorites = Store.favorites
                playlists = Store.playlists
                plays = Store.plays
                recomputeVisible()
            }
        }
        if (hasPerm) scan(false)
    }

    override fun onCleared() {
        voice.stop()
        conn.release()
        super.onCleared()
    }

    fun toast(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

    // ---------- control por voz ----------
    var listening by mutableStateOf(false); private set
    var handsFree by mutableStateOf(ctx.getSharedPreferences("voice", Context.MODE_PRIVATE).getBoolean("hf", false)); private set
    /** La app está en pantalla (el reconocimiento continuo solo funciona así). */
    @Volatile var foreground = false; private set
    /** Lo rellena MainActivity: pide el permiso del micrófono. */
    var requestMic: (() -> Unit)? = null
    private var pendingListen = false

    val voice: Voice = Voice(app, { on ->
        listening = on
        if (on) com.blackpool2026.muse.player.PlaybackService.ignoreFocus(true)
        else if (!voice.isContinuous()) com.blackpool2026.muse.player.PlaybackService.ignoreFocus(false)
    }, { a, q -> voiceAction(a, q) }, { toast(it) })

    fun hasMic() = androidx.core.content.ContextCompat.checkSelfPermission(
        ctx, android.Manifest.permission.RECORD_AUDIO
    ) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /** Botón de micrófono: escucha una orden. */
    fun micClicked() {
        if (listening) { voice.stop(); return }
        if (!hasMic()) { pendingListen = true; requestMic?.invoke(); return }
        voice.listenOnce()
    }

    fun enableHandsFree(on: Boolean) {
        handsFree = on
        ctx.getSharedPreferences("voice", Context.MODE_PRIVATE).edit().putBoolean("hf", on).apply()
        if (!on) { voice.stop(); return }
        if (!hasMic()) { pendingListen = false; requestMic?.invoke(); return }
        if (foreground) voice.startContinuous()
    }

    fun onMicResult(granted: Boolean) {
        if (!granted) { handsFree = false; toast("Sin permiso de micrófono no se puede usar la voz"); return }
        if (pendingListen) { pendingListen = false; voice.listenOnce() }
        else if (handsFree && foreground) voice.startContinuous()
    }

    fun onForeground(fg: Boolean) {
        foreground = fg
        if (fg && handsFree && hasMic()) voice.startContinuous()
        else if (!fg) voice.stop()
    }

    private fun voiceAction(a: String, q: String): String? = when (a) {
        "next" -> { conn.next(); "Siguiente" }
        "prev" -> { conn.prev(); "Anterior" }
        "pause" -> { conn.pause(); "Pausa" }
        "play" -> { conn.play(); "Reproduciendo" }
        "shuffle" -> { conn.toggleShuffle(); "Aleatorio" }
        "repeat" -> { conn.cycleRepeat(); "Repetir" }
        "fav" -> {
            val id = conn.state.value.mediaId
            if (id >= 0) { Store.toggleFav(id); "Favorita" } else null
        }
        "search" -> {
            val words = Voice.norm(q).split(" ").filter { it.length > 1 }
            val songs = Library.songs
            var best = -1; var bestScore = 0
            if (words.isNotEmpty()) for ((i, sg) in songs.withIndex()) {
                val hay = Voice.norm(sg.title + " " + sg.artist + " " + sg.album)
                val sc = words.count { hay.contains(it) }
                if (sc > bestScore) { bestScore = sc; best = i }
            }
            if (best >= 0 && bestScore * 2 >= words.size) {
                conn.playQueue(songs, best); "Reproduciendo: ${songs[best].title}"
            } else "No encontré «$q»"
        }
        else -> null
    }

    // ---------- navegación ----------
    val current: Route? get() { routeTick; return route.lastOrNull() }
    fun push(r: Route) { route.add(r); routeTick++; clearSelection() }
    fun pop(): Boolean {
        if (route.isEmpty()) return false
        route.removeAt(route.size - 1); routeTick++; clearSelection(); return true
    }

    // ---------- biblioteca ----------
    fun onPermission() {
        hasPerm = Library.hasPermission(ctx)
        if (hasPerm) scan(false)
    }

    fun scan(full: Boolean) {
        if (loading) return
        loading = true
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                if (full) Covers.clearAll() else Covers.clearMisses()
                Library.scan(ctx)
            }
            applyLibrary()
            loading = false
        }
    }

    /** Se llama cuando MediaStore avisa de cambios (música nueva o borrada). */
    fun onMediaChanged() { if (hasPerm && !loading) scan(false) }

    private fun applyLibrary() {
        songs = Library.songs
        scanned = Library.all.size
        viewModelScope.launch {
            val list = Library.songs
            val all = Library.all
            val g = withContext(Dispatchers.Default) {
                val al = list.groupBy { it.albumKey }.map { (k, v) ->
                    val artistSet = v.map { it.artist }.distinct()
                    AlbumInfo(k, v[0].album, if (artistSet.size == 1) artistSet[0] else "Varios artistas",
                        v.sortedWith(compareBy<Song>({ it.track }, { it.title })))
                }.sortedWith { a, b -> collator.compare(a.name, b.name) }
                val ar = list.groupBy { it.artist }.map { (n, v) ->
                    ArtistInfo(n, v, v.map { it.albumKey }.distinct().size)
                }.sortedWith { a, b ->
                    if (a.name == UNKNOWN_ARTIST) 1 else if (b.name == UNKNOWN_ARTIST) -1 else collator.compare(a.name, b.name)
                }
                val fo = list.groupBy { it.folder }.map { (p, v) -> FolderInfo(p, v) }
                    .sortedWith { a, b -> collator.compare(a.name, b.name) }
                val fa = all.groupBy { it.folder }.map { (p, v) -> FolderInfo(p, v) }
                    .sortedWith { a, b -> collator.compare(a.name, b.name) }
                Triple(al, ar, fo) to fa
            }
            albums = g.first.first; artists = g.first.second; folders = g.first.third; allFolders = g.second
            recomputeVisible()
        }
    }

    fun sortSongs(list: List<Song>, s: Settings = settings): List<Song> {
        val cmp: Comparator<Song> = when (s.sortKey) {
            "artist" -> Comparator { a, b -> collator.compare(a.artist, b.artist).let { if (it != 0) it else collator.compare(a.title, b.title) } }
            "album" -> Comparator { a, b -> collator.compare(a.album, b.album).let { if (it != 0) it else a.track.compareTo(b.track) } }
            "added" -> Comparator { a, b -> a.dateAdded.compareTo(b.dateAdded) }
            "duration" -> Comparator { a, b -> a.durationMs.compareTo(b.durationMs) }
            "plays" -> Comparator { a, b -> (plays[a.id] ?: 0).compareTo(plays[b.id] ?: 0) }
            else -> Comparator { a, b -> collator.compare(a.title, b.title) }
        }
        val sorted = list.sortedWith(cmp)
        return if (s.sortAsc) sorted else sorted.reversed()
    }

    fun recomputeVisible() {
        recomputeJob?.cancel()
        val list = songs
        val q = norm(query.trim())
        val s = settings
        recomputeJob = viewModelScope.launch {
            val r = withContext(Dispatchers.Default) {
                val f = if (q.isEmpty()) list else list.filter { it.searchKey.contains(q) }
                sortSongs(f, s)
            }
            visible = r
        }
    }

    fun setQuery(q: String) { query = q; recomputeVisible() }

    fun filterSongs(list: List<Song>): List<Song> {
        val q = norm(query.trim())
        return if (q.isEmpty()) list else list.filter { it.searchKey.contains(q) }
    }

    // ---------- ajustes ----------
    fun update(persist: Boolean = true, f: (Settings) -> Settings) {
        Store.updateSettings(f, persist)
    }

    fun setSort(key: String) {
        update { it.copy(sortKey = key, sortAsc = if (it.sortKey == key) !it.sortAsc else true) }
    }

    fun applyFolders(sel: Set<String>?) {
        update { it.copy(folders = sel, onboarded = true) }
        Library.refilter()
        applyLibrary()
    }

    fun rescanWithSettings() { scan(false) }

    fun applyFx() = AudioFx.apply()

    // ---------- imagen personalizada ----------
    fun customImageFile(): File = File(ctx.filesDir, "custom_bg.jpg")

    fun setCustomImage(uri: Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@withContext false
                    val bmp = Covers.decodeBytes(bytes, 1400) ?: return@withContext false
                    FileOutputStream(customImageFile()).use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                    val accent = Covers.dominant(bmp)
                    val hsv = FloatArray(3)
                    android.graphics.Color.colorToHSV(accent, hsv)
                    hsv[1] = hsv[1].coerceAtLeast(0.45f); hsv[2] = 0.95f
                    val ac = android.graphics.Color.HSVToColor(hsv).toLong() and 0xFFFFFFFFL
                    update { it.copy(themeId = "custom_image", imgAccent = ac, imgRev = it.imgRev + 1) }
                    true
                } catch (_: Throwable) { false }
            }
            toast(if (ok) "Imagen aplicada" else "No se pudo usar esa imagen")
        }
    }

    // ---------- portadas personalizadas ----------
    /** Canciones a las que se aplicará la imagen que el usuario elija. */
    var coverTargets by mutableStateOf<List<Long>?>(null); private set

    /** Paso del cambio de portada: 0 = elegir origen, 1 = galería, 2 = buscar, 3 = navegador web. */
    var coverStep by mutableStateOf(0); private set
    /** Título (o álbum) con el que empieza la búsqueda, y su artista. */
    var coverQuery by mutableStateOf(""); private set
    var coverArtist by mutableStateOf(""); private set
    var coverWebQuery by mutableStateOf(""); private set
    /** Imagen ya obtenida, esperando que el usuario la recorte o ajuste. */
    var coverStaged by mutableStateOf<Bitmap?>(null); private set
    var coverBusy by mutableStateOf(false); private set
    private var coverBack = 2

    fun requestCover(list: List<Song>) {
        if (list.isEmpty()) return
        coverTargets = list.map { it.id }
        coverStep = 0; coverStaged = null; coverBusy = false
        val f = list.first()
        val sameAlbum = list.size > 1 && list.all { it.album == f.album } && f.album.isNotBlank()
        coverQuery = if (sameAlbum) f.album else f.title
        coverArtist = f.artist
    }

    fun coverFromGallery() { if (coverTargets != null) coverStep = 1 }
    fun coverFromWeb() { if (coverTargets != null) coverStep = 2 }
    fun coverBrowser(query: String) { if (coverTargets != null) { coverWebQuery = query; coverStep = 3 } }

    fun cancelCover() { coverTargets = null; coverStep = 0; coverStaged = null; coverBusy = false }

    /** Cierra la vista previa y vuelve a la pantalla de donde vino la imagen. */
    fun cancelPreview() { coverStaged = null; coverStep = coverBack }

    private suspend fun stage(bytes: ByteArray, back: Int): Boolean {
        val bmp = withContext(Dispatchers.IO) { try { Covers.decodeBytes(bytes, 1280) } catch (_: Throwable) { null } }
            ?: return false
        coverBack = back
        coverStaged = bmp
        return true
    }

    /** Descarga una imagen (enlace directo, enlace de página, "data:") y abre la vista previa. */
    fun stageFromUrl(url: String, alt: String? = null, back: Int = coverStep) {
        if (coverTargets == null || coverBusy) return
        coverBusy = true
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                CoverSearch.fetchImage(url) ?: alt?.let { CoverSearch.fetchImage(it) }
            }
            val ok = bytes != null && stage(bytes, back)
            coverBusy = false
            if (!ok) toast("No se pudo obtener esa imagen. Prueba con otra o usa Copiar imagen.")
        }
    }

    /** Usa lo que haya en el portapapeles: una imagen copiada o un enlace. */
    fun stageFromClipboard() {
        if (coverTargets == null || coverBusy) return
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val item = try { cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0) } catch (_: Throwable) { null }
        if (item == null) { toast("No hay nada copiado todavía"); return }
        val uri = item.uri
        val txt = try { item.coerceToText(ctx)?.toString()?.trim().orEmpty() } catch (_: Throwable) { "" }
        if (uri == null && !(txt.startsWith("http") || txt.startsWith("data:image"))) {
            toast("Copia una imagen o el enlace de una imagen"); return
        }
        coverBusy = true
        val back = coverStep
        viewModelScope.launch {
            var ok = false
            if (uri != null && uri.scheme != "http" && uri.scheme != "https") {
                val b = withContext(Dispatchers.IO) {
                    try { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } } catch (_: Throwable) { null }
                }
                if (b != null) ok = stage(b, back)
            }
            if (!ok && txt.isNotEmpty()) {
                val b = withContext(Dispatchers.IO) { CoverSearch.fetchImage(txt) }
                if (b != null) ok = stage(b, back)
            }
            coverBusy = false
            if (!ok) toast("No se pudo leer esa imagen. Prueba con \"Copiar imagen\" o el navegador de Muse.")
        }
    }

    /** Imagen elegida en la galería: abre la vista previa. */
    fun applyCover(uri: Uri) {
        if (coverTargets == null) return
        coverBusy = true
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                try { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } } catch (_: Throwable) { null }
            }
            val ok = bytes != null && stage(bytes, 0)
            coverBusy = false
            if (!ok) { toast("No se pudo usar esa imagen"); cancelCover() }
        }
    }

    /** Guarda la imagen de la vista previa como portada. */
    fun confirmCover(fit: Boolean, ox: Float, oy: Float) {
        val ids = coverTargets ?: return
        val bmp = coverStaged ?: return
        if (coverBusy) return
        coverBusy = true
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { Covers.setCustomBitmap(ids, bmp, fit, ox, oy) }
            coverBusy = false
            if (ok) {
                coverTargets = null; coverStep = 0; coverStaged = null
                Covers.notifyChanged(); widgetRefresh()
                toast(if (ids.size == 1) "Portada cambiada" else "Portada aplicada a ${ids.size} canciones")
                if (coverEmbed) embedCovers(ids)
            } else toast("No se pudo guardar la portada")
        }
    }

    // ---------- guardar dentro de los archivos (MP3) ----------
    class TagProgress(val done: Int, val total: Int, val failed: Int)

    var tagProgress by mutableStateOf<TagProgress?>(null); private set
    var permissionRequest by mutableStateOf<android.app.PendingIntent?>(null); private set
    var tagEditSongs by mutableStateOf<List<Song>?>(null); private set
    /** Guardar también la portada dentro del MP3 al cambiarla. */
    var coverEmbed by mutableStateOf(true)
    private var permWaiter: CompletableDeferred<Boolean>? = null
    private var tagJob: Job? = null
    private var tagCancel = false

    private fun toastLong(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()

    fun editInfo(list: List<Song>) { if (list.isNotEmpty()) tagEditSongs = list }
    fun closeEditor() { tagEditSongs = null }
    fun cancelTagWrite() { tagCancel = true }

    fun permissionResult(ok: Boolean) {
        permissionRequest = null
        permWaiter?.complete(ok)
        permWaiter = null
    }

    /** Android 11+ pide al usuario permiso para modificar estos archivos de audio. */
    private suspend fun askWrite(uris: List<Uri>): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 30) return true
        return try {
            val d = CompletableDeferred<Boolean>()
            permWaiter = d
            permissionRequest = android.provider.MediaStore.createWriteRequest(ctx.contentResolver, uris)
            d.await()
        } catch (_: Throwable) {
            permissionRequest = null
            false
        }
    }

    private fun rescanPaths(paths: List<String>) {
        val left = java.util.concurrent.atomic.AtomicInteger(paths.size)
        android.media.MediaScannerConnection.scanFile(ctx, paths.toTypedArray(), null) { _, _ ->
            if (left.decrementAndGet() == 0) viewModelScope.launch { scan(false) }
        }
    }

    /** Escribe cambios en las etiquetas de varios MP3, con progreso y copia de seguridad temporal por archivo. */
    fun writeTags(items: List<Pair<Song, Id3.Edit>>) {
        if (tagJob?.isActive == true) { toast("Ya hay un guardado en curso"); return }
        val mp3 = items.filter { TagWriter.isMp3(it.first) }
        val skipped = items.size - mp3.size
        if (mp3.isEmpty()) { toastLong("Solo se pueden modificar archivos MP3"); return }
        tagCancel = false
        tagJob = viewModelScope.launch {
            var done = 0
            var failed = 0
            var lastErr = ""
            val okPaths = ArrayList<String>()
            tagProgress = TagProgress(0, mp3.size, 0)
            loop@ for (chunk in mp3.chunked(100)) {
                if (!askWrite(chunk.map { it.first.uri })) {
                    lastErr = "no diste permiso para modificar los archivos"
                    failed = mp3.size - done
                    break@loop
                }
                for ((song, edit) in chunk) {
                    if (tagCancel) { failed += mp3.size - done - failed; lastErr = "cancelado"; break@loop }
                    val err = withContext(Dispatchers.IO) { TagWriter.apply(ctx, song.uri, edit) }
                    if (err == null) { done++; okPaths.add(song.path) } else { failed++; lastErr = err }
                    tagProgress = TagProgress(done + failed, mp3.size, failed)
                }
            }
            tagProgress = null
            if (okPaths.isNotEmpty()) rescanPaths(okPaths)
            val sb = StringBuilder()
            sb.append(if (done == 1) "1 archivo guardado" else "$done archivos guardados")
            if (failed > 0) sb.append(". $failed sin guardar: $lastErr")
            if (skipped > 0) sb.append(". $skipped no son MP3")
            toastLong(sb.toString())
        }
    }

    /** Guarda la portada propia de estas canciones dentro de sus archivos MP3. */
    fun embedCovers(ids: List<Long>) {
        val items = ids.mapNotNull { id ->
            val s = Library.byId[id] ?: return@mapNotNull null
            val b = Covers.customBytes(id) ?: return@mapNotNull null
            s to Id3.Edit(cover = b)
        }
        if (items.isEmpty()) { toast("No hay portadas propias para guardar"); return }
        writeTags(items)
    }

    fun embedAllCovers() = embedCovers(Covers.customIds())

    // ---------- copia de seguridad ----------
    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    val json = Store.exportBackup { Library.byId[it]?.path }
                    ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray(Charsets.UTF_8)) } != null
                } catch (_: Throwable) { false }
            }
            toast(if (ok) "Copia de seguridad guardada" else "No se pudo guardar la copia")
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                try { ctx.contentResolver.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) } } catch (_: Throwable) { null }
            }
            val byPath = Library.all.associate { it.path to it.id }
            val res = text?.let { Store.importBackup(it, { p -> byPath[p] }, File(custom).exists()) }
            if (res == null) toast("Ese archivo no es una copia de Muse")
            else { toastLong("Restaurado: $res"); rescanWithSettings(); applyFx() }
        }
    }

    fun removeCover(list: List<Song>) {
        Covers.removeCustom(list.map { it.id })
        Covers.notifyChanged()
        widgetRefresh()
        toast("Portada original restaurada")
    }

    // ---------- tutoriales ----------
    /** Tutorial que se está mostrando ahora (o null). */
    var pendingTutorial by mutableStateOf<String?>(null); private set

    /** Muestra el tutorial `id` solo la primera vez y si no hay otro abierto. */
    fun tip(id: String) {
        if (pendingTutorial == null && !settings.tutorialSeen.contains(id)) pendingTutorial = id
    }

    fun openTutorial(id: String) { pendingTutorial = id }

    fun closeTutorial() {
        val id = pendingTutorial ?: return
        pendingTutorial = null
        if (!settings.tutorialSeen.contains(id)) update { it.copy(tutorialSeen = it.tutorialSeen + id) }
    }

    // ---------- reproducción ----------
    fun play(list: List<Song>, index: Int) { Store.setSnapLabel(sourceLabel()); conn.playQueue(list, index) }
    fun playShuffle(list: List<Song>) { Store.setSnapLabel(sourceLabel()); conn.playShuffled(list) }

    /** Nombre de la lista o pantalla actual, para recordar qué se estaba escuchando. */
    private fun sourceLabel(): String {
        if (selection.isNotEmpty()) return "Selección"
        return when (val r = route.lastOrNull()) {
            is Route.Album -> albums.firstOrNull { it.key == r.key }?.name ?: "Álbum"
            is Route.Artist -> r.name
            is Route.Folder -> folders.firstOrNull { it.path == r.path }?.name ?: "Carpeta"
            is Route.Playlist -> playlists.firstOrNull { it.id == r.id }?.name ?: "Lista"
            is Route.Smart -> when (r.kind) {
                "top" -> "Más escuchadas"; "recent" -> "Reproducidas recientemente"
                "added" -> "Agregadas recientemente"; else -> "Favoritas"
            }
            else -> if (tab == 4) "Favoritas" else "Todas las canciones"
        }
    }

    /** Mezclas rápidas del inicio: reproducen en aleatorio inteligente un grupo de canciones. */
    fun mix(kind: String) {
        val now = System.currentTimeMillis()
        val lp = Store.lastPlayed
        val pl = Store.plays
        val (label, list) = when (kind) {
            "new" -> "Nunca escuchadas" to songs.filter { (pl[it.id] ?: 0) == 0 }
            "old" -> "Redescubrir" to songs.filter { val t = lp[it.id]; t != null && now - t > 30L * 86_400_000L }
            "short" -> "Canciones cortas" to songs.filter { it.durationMs in 1..200_000L }
            "fav" -> "Favoritas" to songs.filter { favorites.contains(it.id) }
            else -> "Mezcla inteligente" to songs
        }
        if (list.isEmpty()) {
            toast(when (kind) {
                "new" -> "Ya escuchaste todas tus canciones"
                "old" -> "Aún no hay canciones olvidadas (más de 30 días sin sonar)"
                "fav" -> "Aún no tienes favoritas"
                else -> "No hay canciones para esta mezcla"
            })
            return
        }
        Store.setSnapLabel(label)
        conn.playShuffled(list)
        toast("$label · ${list.size} canciones")
    }

    class ResumeInfo(val song: Song, val label: String, val count: Int)

    /** Lo último que se estaba escuchando: de la cola actual o, si no hay, de la sesión guardada. */
    fun resumeInfo(ui: PlayerUi): ResumeInfo? {
        if (ui.queue.isNotEmpty() && ui.mediaId > 0) {
            val s = Library.byId[ui.mediaId] ?: return null
            return ResumeInfo(s, Store.snapLabel, ui.queue.size)
        }
        val snap = Store.loadSnap() ?: return null
        val s = snap.ids.getOrNull(snap.index)?.let { Library.byId[it] } ?: return null
        return ResumeInfo(s, Store.snapLabel, snap.ids.size)
    }

    /** Vuelve a reproducir lo último que se estaba escuchando. */
    fun resume() = conn.toggle()

    // ---------- selección múltiple ----------
    fun toggleSelect(id: Long) { selection = if (selection.contains(id)) selection - id else selection + id }
    fun clearSelection() { if (selection.isNotEmpty()) selection = emptySet() }
    fun selectAll(list: List<Song>) { selection = list.map { it.id }.toSet() }
    fun selectedSongs(list: List<Song>): List<Song> = list.filter { selection.contains(it.id) }

    // ---------- favoritas / listas ----------
    fun toggleFav(id: Long) { Store.toggleFav(id) }
    fun addFavs(list: List<Song>) {
        Store.setFavorites(favorites + list.map { it.id })
        toast("${list.size} añadidas a favoritas")
    }
    fun createPlaylist(name: String, ids: List<Long>) {
        Store.createPlaylist(name, ids); toast("Lista creada")
    }
    fun addToPlaylist(pid: Long, ids: List<Long>) {
        val n = Store.addToPlaylist(pid, ids)
        toast(if (n == 0) "Ya estaban en la lista" else "$n canción(es) añadidas")
    }

    fun smartList(kind: String): List<Song> {
        val all = songs
        return when (kind) {
            "fav" -> all.filter { favorites.contains(it.id) }
            "top" -> all.filter { (plays[it.id] ?: 0) > 0 }.sortedByDescending { plays[it.id] ?: 0 }.take(100)
            "recent" -> {
                val lp = Store.lastPlayed
                all.filter { lp.containsKey(it.id) }.sortedByDescending { lp[it.id] ?: 0L }.take(100)
            }
            "added" -> all.sortedByDescending { it.dateAdded }.take(100)
            else -> emptyList()
        }
    }

    fun playlistSongs(p: Playlist): List<Song> {
        val m = Library.byId
        return p.ids.mapNotNull { m[it] }
    }

    fun widgetRefresh() = MuseWidget.refresh(ctx)
}
