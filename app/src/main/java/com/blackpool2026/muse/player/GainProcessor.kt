package com.blackpool2026.muse.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.tanh

/**
 * Amplificador por software con compresor + limitador.
 *
 * Cada nivel (+10, +20, +30 dB) usa una curva distinta: más ganancia, umbral más bajo y
 * compresión más fuerte. Así las partes suaves suben mucho y la señal se "densifica", de modo
 * que cada escalón se oye claramente más fuerte que el anterior (antes se saturaban en el tope).
 */
@UnstableApi
class GainProcessor : BaseAudioProcessor() {

    private var channels = 2
    private var envA = 0.01f
    private var envR = 0.0001f
    private var limA = 0.1f
    private var limR = 0.001f
    private var env = 0f
    private var lim = 1f

    // Parámetros de la curva actual
    private var lastDb = -1f
    private var thr = 0.1f
    private var gMax = 1f
    private var k = 0f
    private var knee = 0.9f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
        channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val sr = inputAudioFormat.sampleRate.coerceAtLeast(8000).toFloat()
        envA = 1f - exp(-1f / (0.006f * sr))
        envR = 1f - exp(-1f / (0.160f * sr))
        limA = 1f - exp(-1f / (0.0003f * sr))
        limR = 1f - exp(-1f / (0.040f * sr))
        env = 0f; lim = 1f; lastDb = -1f
        return inputAudioFormat
    }

    private fun updateCurve(db: Float) {
        lastDb = db
        val p = (db / 30f).coerceIn(0f, 1f)
        var i = 0
        while (i < NODES.size - 2 && p > NODES[i + 1][0]) i++
        val a = NODES[i]; val b = NODES[i + 1]
        val f = ((p - a[0]) / (b[0] - a[0])).coerceIn(0f, 1f)
        fun mix(j: Int) = a[j] + (b[j] - a[j]) * f
        val gref = mix(1); val t = mix(2); val r = mix(3); knee = mix(4)
        k = 1f - 1f / r
        val g = (gref + (-10f - t) * k).coerceAtMost(36f)
        thr = 10f.pow(t / 20f)
        gMax = 10f.pow(g / 20f)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        val db = AudioFx.boostDb
        val ng = AudioFx.normLinear
        if (db <= 0.05f && lim >= 0.9999f && ng > 0.999f && ng < 1.001f) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        if (db != lastDb) updateCurve(db)
        inputBuffer.order(ByteOrder.nativeOrder())
        val ch = channels
        val frame = 2 * ch
        var i = inputBuffer.position()
        val end = inputBuffer.limit()
        while (i + frame <= end) {
            var peak = 0f
            for (c in 0 until ch) {
                val v = abs(inputBuffer.getShort(i + 2 * c).toInt()).toFloat()
                if (v > peak) peak = v
            }
            peak /= 32768f
            env += (peak - env) * (if (peak > env) envA else envR)
            var g = if (env <= thr) gMax else gMax * (env / thr).pow(-k)
            // Puerta suave: no amplifica el ruido de fondo por debajo de -60 dBFS
            if (env < GATE) { val q = env / GATE; g = g * q + (1f - q) }
            val m = peak * g * ng
            val tgt = if (m > CEIL) CEIL / m else 1f
            lim += (tgt - lim) * (if (tgt < lim) limA else limR)
            val gg = g * lim * ng
            for (c in 0 until ch) {
                var x = inputBuffer.getShort(i + 2 * c) / 32768f * gg
                if (x > knee) x = knee + (1f - knee) * tanh((x - knee) / (1f - knee))
                else if (x < -knee) x = -knee - (1f - knee) * tanh((-x - knee) / (1f - knee))
                out.putShort((x * 32767f).roundToInt().coerceIn(-32768, 32767).toShort())
            }
            i += frame
        }
        while (i < end) { out.put(inputBuffer.get(i)); i++ }
        inputBuffer.position(end)
        out.flip()
    }

    private companion object {
        const val CEIL = 0.95f
        const val GATE = 0.001f
        // p, ganancia de referencia a -10 dBFS, umbral dB, razón, rodilla del recorte suave
        val NODES = arrayOf(
            floatArrayOf(0f, 0f, -20f, 1f, 0.90f),
            floatArrayOf(1f / 3f, 2f, -22f, 1.8f, 0.90f),
            floatArrayOf(2f / 3f, 6f, -27f, 2.6f, 0.80f),
            floatArrayOf(1f, 18f, -38f, 8f, 0.50f)
        )
    }
}
