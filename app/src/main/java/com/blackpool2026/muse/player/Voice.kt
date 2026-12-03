package com.blackpool2026.muse.player

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.text.Normalizer
import java.util.Locale

/**
 * Control por voz. Reconoce frases cortas en español ("siguiente", "pausa", "pon Bad Bunny"...).
 * [exec] recibe la acción y, si hace falta, un texto de búsqueda; devuelve el mensaje a mostrar
 * o null si no entendió nada.
 */
class Voice(
    private val ctx: Context,
    private val onListening: (Boolean) -> Unit,
    private val exec: (String, String) -> String?,
    private val say: (String) -> Unit
) {
    private val h = Handler(Looper.getMainLooper())
    private var rec: SpeechRecognizer? = null
    private var continuous = false
    private var running = false
    private var fails = 0

    fun isContinuous(): Boolean = continuous

    fun available(): Boolean = SpeechRecognizer.isRecognitionAvailable(ctx)

    /** Escucha una sola orden. */
    fun listenOnce() {
        continuous = false
        begin()
    }

    /** Escucha órdenes una tras otra (solo mientras la app está en pantalla). */
    fun startContinuous() {
        continuous = true
        fails = 0
        begin()
    }

    fun stop() {
        continuous = false
        h.removeCallbacksAndMessages(null)
        try { rec?.cancel() } catch (_: Throwable) {}
        try { rec?.destroy() } catch (_: Throwable) {}
        rec = null
        running = false
        onListening(false)
    }

    private fun begin() {
        h.removeCallbacksAndMessages(null)
        if (!available()) { say("Tu teléfono no tiene reconocimiento de voz"); continuous = false; return }
        if (running) return
        try {
            if (rec == null) {
                rec = SpeechRecognizer.createSpeechRecognizer(ctx).also { it.setRecognitionListener(listener) }
            }
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 4)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
            running = true
            onListening(true)
            rec?.startListening(i)
        } catch (_: Throwable) {
            running = false
            onListening(false)
        }
    }

    private fun again(delayMs: Long) {
        running = false
        onListening(false)
        if (continuous) h.postDelayed({ begin() }, delayMs)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onError(error: Int) {
            when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> { say("Falta el permiso del micrófono"); continuous = false; again(0) }
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> { fails = 0; again(400) }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> { try { rec?.cancel() } catch (_: Throwable) {}; again(2500) }
                else -> {
                    fails++
                    if (fails > 6) { say("El reconocimiento de voz no responde"); continuous = false }
                    again(2000L * fails.coerceAtMost(5))
                }
            }
        }

        override fun onResults(results: Bundle?) {
            running = false
            onListening(false)
            fails = 0
            val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: arrayListOf()
            var msg: String? = null
            for (r in list) {
                val (a, q) = parse(r)
                if (a.isNotEmpty()) { msg = exec(a, q); if (msg != null) break }
            }
            if (msg != null) say(msg)
            else if (!continuous) say("No te entendí. Prueba: siguiente, anterior, pausa, reproducir")
            if (continuous) h.postDelayed({ begin() }, 600)
        }
    }

    companion object {
        private val FILLER = setOf("la", "el", "los", "las", "una", "un", "de", "del", "cancion", "musica", "tema", "por", "favor", "algo", "me", "quiero", "escuchar", "oir")
        private val START = setOf("pon", "ponme", "reproduce", "reproducir", "toca", "tocar", "play", "busca", "buscar", "escucha", "quiero")

        fun norm(s: String): String =
            Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
                .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9 ]"), " ").trim()

        /** Devuelve (acción, texto). Acción vacía = no entendido. */
        fun parse(raw: String): Pair<String, String> {
            val words = norm(raw).split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) return "" to ""
            val set = words.toSet()
            if (words[0] in START && words.size > 1) {
                val rest = words.drop(1).filter { it !in FILLER }
                if (rest.isNotEmpty() && !(rest.size == 1 && rest[0] in setOf("musica", "otra"))) {
                    if (rest.any { it in setOf("siguiente", "anterior", "pausa") } && rest.size <= 2) { /* es una orden */ }
                    else return "search" to rest.joinToString(" ")
                }
            }
            fun has(vararg k: String) = k.any { it in set }
            return when {
                has("siguiente", "proxima", "proximo", "adelante", "salta", "saltar", "next", "cambia", "cambiar") -> "next" to ""
                has("anterior", "atras", "previa", "previo", "regresa", "vuelve", "back") -> "prev" to ""
                has("pausa", "pausar", "pausala", "deten", "detente", "detener", "para", "parar", "stop", "calla", "silencio", "alto") -> "pause" to ""
                has("reproducir", "reproduce", "play", "continua", "continuar", "sigue", "seguir", "reanuda", "reanudar", "dale", "toca", "pon") -> "play" to ""
                has("aleatorio", "mezcla", "mezclar", "shuffle") -> "shuffle" to ""
                has("repetir", "repite", "repeticion", "loop") -> "repeat" to ""
                has("favorita", "favorito", "megusta", "gusta") -> "fav" to ""
                else -> "" to ""
            }
        }
    }
}
