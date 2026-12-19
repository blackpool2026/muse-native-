package com.blackpool2026.muse.player

import android.app.PendingIntent
import android.content.Context
import android.os.PowerManager
import android.content.ContentUris
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.SystemClock
import android.widget.Toast
import android.os.Looper
import android.provider.MediaStore
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.blackpool2026.muse.MainActivity
import com.blackpool2026.muse.R
import com.blackpool2026.muse.data.Library
import com.blackpool2026.muse.data.Loudness
import com.blackpool2026.muse.data.SmartShuffle
import com.blackpool2026.muse.data.Store
import com.blackpool2026.muse.widget.MuseWidget
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow

@UnstableApi
class PlaybackService : MediaSessionService() {

    companion object {
        @Volatile var instance: PlaybackService? = null
        const val CMD_SHUFFLE = "muse.shuffle"
        const val CMD_FAV = "muse.fav"
        const val CMD_REPEAT = "muse.repeat"
        /** Reproducir una lista completa: ids, start y shuffle (el orden aleatorio lo calcula el servicio). */
        const val CMD_PLAY = "muse.play"
        private const val PREFS = "muse_service"
        const val CHANNEL = "muse_playback"

        /** Momento (epoch ms) en que se apaga la música; 0 = temporizador desactivado. */
        val sleepEnd = MutableStateFlow(0L)

        /** true = se detendrá al terminar la canción actual. */
        val sleepTrack = MutableStateFlow(false)

        /** minutes: 0 = desactivar, -1 = al terminar la canción, >0 = en esos minutos. */
        /** Suma minutos a un temporizador ya activo. */
        fun addSleep(minutes: Int) {
            if (sleepEnd.value <= 0L) return
            instance?.player?.volume = 1f
            sleepEnd.value = sleepEnd.value + minutes * 60_000L
            instance?.kick()
        }

        /** Reaplica la normalización (al activarla o cambiar el objetivo en Ajustes). */
        fun refreshNorm() { instance?.handler?.post { instance?.applyNorm() } }

        fun setSleep(minutes: Int) {
            instance?.player?.volume = 1f
            instance?.player?.pauseAtEndOfMediaItems = (minutes == -1)
            sleepTrack.value = (minutes == -1)
            sleepEnd.value = if (minutes <= 0) 0L else System.currentTimeMillis() + minutes * 60_000L
            instance?.kick()
        }
    }

    private var session: MediaSession? = null
    lateinit var player: ExoPlayer
        private set
    private val handler = Handler(Looper.getMainLooper())
    private var errCount = 0
    private var errWindowStart = 0L
    private var counted = false
    private var lastSave = 0L
    private var playAfterRestore = false
    /** El sistema reinició el servicio tras cerrarlo (sin que el usuario pausara): hay que seguir sonando. */
    private var autoResume = false
    private var prevIndex = -1
    private var fadeStep = 0

    private val tick = object : Runnable {
        override fun run() {
            onTick()
            handler.postDelayed(this, nextDelay())
        }
    }

    /** Ahorro de batería: el reloj interno solo va rápido si hace falta (música + pantalla encendida). */
    private fun nextDelay(): Long {
        if (!player.isPlaying && sleepEnd.value <= 0L) return 30_000L
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        return if (player.isPlaying && pm.isInteractive) 1000L else 5000L
    }

    /** Pone la ganancia de normalización de la canción actual; si aún no está medida, la mide ahora. */
    fun applyNorm() {
        val s0 = Store.settings
        if (!s0.normalize) { AudioFx.setNorm(0f); return }
        val song = player.currentMediaItem?.mediaId?.toLongOrNull()?.let { Library.byId[it] }
        if (song == null) { AudioFx.setNorm(0f); return }
        Loudness.ensureLoaded(this)
        AudioFx.setNorm(Loudness.gainDb(song, s0.normTarget))
        if (!Loudness.has(song)) {
            val mid = song.id
            Thread {
                Loudness.measureNow(this, song)
                handler.post {
                    if (player.currentMediaItem?.mediaId?.toLongOrNull() == mid) {
                        AudioFx.setNorm(Loudness.gainDb(song, Store.settings.normTarget))
                    }
                }
            }.start()
        }
    }

    /** Fundido entre canciones: la nueva entra suave si la anterior terminó sola. */
    private fun onTrackChanged(reason: Int) {
        val x = Store.settings.xfade
        if (x > 0 && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && sleepEnd.value <= 0L) {
            xfadeIn(x * 500L)
        } else if (xfading) {
            xfading = false
            handler.removeCallbacks(xfadeRun)
            if (sleepEnd.value <= 0L) player.volume = 1f
        }
    }

