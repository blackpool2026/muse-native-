package com.blackpool2026.muse.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.tanh

/**
 * Amplificador por software dentro de la cadena de audio de ExoPlayer.
 *
 * Multiplica el audio por la ganancia pedida (hasta +30 dB) y lo pasa por un limitador:
 * baja la ganancia justo lo necesario cuando un pico se acerca al máximo y, como red de
 * seguridad, un recorte suave evita el chasquido del recorte duro. Así el volumen sube de
 * verdad en cualquier teléfono, sin depender de efectos del fabricante.
 */
@UnstableApi
class GainProcessor : BaseAudioProcessor() {

    private var channels = 2
    private var attack = 0.05f
    private var release = 0.0002f
    /** Reducción de ganancia actual del limitador: 1 = sin reducir. */
    private var env = 1f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        // Solo PCM de 16 bits (lo normal en ExoPlayer); otro formato pasa sin tocar.
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
        channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val sr = inputAudioFormat.sampleRate.coerceAtLeast(8000).toFloat()
        attack = 1f - exp(-1f / (0.0006f * sr))
        release = 1f - exp(-1f / (0.180f * sr))
        env = 1f
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        val g = AudioFx.gainLinear
        if (g <= 1.0001f && env >= 0.9999f) {
            out.put(inputBuffer)
            out.flip()
            return
        }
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
            peak = peak / 32768f * g
            val target = if (peak > LIMIT) LIMIT / peak else 1f
            env += (target - env) * (if (target < env) attack else release)
            val gg = g * env
            for (c in 0 until ch) {
                var x = inputBuffer.getShort(i + 2 * c) / 32768f * gg
                if (x > SOFT) x = SOFT + (1f - SOFT) * tanh((x - SOFT) / (1f - SOFT))
                else if (x < -SOFT) x = -SOFT - (1f - SOFT) * tanh((-x - SOFT) / (1f - SOFT))
                out.putShort((x * 32767f).roundToInt().coerceIn(-32768, 32767).toShort())
            }
            i += frame
        }
        // Resto incompleto (no debería pasar): se copia tal cual.
        while (i < end) { out.put(inputBuffer.get(i)); i++ }
        inputBuffer.position(end)
        out.flip()
    }

    private companion object {
        const val LIMIT = 0.90f
        const val SOFT = 0.90f
    }
}
