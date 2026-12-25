package com.jarvis.wakeword

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Explicitly controlled Android TTS output. No speech starts during initialization. */
class JarvisTextToSpeechController(context: Context, private val listener: Listener) : TextToSpeech.OnInitListener {
    interface Listener {
        fun onReady(languageTag: String)
        fun onUnavailable(reason: String)
        fun onStarted()
        fun onCompleted()
        fun onStopped()
        fun onError(reason: String)
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    @Volatile private var ready = false
    @Volatile private var released = false
    @Volatile private var activeUtteranceId: String? = null
    private var utteranceCounter = 0L

    init { engine = TextToSpeech(context.applicationContext, this) }

    override fun onInit(status: Int) {
        if (released) return
        if (status != TextToSpeech.SUCCESS) {
            notifyMain { listener.onUnavailable("No se pudo inicializar el motor de voz.") }
            return
        }
        val tts = engine ?: return
        val tags = runCatching { tts.voices.orEmpty().map { it.locale.toLanguageTag() } }.getOrDefault(emptyList())
        val preferred = TtsLanguagePolicy.select(tags)
        val selected = listOfNotNull(preferred, "es-ES", "es").distinct().firstOrNull { tag ->
            val locale = Locale.forLanguageTag(tag)
            tts.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE &&
                tts.setLanguage(locale) >= TextToSpeech.LANG_AVAILABLE
        }
        if (selected == null) {
            notifyMain { listener.onUnavailable("No hay una voz española instalada. Instala una voz es-ES en los ajustes de texto a voz.") }
            return
        }
        ready = true
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                if (utteranceId == activeUtteranceId) notifyMain { listener.onStarted() }
            }
            override fun onDone(utteranceId: String?) {
                if (utteranceId == activeUtteranceId) { activeUtteranceId = null; notifyMain { listener.onCompleted() } }
            }
            @Deprecated("Deprecated in Android API; retained for compatibility.")
            override fun onError(utteranceId: String?) {
                if (utteranceId == activeUtteranceId) { activeUtteranceId = null; notifyMain { listener.onError("El motor de voz no pudo completar la lectura.") } }
            }
            override fun onError(utteranceId: String?, errorCode: Int) {
                if (utteranceId == activeUtteranceId) { activeUtteranceId = null; notifyMain { listener.onError("Error del motor de voz (código $errorCode).") } }
            }
            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                if (utteranceId == activeUtteranceId) { activeUtteranceId = null; notifyMain { listener.onStopped() } }
            }
        })
        notifyMain { listener.onReady(selected) }
    }

    fun speak(text: String): Boolean {
        val normalized = text.trim()
        if (!ready || released || normalized.isEmpty()) return false
        stopInternal(notifyListener = false)
        val id = "jarvis-tts-" + (++utteranceCounter)
        activeUtteranceId = id
        val result = engine?.speak(normalized, TextToSpeech.QUEUE_FLUSH, Bundle(), id) ?: TextToSpeech.ERROR
        if (result != TextToSpeech.SUCCESS) {
            activeUtteranceId = null
            notifyMain { listener.onError("No se pudo iniciar la lectura en voz alta.") }
            return false
        }
        return true
    }

    fun stop() { stopInternal(notifyListener = true) }

    private fun stopInternal(notifyListener: Boolean) {
        val wasActive = activeUtteranceId != null
        activeUtteranceId = null
        engine?.stop()
        if (wasActive && notifyListener) notifyMain { listener.onStopped() }
    }

    fun shutdown() {
        if (released) return
        released = true
        ready = false
        activeUtteranceId = null
        engine?.stop()
        engine?.shutdown()
        engine = null
    }

    private fun notifyMain(action: () -> Unit) { mainHandler.post { if (!released) action() } }
}