    private var xfading = false
    private var xfadeStart = 0L
    private var xfadeLen = 1L
    private val xfadeRun = object : Runnable {
        override fun run() {
            val p = ((SystemClock.elapsedRealtime() - xfadeStart) / xfadeLen.toFloat()).coerceIn(0f, 1f)
            if (sleepEnd.value <= 0L) player.volume = p
            if (p < 1f) handler.postDelayed(this, 50) else xfading = false
        }
    }
    private fun xfadeIn(lenMs: Long) {
        handler.removeCallbacks(fade)
        handler.removeCallbacks(xfadeRun)
        xfading = true
        xfadeLen = lenMs.coerceAtLeast(200L)
        xfadeStart = SystemClock.elapsedRealtime()
        player.volume = 0f
        handler.post(xfadeRun)
    }

    /** Fundido de salida en el último tramo de la canción (solo si hay otra después y no se repite una sola). */
    private val xfadeOutRun = object : Runnable { override fun run() { xfadeOutTick() } }

    private fun xfadeOutTick() {
        handler.removeCallbacks(xfadeOutRun)
        val x = Store.settings.xfade
        if (x <= 0 || !player.isPlaying || sleepEnd.value > 0L || xfading) return
        if (player.repeatMode == Player.REPEAT_MODE_ONE || !player.hasNextMediaItem()) return
        val dur = player.duration
        if (dur <= 0L) return
        val left = dur - player.currentPosition
        val len = x * 500L
        if (left in 1 until len) {
            player.volume = (left / len.toFloat()).coerceIn(0f, 1f)
            handler.postDelayed(xfadeOutRun, 60)
        } else {
            if (player.volume < 1f) player.volume = 1f
            if (left < len + 1500L) handler.postDelayed(xfadeOutRun, 150)
        }
    }

