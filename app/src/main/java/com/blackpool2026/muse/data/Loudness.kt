package com.blackpool2026.muse.data

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import org.json.JSONObject
import java.io.File
import java.nio.ByteOrder
import kotlin.math.log10

/**
 * Normalización de volumen: mide en segundo plano qué tan fuerte suena cada canción (nivel RMS en dBFS,
 * sobre unos 30 s del centro) y guarda el resultado (ruta|tamaño → dB; 1000 = no se pudo medir).
 * No modifica los archivos. La ganancia que se aplica al reproducir sale de [gainDb].
 */
object Loudness {
    private const val FAILED = 1000.0
    @Volatile private var map: Map<String, Double> = emptyMap()
    @Volatile private var loaded = false
    @Volatile private var running = false
    /** Progreso del análisis: canciones medidas y total (para mostrarlo en Ajustes). */
    @Volatile var done = 0; private set
    @Volatile var total = 0; private set

    private fun key(s: Song) = "${s.path}|${s.size}"
    val targets = doubleArrayOf(-20.0, -17.0, -14.0)
    val targetNames = listOf("Suave", "Estándar", "Fuerte")

    @Synchronized fun ensureLoaded(ctx: Context) {
        if (loaded) return
        loaded = true
        try {
            val f = File(ctx.filesDir, "loudness.json")
            if (f.exists()) {
                val o = JSONObject(f.readText())
                val m = HashMap<String, Double>()
                for (k in o.keys()) m[k] = o.optDouble(k, FAILED)
                map = m
            }
        } catch (_: Throwable) {}
    }

    /** Ganancia en dB para esa canción con el objetivo elegido (0 si no hay medida). */
    fun gainDb(s: Song?, target: Int): Float {
        if (s == null) return 0f
        val v = map[key(s)] ?: return 0f
        if (v >= 999.0) return 0f
        return (targets[target.coerceIn(0, 2)] - v).coerceIn(-12.0, 6.0).toFloat()
    }

    fun has(s: Song) = map.containsKey(key(s))

    private fun save(ctx: Context, m: Map<String, Double>) {
        try {
            val o = JSONObject()
            for ((k, v) in m) o.put(k, v)
            File(ctx.filesDir, "loudness.json").writeText(o.toString())
        } catch (_: Throwable) {}
    }

    @Synchronized private fun put(s: Song, v: Double) {
        val m = HashMap(map); m[key(s)] = v; map = m
    }

    /** Mide una canción ahora (bloqueante). Úsalo para la que está sonando. */
    fun measureNow(ctx: Context, s: Song) {
        ensureLoaded(ctx)
        if (has(s)) return
        put(s, measure(s))
        save(ctx, map)
    }

    fun reset(ctx: Context) {
        map = emptyMap(); done = 0
        try { File(ctx.filesDir, "loudness.json").delete() } catch (_: Throwable) {}
    }

    /** Arranca (o continúa) el análisis de toda la biblioteca en un hilo de baja prioridad. */
    @Synchronized fun start(ctx: Context, enabled: () -> Boolean, onProgress: () -> Unit) {
        ensureLoaded(ctx)
        if (running) return
        running = true
        val app = ctx.applicationContext
        Thread {
            try {
                val songs = Library.all
                total = songs.size
                done = songs.count { has(it) }
                onProgress()
                var n = 0
                for (s in songs) {
                    if (!enabled()) break
                    if (has(s)) continue
                    put(s, measure(s))
                    done++; n++
                    if (n % 15 == 0) { save(app, map); onProgress() }
                    try { Thread.sleep(250) } catch (_: InterruptedException) { break }
                }
                save(app, map)
                onProgress()
            } catch (_: Throwable) {
            } finally { running = false }
        }.apply { priority = Thread.MIN_PRIORITY; isDaemon = true; name = "muse-loudness" }.start()
    }

    /** Nivel RMS en dBFS de ~30 s del centro de la canción; [FAILED] si no se pudo decodificar. */
    private fun measure(s: Song): Double {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(s.path)
            var idx = -1
            var fmt: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) { idx = i; fmt = f; break }
            }
            if (idx < 0 || fmt == null) return FAILED
            ex.selectTrack(idx)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return FAILED
            val durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else s.durationMs * 1000L
            if (durUs > 60_000_000L) ex.seekTo(durUs / 5, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            val c = MediaCodec.createDecoderByType(mime)
            codec = c
            c.configure(fmt, null, null, 0)
            c.start()
            val info = MediaCodec.BufferInfo()
            var sum = 0.0
            var count = 0L
            var inDone = false
            var outDone = false
            var sampleRate = 44100
            var channels = 2
            var float = false
            val limitUs = 30_000_000L
            var decodedUs = 0L
            var guard = 0
            while (!outDone && guard < 20000) {
                guard++
                if (!inDone) {
                    val ib = c.dequeueInputBuffer(5000)
                    if (ib >= 0) {
                        val buf = c.getInputBuffer(ib)
                        val n = if (buf != null) ex.readSampleData(buf, 0) else -1
                        if (n < 0 || decodedUs >= limitUs) {
                            c.queueInputBuffer(ib, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inDone = true
                        } else {
                            c.queueInputBuffer(ib, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val ob = c.dequeueOutputBuffer(info, 5000)
                if (ob == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val of = c.outputFormat
                    if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sampleRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    float = of.containsKey(MediaFormat.KEY_PCM_ENCODING) && of.getInteger(MediaFormat.KEY_PCM_ENCODING) == 4
                } else if (ob >= 0) {
                    val out = c.getOutputBuffer(ob)
                    if (out != null && info.size > 0) {
                        out.position(info.offset)
                        out.limit(info.offset + info.size)
                        out.order(ByteOrder.nativeOrder())
                        if (float) {
                            val fb = out.asFloatBuffer()
                            while (fb.hasRemaining()) { val v = fb.get().toDouble(); sum += v * v; count++ }
                        } else {
                            val sb = out.asShortBuffer()
                            while (sb.hasRemaining()) { val v = sb.get() / 32768.0; sum += v * v; count++ }
                        }
                        decodedUs += (info.size / (if (float) 4 else 2) / channels.coerceAtLeast(1)) * 1_000_000L / sampleRate.coerceAtLeast(1)
                    }
                    c.releaseOutputBuffer(ob, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
                }
            }
            if (count < 4000) return FAILED
            val db = 10.0 * log10(sum / count + 1e-12)
            return if (db < -60.0) FAILED else db
        } catch (_: Throwable) {
            return FAILED
        } finally {
            try { codec?.stop() } catch (_: Throwable) {}
            try { codec?.release() } catch (_: Throwable) {}
            try { ex.release() } catch (_: Throwable) {}
        }
    }
}
