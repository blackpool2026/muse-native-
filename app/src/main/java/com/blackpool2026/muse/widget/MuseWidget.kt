package com.blackpool2026.muse.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.blackpool2026.muse.MainActivity
import com.blackpool2026.muse.R
import com.blackpool2026.muse.data.Covers
import com.blackpool2026.muse.data.Library
import com.blackpool2026.muse.data.Store
import com.blackpool2026.muse.player.PlaybackService
import com.blackpool2026.muse.ui.resolveTheme
import java.util.concurrent.Executors

/**
 * Widget de escritorio: la portada de fondo (oscurecida), título, artista, barra de progreso con
 * tiempos y los botones aleatorio, anterior, play/pausa, siguiente y repetir; corazón para favorita.
 */
class MuseWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val p = prefs(context)
        val id = p.getLong("id", -1L)
        push(
            context, if (id >= 0) id else null, false,
            p.getBoolean("shuffle", false), p.getInt("repeat", 0), p.getLong("pos", 0L), p.getLong("dur", 0L)
        )
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val a = intent.action ?: return
        when (a) {
            ACT_FAV -> {
                val id = prefs(context).getLong("id", -1L)
                if (id >= 0) { Store.toggleFav(id); refresh(context) }
            }
            ACT_PREV, ACT_TOGGLE, ACT_NEXT, ACT_SHUFFLE, ACT_REPEAT -> handle(context, a)
        }
    }

    /** Ejecuta la acción sobre el reproductor (el real o un MediaController). */
    private fun act(c: Player, action: String) {
        when (action) {
            ACT_PREV -> if (c.currentPosition > 3000) c.seekTo(0) else c.seekToPreviousMediaItem()
            ACT_NEXT -> c.seekToNextMediaItem()
            ACT_SHUFFLE -> c.shuffleModeEnabled = !c.shuffleModeEnabled
            ACT_REPEAT -> c.repeatMode = when (c.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
            else -> {
                if (c.mediaItemCount == 0) PlaybackService.instance?.playWhenReady()
                else if (c.playWhenReady) c.pause()
                else { c.prepare(); c.play() }
            }
        }
    }

    private fun handle(ctx: Context, action: String) {
        // Con el servicio ya vivo se usa su reproductor directamente: inmediato y sin enlazarse.
        val svc = PlaybackService.instance
        if (svc != null) {
            try { act(svc.player, action) } catch (_: Throwable) {}
            return
        }
        // Servicio apagado: hay que despertarlo. Un receptor NO puede enlazarse a un servicio con su
        // propio contexto (lanza excepción), por eso se usa el contexto de la aplicación.
        val app = ctx.applicationContext
        val pending = goAsync()
        try {
            val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
            val f = MediaController.Builder(app, token).buildAsync()
            f.addListener({
                try {
                    val c = f.get()
                    act(c, action)
                    Handler(Looper.getMainLooper()).postDelayed({
                        try { c.release() } catch (_: Throwable) {}
                        pending.finish()
                    }, 2500)
                } catch (_: Throwable) { pending.finish() }
            }, ContextCompat.getMainExecutor(app))
        } catch (_: Throwable) { pending.finish() }
    }

    companion object {
        const val ACT_PREV = "com.blackpool2026.muse.W_PREV"
        const val ACT_TOGGLE = "com.blackpool2026.muse.W_TOGGLE"
        const val ACT_NEXT = "com.blackpool2026.muse.W_NEXT"
        const val ACT_SHUFFLE = "com.blackpool2026.muse.W_SHUFFLE"
        const val ACT_REPEAT = "com.blackpool2026.muse.W_REPEAT"
        const val ACT_FAV = "com.blackpool2026.muse.W_FAV"

        private val exec = Executors.newSingleThreadExecutor()
        @Volatile private var cachedId: Long = -2
        @Volatile private var cachedBg: Bitmap? = null
        @Volatile private var idsCache: IntArray = IntArray(0)
        @Volatile private var idsAt = 0L

        private fun prefs(ctx: Context) = ctx.getSharedPreferences("widget", Context.MODE_PRIVATE)

        /** Estado completo del widget (cambio de canción, pausa, aleatorio, repetir...). */
        fun push(
            ctx: Context, id: Long?, playing: Boolean,
            shuffle: Boolean = false, repeat: Int = 0, pos: Long = 0L, dur: Long = 0L
        ) {
            val app = ctx.applicationContext
            exec.execute {
                try {
                    val song = if (id != null) {
                        Library.ensureLoaded(app)
                        Library.byId[id]
                    } else null
                    prefs(app).edit()
                        .putLong("id", id ?: -1L)
                        .putString("title", song?.title ?: "Muse")
                        .putString("artist", song?.artist ?: "Toca para abrir")
                        .putBoolean("playing", playing)
                        .putBoolean("shuffle", shuffle)
                        .putInt("repeat", repeat)
                        .putLong("pos", pos)
                        .putLong("dur", dur)
                        .apply()
                    val key = id ?: -1L
                    if (cachedId != key || cachedBg == null) {
                        val cover = song?.let { Covers.get(app, it, 512) }
                            ?: Covers.placeholder(song?.title ?: "muse", 512)
                        cachedBg = background(app, cover)
                        cachedId = key
                    }
                    refresh(app)
                } catch (_: Throwable) {}
            }
        }

        /** Portada a pantalla completa, oscurecida (más por la izquierda, donde va el texto) y con esquinas redondeadas. */
        private fun background(ctx: Context, cover: Bitmap): Bitmap {
            val w = 720
            val h = 330
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            val radius = 52f
            val clip = Path().apply { addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), radius, radius, Path.Direction.CW) }
            c.save()
            c.clipPath(clip)
            // Recorte central de la portada para llenar todo el fondo.
            val scale = w.toFloat() / cover.width
            val srcH = (h / scale).toInt().coerceIn(1, cover.height)
            val srcY = ((cover.height - srcH) / 2).coerceAtLeast(0)
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            c.drawBitmap(cover, android.graphics.Rect(0, srcY, cover.width, srcY + srcH), RectF(0f, 0f, w.toFloat(), h.toFloat()), p)
            // Oscurecer: más fuerte a la izquierda y abajo para que se lean texto y botones.
            val horiz = Paint().apply {
                shader = LinearGradient(0f, 0f, w.toFloat(), 0f, Color.argb(235, 0, 0, 0), Color.argb(110, 0, 0, 0), Shader.TileMode.CLAMP)
            }
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), horiz)
            val vert = Paint().apply {
                shader = LinearGradient(0f, 0f, 0f, h.toFloat(), Color.argb(0, 0, 0, 0), Color.argb(120, 0, 0, 0), Shader.TileMode.CLAMP)
            }
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), vert)
            c.restore()
            return out
        }

        private fun pi(ctx: Context, action: String, code: Int): PendingIntent {
            val i = Intent(ctx, MuseWidget::class.java).setAction(action)
            return PendingIntent.getBroadcast(ctx, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        private fun fmt(ms: Long): String {
            val s = (ms / 1000).coerceAtLeast(0)
            return "%02d:%02d".format(s / 60, s % 60)
        }

        private fun widgetIds(ctx: Context, force: Boolean = false): IntArray {
            val now = System.currentTimeMillis()
            if (force || now - idsAt > 20_000) {
                idsCache = AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, MuseWidget::class.java))
                idsAt = now
            }
            return idsCache
        }

        /** Solo la barra y los tiempos: se llama cada segundo mientras suena. */
        fun tick(ctx: Context, pos: Long, dur: Long) {
            try {
                val app = ctx.applicationContext
                val ids = widgetIds(app)
                if (ids.isEmpty()) return
                val rv = RemoteViews(app.packageName, R.layout.widget_muse)
                rv.setProgressBar(R.id.w_prog, 1000, if (dur > 0) ((pos * 1000) / dur).toInt().coerceIn(0, 1000) else 0, false)
                rv.setTextViewText(R.id.w_pos, fmt(pos))
                rv.setTextViewText(R.id.w_dur, fmt(dur))
                AppWidgetManager.getInstance(app).partiallyUpdateAppWidget(ids, rv)
            } catch (_: Throwable) {}
        }

        fun refresh(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = widgetIds(ctx, true)
            if (ids.isEmpty()) return
            val p = prefs(ctx)
            val t = resolveTheme(Store.settings)
            val accent = t.accent.toArgb() or (0xFF shl 24)
            val white = Color.WHITE
            val playing = p.getBoolean("playing", false)
            val shuffle = p.getBoolean("shuffle", false)
            val repeat = p.getInt("repeat", 0)
            val id = p.getLong("id", -1L)
            val fav = id >= 0 && Store.favorites.contains(id)
            val pos = p.getLong("pos", 0L)
            val dur = p.getLong("dur", 0L)

            val rv = RemoteViews(ctx.packageName, R.layout.widget_muse)
            cachedBg?.let { rv.setImageViewBitmap(R.id.w_bg, it) }
            rv.setTextViewText(R.id.w_title, p.getString("title", "Muse"))
            rv.setTextViewText(R.id.w_artist, p.getString("artist", ""))
            rv.setTextViewText(R.id.w_pos, fmt(pos))
            rv.setTextViewText(R.id.w_dur, fmt(dur))
            rv.setProgressBar(R.id.w_prog, 1000, if (dur > 0) ((pos * 1000) / dur).toInt().coerceIn(0, 1000) else 0, false)

            rv.setInt(R.id.w_prev, "setColorFilter", white)
            rv.setInt(R.id.w_next, "setColorFilter", white)
            rv.setInt(R.id.w_play, "setColorFilter", white)
            rv.setImageViewResource(R.id.w_play, if (playing) R.drawable.ic_muse_pause else R.drawable.ic_muse_play)

            rv.setImageViewResource(R.id.w_shuffle, if (shuffle) R.drawable.ic_n_shuffle_on else R.drawable.ic_n_shuffle)
            rv.setInt(R.id.w_shuffle, "setColorFilter", if (shuffle) accent else white)
            rv.setImageViewResource(
                R.id.w_repeat,
                when (repeat) {
                    Player.REPEAT_MODE_ONE -> R.drawable.ic_n_repeat_one
                    Player.REPEAT_MODE_ALL -> R.drawable.ic_n_repeat_on
                    else -> R.drawable.ic_n_repeat
                }
            )
            rv.setInt(R.id.w_repeat, "setColorFilter", if (repeat != Player.REPEAT_MODE_OFF) accent else white)
            rv.setImageViewResource(R.id.w_fav, if (fav) R.drawable.ic_n_fav_on else R.drawable.ic_n_fav)
            rv.setInt(R.id.w_fav, "setColorFilter", if (fav) accent else white)

            rv.setOnClickPendingIntent(R.id.w_prev, pi(ctx, ACT_PREV, 1))
            rv.setOnClickPendingIntent(R.id.w_play, pi(ctx, ACT_TOGGLE, 2))
            rv.setOnClickPendingIntent(R.id.w_next, pi(ctx, ACT_NEXT, 3))
            rv.setOnClickPendingIntent(R.id.w_shuffle, pi(ctx, ACT_SHUFFLE, 5))
            rv.setOnClickPendingIntent(R.id.w_repeat, pi(ctx, ACT_REPEAT, 6))
            rv.setOnClickPendingIntent(R.id.w_fav, pi(ctx, ACT_FAV, 7))
            val open = PendingIntent.getActivity(
                ctx, 4, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            rv.setOnClickPendingIntent(R.id.w_bg, open)
            rv.setOnClickPendingIntent(R.id.w_title, open)
            rv.setOnClickPendingIntent(R.id.w_artist, open)
            rv.setOnClickPendingIntent(R.id.w_app, open)
            mgr.updateAppWidget(ids, rv)
        }
    }
}
