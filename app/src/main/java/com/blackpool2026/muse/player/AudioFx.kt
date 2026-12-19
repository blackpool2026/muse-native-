package com.blackpool2026.muse.player

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import com.blackpool2026.muse.data.Store

/** Ecualizador y amplificación; se enlaza al id de sesión de audio del reproductor. */
object AudioFx {
    private var eq: Equalizer? = null
    private var loud: LoudnessEnhancer? = null
    private var bassFx: BassBoost? = null
    private var virt: Virtualizer? = null
    private var session = 0

    /** Ganancia lineal que aplica [GainProcessor] (1 = sin cambios). Se lee en el hilo de audio. */
    @Volatile var gainLinear: Float = 1f

    /** Amplificación pedida en dB (0..30). La usa el compresor de [GainProcessor]. */
    @Volatile var boostDb: Float = 0f

    /** Ganancia lineal de la normalización de volumen de la canción actual (1 = sin cambios). */
    @Volatile var normLinear: Float = 1f

    fun setNorm(db: Float) { normLinear = Math.pow(10.0, db / 20.0).toFloat() }

    /** Cada punto del control de amplificación (0..100) suma 0,30 dB: el máximo son +30 dB. */
    const val GAIN_PER_STEP_MB = 30

    @Volatile var bandFreqsHz: List<Int> = emptyList(); private set
    @Volatile var minLevel = -1500; private set
    @Volatile var maxLevel = 1500; private set
    @Volatile var presets: List<String> = emptyList(); private set

    fun attach(sessionId: Int) {
        if (sessionId == 0) return
        if (sessionId == session && eq != null) return
        release()
        session = sessionId
        try {
            val e = Equalizer(0, sessionId)
            eq = e
            val n = e.numberOfBands.toInt()
            bandFreqsHz = (0 until n).map { e.getCenterFreq(it.toShort()) / 1000 }
            val r = e.bandLevelRange
            minLevel = r[0].toInt(); maxLevel = r[1].toInt()
            presets = (0 until e.numberOfPresets.toInt()).map { e.getPresetName(it.toShort()) }
        } catch (_: Throwable) { eq = null }
        // La amplificación la hace GainProcessor (con limitador); el efecto del sistema queda apagado
        // para no sumar dos ganancias. Se crea solo como ayuda en teléfonos donde el procesador no actúe.
        try { loud = LoudnessEnhancer(sessionId) } catch (_: Throwable) { loud = null }
        try { bassFx = BassBoost(0, sessionId) } catch (_: Throwable) { bassFx = null }
        try { virt = Virtualizer(0, sessionId) } catch (_: Throwable) { virt = null }
        apply()
    }

    fun apply() {
        val s = Store.settings
        try {
            eq?.let { e ->
                e.setEnabled(s.eqEnabled)
                for (i in 0 until e.numberOfBands.toInt()) {
                    val lvl = (s.eqLevels.getOrNull(i) ?: 0).coerceIn(minLevel, maxLevel)
                    e.setBandLevel(i.toShort(), lvl.toShort())
                }
            }
        } catch (_: Throwable) {}
        val steps = s.boost.coerceIn(0, 100)
        val db = steps * GAIN_PER_STEP_MB / 100f
        gainLinear = Math.pow(10.0, db / 20.0).toFloat()
        boostDb = db
        try {
            loud?.let { l ->
                l.setTargetGain(0)
                l.setEnabled(false)
            }
        } catch (_: Throwable) {}
        try {
            bassFx?.let { b ->
                if (b.getStrengthSupported()) b.setStrength((s.bass.coerceIn(0, 100) * 10).toShort())
                b.setEnabled(s.bass > 0)
            }
        } catch (_: Throwable) {}
        try {
            virt?.let { v ->
                if (v.getStrengthSupported()) v.setStrength((s.surround.coerceIn(0, 100) * 10).toShort())
                v.setEnabled(s.surround > 0)
            }
        } catch (_: Throwable) {}
    }

    /** Aplica un preajuste del sistema y devuelve los niveles resultantes. */
    fun usePreset(index: Int): List<Int> {
        val e = eq ?: return emptyList()
        return try {
            e.usePreset(index.toShort())
            (0 until e.numberOfBands.toInt()).map { e.getBandLevel(it.toShort()).toInt() }
        } catch (_: Throwable) { emptyList() }
    }

    fun release() {
        try { eq?.release() } catch (_: Throwable) {}
        try { loud?.release() } catch (_: Throwable) {}
        try { bassFx?.release() } catch (_: Throwable) {}
        try { virt?.release() } catch (_: Throwable) {}
        eq = null; loud = null; bassFx = null; virt = null; session = 0
    }
}
