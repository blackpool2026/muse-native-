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
import com.blackpool2026.muse.data.plural
import com.blackpool2026.muse.data.sortKey
import com.blackpool2026.muse.data.Id3
import com.blackpool2026.muse.data.TagWriter
import com.blackpool2026.muse.data.Library
import com.blackpool2026.muse.data.Playlist
import com.blackpool2026.muse.data.Lyrics
import com.blackpool2026.muse.data.LyricsRepo
import com.blackpool2026.muse.data.ArtistPhotos
import com.blackpool2026.muse.data.Settings
import com.blackpool2026.muse.data.Stamps
import com.blackpool2026.muse.data.Loudness
import com.blackpool2026.muse.data.Song
import com.blackpool2026.muse.data.Store
import com.blackpool2026.muse.data.ArtistFix
import com.blackpool2026.muse.data.DateFix
import com.blackpool2026.muse.data.UNKNOWN_ARTIST
import com.blackpool2026.muse.data.norm
import com.blackpool2026.muse.player.AudioFx
import com.blackpool2026.muse.player.PlayerConnection
import com.blackpool2026.muse.player.PlayerUi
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
    data object AssignArtist : Route()
    data object Duplicates : Route()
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
        conn.release()
        super.onCleared()
    }

    fun toast(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

    /** La app está en pantalla (la barra de progreso solo se actualiza así: ahorra batería). */
    @Volatile var foreground = false; private set
    fun onForeground(fg: Boolean) { foreground = fg }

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
            readStamps()
            startLoudness()
        }
    }

    // ---------- sello de Muse (fecha dentro del MP3) ----------
    var unstampedCount by mutableStateOf(0); private set
    var stampBannerHidden by mutableStateOf(false)
    private var stampJob: Job? = null

    /** Lee en segundo plano el sello de los MP3 nuevos; si aparecen fechas, las aplica a la biblioteca. */
    fun readStamps() {
        if (stampJob?.isActive == true) return
        stampJob = viewModelScope.launch {
            val found = withContext(Dispatchers.IO) { Stamps.readNew(ctx, Library.all) }
            if (found) {
                withContext(Dispatchers.IO) { Library.scan(ctx) }
                applyLibrary()
            }
            unstampedCount = Stamps.unstamped(Library.all).size
        }
    }

    /** Escribe el sello (fecha original + identificador) dentro de los MP3 que todavía no lo tienen. */
    fun stampSongs() {
        val todo = Stamps.unstamped(Library.all)
        if (todo.isEmpty()) { toast("Todas las canciones MP3 ya tienen sello"); return }
        val now = System.currentTimeMillis() / 1000
        val items = todo.map { s ->
            val m = try { File(s.path).lastModified() / 1000 } catch (_: Throwable) { 0L }
            val d = listOf(s.dateAdded, m).filter { it in 1..now }.minOrNull() ?: now
            s to Id3.Edit(stampId = java.util.UUID.randomUUID().toString(), stampDate = d)
        }
        writeTags(items, "Sellando canciones")
    }


    /** Canciones cuyo artista es desconocido. */
    fun unknownArtistSongs(): List<Song> = Library.all.filter { it.artist == UNKNOWN_ARTIST }

    /** Pone este artista a varias canciones. Siempre se guarda en Muse; con [inFile] también dentro de los MP3. */
    fun assignArtist(list: List<Song>, name: String, inFile: Boolean) {
        val n = name.trim()
        if (n.isEmpty() || list.isEmpty()) return
        ArtistFix.set(ctx, list, n)
        scan(false)
        toast(if (list.size == 1) "Artista asignado" else "Artista asignado a ${list.size} canciones")
        if (inFile) writeTags(list.map { it to Id3.Edit(artist = n) }, "Guardando artista en los archivos")
    }

    /** Foto del artista (Deezer) o null. */
    suspend fun artistPhoto(name: String): File? =
        if (!settings.artistPhotos) null else withContext(Dispatchers.IO) { ArtistPhotos.get(ctx, name) }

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
                }.sortedWith { a, b -> collator.compare(sortKey(a.name), sortKey(b.name)) }
                // "AI Soundtracks Studio" y "AI SOUNDTRACKS STUDIO" son el mismo artista: se unen sin importar mayúsculas.
                val ar = list.groupBy { it.artist.trim().lowercase() }.map { (_, v) ->
                    val n = v.groupingBy { it.artist }.eachCount().maxByOrNull { it.value }!!.key
                    ArtistInfo(n, v, v.map { it.albumKey }.distinct().size)
                }.sortedWith { a, b ->
                    if (a.name == UNKNOWN_ARTIST) 1 else if (b.name == UNKNOWN_ARTIST) -1 else collator.compare(sortKey(a.name), sortKey(b.name))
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
    // ---------- normalización de volumen ----------
    var loudDone by mutableStateOf(0); private set
    var loudTotal by mutableStateOf(0); private set

    fun startLoudness() {
        if (!settings.normalize) return
        Loudness.start(ctx, { settings.normalize }, { loudDone = Loudness.done; loudTotal = Loudness.total })
    }

    fun setNormalize(on: Boolean) {
        update { it.copy(normalize = on) }
        if (on) startLoudness()
        com.blackpool2026.muse.player.PlaybackService.refreshNorm()
    }

    fun setNormTarget(i: Int) {
        update { it.copy(normTarget = i) }
        com.blackpool2026.muse.player.PlaybackService.refreshNorm()
    }

    fun reanalyze() {
        Loudness.reset(ctx)
        loudDone = 0
        startLoudness()
    }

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

    // ---------- letras ----------
    /** 0 = sin pedir, 1 = buscando, 2 = encontrada, 3 = no hay, 4 = sin conexión. */
    var lyricsState by mutableStateOf(0); private set
    var lyrics by mutableStateOf<Lyrics?>(null); private set
    private var lyricsFor = -1L

    fun loadLyrics(song: Song, force: Boolean = false) {
        if (!force && lyricsFor == song.id && (lyricsState == 1 || lyricsState == 2 || lyricsState == 3)) return
        lyricsFor = song.id
        lyrics = null
        lyricsState = 1
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { LyricsRepo.load(ctx, song, settings.lyricsOnline, force) }
            if (lyricsFor != song.id) return@launch
            lyrics = r.lyrics
            lyricsState = if (r.lyrics != null) 2 else if (r.offline) 4 else 3
        }
    }

    fun importLyrics(song: Song, uri: Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    val raw = ctx.contentResolver.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) } ?: return@withContext false
                    if (LyricsRepo.parse(raw, "importada") == null) return@withContext false
                    LyricsRepo.save(ctx, song.id, raw, "importada"); true
                } catch (_: Throwable) { false }
            }
            if (ok) { toast("Letra guardada"); lyricsFor = -1L; loadLyrics(song) } else toast("No se pudo leer ese archivo como letra")
        }
    }

    fun removeLyrics(song: Song) {
        LyricsRepo.clear(ctx, song.id)
        lyricsFor = song.id; lyrics = null; lyricsState = 3
        toast("Letra quitada")
    }

    // ---------- añadir carpeta ----------
    private val audioExt = setOf("mp3", "m4a", "aac", "flac", "ogg", "oga", "opus", "wav", "wma", "amr", "mka", "m4b")

    /** Convierte el Uri de un árbol del selector de carpetas en una ruta real ("primary:Music/X" -> /storage/emulated/0/Music/X). */
    private fun treePath(uri: Uri): String? {
        val id = try { android.provider.DocumentsContract.getTreeDocumentId(uri) } catch (_: Throwable) { return null }
        val vol = id.substringBefore(':')
        val rel = id.substringAfter(':', "")
        val root = if (vol.equals("primary", true)) "/storage/emulated/0" else "/storage/$vol"
        return if (rel.isEmpty()) root else "$root/$rel"
    }

    fun addFolder(uri: Uri) {
        val dir = treePath(uri)?.trimEnd('/')
        if (dir == null || !File(dir).isDirectory) { toast("No pude abrir esa carpeta"); return }
        loading = true
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) {
                val list = ArrayList<String>()
                try {
                    File(dir).walkTopDown().onEnter { it.name != "Android" || it.parent != "/storage/emulated/0" }
                        .maxDepth(8).forEach { f ->
                            if (f.isFile && f.extension.lowercase() in audioExt && list.size < 20000) list.add(f.absolutePath)
                        }
                } catch (_: Throwable) {}
                list
            }
            if (found.isEmpty()) {
                loading = false
                toast("No encontré música en esa carpeta (o Android no deja leerla)")
                return@launch
            }
            // Pide a Android que indexe esos archivos y espera a que termine.
            withContext(Dispatchers.IO) {
                val latch = java.util.concurrent.CountDownLatch(found.size)
                android.media.MediaScannerConnection.scanFile(ctx, found.toTypedArray(), null) { _, _ -> latch.countDown() }
                try { latch.await(90, java.util.concurrent.TimeUnit.SECONDS) } catch (_: Throwable) {}
                Library.scan(ctx)
            }
            val dirs = found.map { it.substringBeforeLast('/') }.toSet()
            update { st ->
                val f = st.folders
                st.copy(
                    extraFolders = st.extraFolders + dir,
                    folders = if (f == null) null else f + dirs,
                    onboarded = true
                )
            }
            Library.refilter()
            applyLibrary()
            loading = false
            val n = Library.songs.count { s -> s.folder == dir || s.folder.startsWith("$dir/") }
            toast(if (n > 0) "Añadida «${File(dir).name}»: ${plural(n, "canción", "canciones")}" else "Carpeta añadida, pero Android aún no indexó las canciones")
        }
    }

    fun removeExtraFolder(dir: String) {
        update { st ->
            st.copy(
                extraFolders = st.extraFolders - dir,
                folders = st.folders?.filterNot { it == dir || it.startsWith("$dir/") }?.toSet()
            )
        }
        Library.refilter()
        applyLibrary()
    }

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
    class TagProgress(val done: Int, val total: Int, val failed: Int, val label: String = "Guardando en los archivos")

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
    fun writeTags(items: List<Pair<Song, Id3.Edit>>, label: String = "Guardando en los archivos") {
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
            tagProgress = TagProgress(0, mp3.size, 0, label)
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
                    tagProgress = TagProgress(done + failed, mp3.size, failed, label)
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

    /** Guarda en un archivo la fecha en que se descargó cada canción, para que Muse en la PC la conserve. */
    fun exportDates(uri: Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    val arr = org.json.JSONArray()
                    for (s in Library.all) {
                        val a = if (s.dateAdded < 100_000_000_000L) s.dateAdded * 1000 else s.dateAdded
                        val m = try { File(s.path).lastModified() } catch (_: Throwable) { 0L }
                        val d = listOf(a, m).filter { it > 0 }.minOrNull() ?: continue
                        arr.put(org.json.JSONObject().put("n", s.path.substringAfterLast('/')).put("s", s.size).put("d", d))
                    }
                    val json = org.json.JSONObject().put("muse_dates", 1).put("items", arr).toString()
                    ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray(Charsets.UTF_8)) } != null
                } catch (_: Throwable) { false }
            }
            toast(if (ok) "Fechas guardadas en muse-fechas.json (revisa la carpeta Descargas)" else "No se pudo guardar el archivo")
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


    // ---------- sincronizar con la PC (muse-sync.json) ----------
    fun exportSync(uri: Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    val json = com.blackpool2026.muse.data.SyncFile.export(Library.all, Store.favorites, Store.playlists)
                    ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray(Charsets.UTF_8)) } != null
                } catch (_: Throwable) { false }
            }
            toast(if (ok) "Archivo de sincronización guardado" else "No se pudo guardar")
        }
    }

    fun importSync(uri: Uri, mode: com.blackpool2026.muse.data.SyncFile.DateMode = com.blackpool2026.muse.data.SyncFile.DateMode.OLDEST) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                try { ctx.contentResolver.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) } } catch (_: Throwable) { null }
            }
            var newFavs = 0
            val artistGroups = HashMap<String, MutableList<Song>>()
            val res = text?.let {
                com.blackpool2026.muse.data.SyncFile.merge(it, Library.all, mode) { favs, lists, arts, dates ->
                    val before = Store.favorites
                    newFavs = favs.count { id -> !before.contains(id) }
                    Store.setFavorites(before + favs)
                    for ((name, ids) in lists) {
                        val ex = Store.playlists.firstOrNull { p -> p.name.equals(name, ignoreCase = true) }
                        if (ex == null) Store.createPlaylist(name, ids) else Store.addToPlaylist(ex.id, ids)
                    }
                    for ((id, a) in arts) Library.byId[id]?.let { sg -> artistGroups.getOrPut(a) { ArrayList() }.add(sg) }
                    if (dates.isNotEmpty()) DateFix.set(ctx, dates)
                }
            }
            if (res == null) { toast("Ese archivo no es de sincronización de Muse"); return@launch }
            for ((a, list) in artistGroups) ArtistFix.set(ctx, list, a)
            if (artistGroups.isNotEmpty() || res.dates > 0) scan(false)
            toastLong("Sincronizado: $newFavs favoritas nuevas, ${res.lists} listas, ${res.artists} artistas, ${res.dates} fechas" +
                if (res.missing > 0) " · ${res.missing} canciones no encontradas aquí" else "")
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
            "never" -> all.filter { (plays[it.id] ?: 0) == 0 }.sortedByDescending { it.dateAdded }
            "week" -> {
                val from = System.currentTimeMillis() / 1000 - 7 * 86400L
                all.filter { it.dateAdded >= from }.sortedByDescending { it.dateAdded }
            }
            "month" -> {
                val lp = Store.lastPlayed
                val from = System.currentTimeMillis() - 30 * 86400_000L
                all.filter { (lp[it.id] ?: 0L) >= from }.sortedByDescending { plays[it.id] ?: 0 }
            }
            "forgot" -> {
                val lp = Store.lastPlayed
                val to = System.currentTimeMillis() - 90 * 86400_000L
                all.filter { (plays[it.id] ?: 0) > 0 && (lp[it.id] ?: Long.MAX_VALUE) < to }.sortedBy { lp[it.id] ?: 0L }
            }
            else -> emptyList()
        }
    }


    /** Borra canciones del teléfono. En Android 11+ el sistema pide confirmación. */
    fun deleteSongs(list: List<Song>) {
        if (list.isEmpty()) return
        viewModelScope.launch {
            val deleted: Int
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                val ok = try {
                    val d = CompletableDeferred<Boolean>()
                    permWaiter = d
                    permissionRequest = android.provider.MediaStore.createDeleteRequest(ctx.contentResolver, list.map { it.uri })
                    d.await()
                } catch (_: Throwable) { permissionRequest = null; false }
                deleted = if (ok) list.size else 0
            } else {
                deleted = withContext(Dispatchers.IO) {
                    list.count { try { ctx.contentResolver.delete(it.uri, null, null) > 0 } catch (_: Throwable) { false } }
                }
            }
            if (deleted > 0) scan(false)
            toast(if (deleted == 0) "No se borró nada" else if (deleted == 1) "1 canción borrada" else "$deleted canciones borradas")
        }
    }

    fun playlistSongs(p: Playlist): List<Song> {
        val m = Library.byId
        return p.ids.mapNotNull { m[it] }
    }

    fun widgetRefresh() = MuseWidget.refresh(ctx)
}