    private fun kick() { handler.removeCallbacks(tick); handler.post(tick) }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // Al terminar la vuelta en aleatorio + repetir lista, se genera un orden nuevo (no el mismo otra vez).
            val idx = player.currentMediaItemIndex
            if (player.shuffleModeEnabled && player.repeatMode == Player.REPEAT_MODE_ALL &&
                player.mediaItemCount > 2 && prevIndex >= 0
            ) {
                val tl = player.currentTimeline
                if (!tl.isEmpty && prevIndex == tl.getLastWindowIndex(true) && idx == tl.getFirstWindowIndex(true)) applySmartOrder()
            }
            prevIndex = idx
            counted = false
            applyNorm()
            onTrackChanged(reason)
            pushWidget()
            updateLayout()
            saveSnap(false)
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            saveSnap(true)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) { fadeIn(); BatteryStats.onPlayStart(this@PlaybackService) }
            else BatteryStats.onPlayStop(this@PlaybackService)
            kick()
            pushWidget()
            if (!isPlaying) saveSnap(false)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // Se recuerda si el usuario quería música sonando; solo una pausa suya (o un fin de lista) lo apaga.
            try { getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("playing", playWhenReady).apply() } catch (_: Throwable) {}
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                // "Apagar al terminar la canción" ya cumplió su función.
                player.pauseAtEndOfMediaItems = false
                sleepTrack.value = false
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int
        ) { pushWidget() }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (shuffleModeEnabled) applySmartOrder()
            updateLayout()
            pushWidget()
            saveSnap(false)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            updateLayout()
            pushWidget()
            saveSnap(false)
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) { AudioFx.attach(audioSessionId) }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) AudioFx.attach(player.audioSessionId)
            if (playbackState == Player.STATE_ENDED) {
                try { getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("playing", false).apply() } catch (_: Throwable) {}
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            // Se anota el último error para poder diagnosticarlo.
            try {
                getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString("lastError", "${error.errorCodeName}: ${error.message}").apply()
            } catch (_: Throwable) {}
            // Freno: si fallan varias pistas seguidas en pocos segundos, el problema no es un archivo suelto
            // y saltar de una en una recorrería toda la cola a toda velocidad. Se pausa y se avisa.
            val now = SystemClock.elapsedRealtime()
            if (now - errWindowStart > 10_000L) { errWindowStart = now; errCount = 0 }
            errCount++
            if (errCount > 3) {
                errCount = 0
                player.pause()
                Toast.makeText(this@PlaybackService, "Error de reproducción (${error.errorCodeName}). Pausado.", Toast.LENGTH_LONG).show()
                return
            }
            // Archivo dañado o movido: pasar a la siguiente sin quedarse atascado.
            if (player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.prepare()
                player.play()
            } else {
                // Un fallo suelto no debe cortar la música: reintenta una vez desde el principio de la pista.
                player.prepare()
            }
        }
    }

    private val callback = object : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val cmds = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(SessionCommand(CMD_SHUFFLE, Bundle.EMPTY))
                .add(SessionCommand(CMD_FAV, Bundle.EMPTY))
                .add(SessionCommand(CMD_REPEAT, Bundle.EMPTY))
                .add(SessionCommand(CMD_PLAY, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(cmds)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                CMD_PLAY -> {
                    val ok = playList(
                        args.getLongArray("ids") ?: LongArray(0), args.getInt("start", 0), args.getBoolean("shuffle", false)
                    )
                    if (!ok) return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_UNKNOWN))
                }
                CMD_SHUFFLE -> player.shuffleModeEnabled = !player.shuffleModeEnabled
                CMD_REPEAT -> player.repeatMode = when (player.repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
                CMD_FAV -> {
                    player.currentMediaItem?.mediaId?.toLongOrNull()?.let { Store.toggleFav(it) }
                    updateLayout()
                    pushWidget()
                }
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> {
            val resolved = mediaItems.map { item ->
                val id = item.mediaId.toLongOrNull()
                if (id != null) item.buildUpon()
                    .setUri(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id))
                    .build()
                else item
            }.toMutableList()
            return Futures.immediateFuture(resolved)
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        val s = Store.settings
        // Cadena de audio con el amplificador (+10/+20/+30 dB) y su limitador.
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(arrayOf<AudioProcessor>(GainProcessor()))
                .build()
        }
        AudioFx.apply()
        player = ExoPlayer.Builder(this, renderers)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.skipSilenceEnabled = s.skipSilence
        player.setPlaybackSpeed(s.speed)
        player.addListener(listener)

        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(open)
            .setCallback(callback)
            .setBitmapLoader(MuseBitmapLoader(this))
            .build()

        val provider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(CHANNEL)
            .setChannelName(R.string.channel_name)
            .build()
        provider.setSmallIcon(R.drawable.ic_notif)
        setMediaNotificationProvider(provider)

        updateLayout()
        AudioFx.attach(player.audioSessionId)
        handler.post(tick)
        restoreAsync()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        // intent == null: el sistema recreó el servicio tras matarlo. Si sonaba música, se retoma sola.
        if (intent == null) {
            val was = try { getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("playing", false) } catch (_: Throwable) { false }
            if (was) {
                if (player.mediaItemCount > 0) { player.prepare(); player.play() } else autoResume = true
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        saveSnap(false)
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        BatteryStats.onPlayStop(this)
        saveSnap(true)
        session?.run {
            player.release()
            release()
        }
        session = null
        AudioFx.release()
        instance = null
        super.onDestroy()
    }

    /** Reproduce; si la cola aún se está restaurando, espera a que termine. */
    fun playWhenReady() {
        if (player.mediaItemCount > 0) {
            player.prepare()
            player.play()
        } else playAfterRestore = true
    }

    private fun onTick() {
        val now = System.currentTimeMillis()
        if (player.isPlaying) {
            tickWidget()
            if (!counted && player.currentPosition > 15_000) {
                counted = true
                player.currentMediaItem?.mediaId?.toLongOrNull()?.let { Store.incPlay(it) }
            }
            if (now - lastSave > 10_000) saveSnap(false)
        }
        xfadeOutTick()
        val end = sleepEnd.value
        if (end > 0) {
            val left = end - now
            if (left <= 0) {
                player.pause()
                player.volume = 1f
                sleepEnd.value = 0L
            } else if (left < 15_000) {
                player.volume = (left / 15_000f).coerceIn(0f, 1f)
            }
        }
    }

    private fun pushWidget() {
        val dur = player.duration
        MuseWidget.push(
            this, player.currentMediaItem?.mediaId?.toLongOrNull(), player.isPlaying,
            player.shuffleModeEnabled, player.repeatMode, player.currentPosition, if (dur > 0) dur else 0L
        )
    }

    /** Pone la lista en la cola. En aleatorio, el orden se calcula con [SmartShuffle]. */
    private fun playList(ids: LongArray, start: Int, shuffle: Boolean): Boolean {
        if (ids.isEmpty()) return false
        Library.ensureLoaded(this)
        val songs = ids.asList().mapNotNull { Library.byId[it] }
        if (songs.isEmpty()) return false
        val startId = ids.getOrNull(start.coerceIn(0, ids.size - 1))
        val idx = songs.indexOfFirst { it.id == startId }.coerceAtLeast(0)
        player.setMediaItems(songs.map { it.toMediaItem() }, idx, 0L)
        player.shuffleModeEnabled = shuffle
        if (shuffle) applySmartOrder()
        prevIndex = idx
        player.prepare()
        player.play()
        return true
    }

    /**
     * Orden aleatorio que evita repetir lo escuchado hace poco: la canción actual va primero y el
     * resto sale ponderado por cuánto tiempo hace que no suena (ver [SmartShuffle]).
     */
    private fun applySmartOrder() {
        val n = player.mediaItemCount
        if (n < 2) return
        try {
            val ids = LongArray(n) { player.getMediaItemAt(it).mediaId.toLongOrNull() ?: -1L }
            val artists = Array(n) { Library.byId[ids[it]]?.artist ?: "" }
            val perm = SmartShuffle.order(ids, artists, player.currentMediaItemIndex, Store.lastPlayed)
            player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(perm, System.nanoTime()))
        } catch (_: Throwable) {}
    }

    /** Entrada suave (0,4 s) al reanudar, para que no suene de golpe. */
    private val fade = object : Runnable {
        override fun run() {
            fadeStep++
            player.volume = (fadeStep / 8f).coerceAtMost(1f)
            if (fadeStep < 8) handler.postDelayed(this, 50)
        }
    }

    private fun fadeIn() {
        handler.removeCallbacks(fade)
        val end = sleepEnd.value
        if (end > 0 && end - System.currentTimeMillis() < 15_000) return
        fadeStep = 0
        player.volume = 0f
        handler.post(fade)
    }

    /** Avanza la barra de progreso del widget cada segundo (solo con la pantalla encendida). */
    private fun tickWidget() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!pm.isInteractive) return
        val dur = player.duration
        MuseWidget.tick(this, player.currentPosition, if (dur > 0) dur else 0L)
    }

    private fun updateLayout() {
        val id = player.currentMediaItem?.mediaId?.toLongOrNull()
        val fav = id != null && Store.favorites.contains(id)
        val rep = player.repeatMode
        // Android muestra solo dos botones extra junto a anterior/play/siguiente: favorita y repetir.
        // El aleatorio sigue en la app y en el widget.
        val b1 = CommandButton.Builder()
            .setDisplayName("Favorita")
            .setIconResId(if (fav) R.drawable.ic_n_fav_on else R.drawable.ic_n_fav)
            .setSessionCommand(SessionCommand(CMD_FAV, Bundle.EMPTY))
            .build()
        val b2 = CommandButton.Builder()
            .setDisplayName(when (rep) { Player.REPEAT_MODE_ONE -> "Repetir una"; Player.REPEAT_MODE_ALL -> "Repetir lista"; else -> "Repetir" })
            .setIconResId(when (rep) {
                Player.REPEAT_MODE_ONE -> R.drawable.ic_n_repeat_one
                Player.REPEAT_MODE_ALL -> R.drawable.ic_n_repeat_on
                else -> R.drawable.ic_n_repeat
            })
            .setSessionCommand(SessionCommand(CMD_REPEAT, Bundle.EMPTY))
            .build()
        session?.setCustomLayout(ImmutableList.of(b1, b2))
    }

    private fun saveSnap(withIds: Boolean) {
        val n = player.mediaItemCount
        if (n == 0) return
        lastSave = System.currentTimeMillis()
        var ids: List<Long>? = null
        if (withIds) {
            val l = ArrayList<Long>(n)
            for (i in 0 until n) player.getMediaItemAt(i).mediaId.toLongOrNull()?.let { l.add(it) }
            ids = l
        }
        Store.saveSnap(ids, player.currentMediaItemIndex, player.currentPosition, player.shuffleModeEnabled, player.repeatMode)
    }

    private fun restoreAsync() {
        Thread {
            try {
                if (!Library.hasPermission(this)) return@Thread
                Library.ensureLoaded(this)
                val snap = Store.loadSnap() ?: return@Thread
                val songs = snap.ids.mapNotNull { Library.byId[it] }
                if (songs.isEmpty()) return@Thread
                val curId = snap.ids.getOrNull(snap.index)
                val idx = songs.indexOfFirst { it.id == curId }.coerceAtLeast(0)
                val items = songs.map { it.toMediaItem() }
                handler.post {
                    if (player.mediaItemCount == 0) {
                        player.setMediaItems(items, idx, snap.pos)
                        player.shuffleModeEnabled = snap.shuffle
                        if (snap.shuffle) applySmartOrder()
                        player.repeatMode = snap.repeat
                        player.prepare()
                        if (playAfterRestore || autoResume) { playAfterRestore = false; autoResume = false; player.play() }
                    }
                }
            } catch (_: Throwable) {}
        }.start()
    }
}
