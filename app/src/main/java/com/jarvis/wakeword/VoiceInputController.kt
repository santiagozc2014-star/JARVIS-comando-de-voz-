package com.jarvis.wakeword

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * One-shot speech-to-text controller.
 *
 * It never listens continuously. The configured Android RecognitionService
 * receives the request and may process audio remotely depending on that service.
 */
class VoiceInputController(
    context: Context,
    private val listener: Listener
) {
    interface Listener {
        fun onStatus(message: String)
        fun onResult(text: String)
        fun onError(message: String)
    }

    private val appContext = context.applicationContext
    private var recognizer: SpeechRecognizer? = null

    var isListening: Boolean = false
        private set

    fun start(): Boolean {
        if (isListening) return false

        if (!isRecognitionAvailable(appContext)) {
            listener.onError("No hay un servicio de reconocimiento de voz disponible en Android.")
            return false
        }

        return try {
            val speechRecognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
            recognizer = speechRecognizer
            speechRecognizer.setRecognitionListener(createListener())

            val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, VoiceInputPolicy.LANGUAGE_TAG)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Habla con JARVIS")
                // Do not request offline-only mode: Android 11 devices may not
                // have a compatible offline model, and recognizers may ignore it.
            }

            isListening = true
            speechRecognizer.startListening(request)
            listener.onStatus("Esperando tu orden en español…")
            true
        } catch (error: Exception) {
            destroyRecognizer()
            listener.onError(
                "No se pudo iniciar el reconocimiento: ${error.message ?: error.javaClass.simpleName}"
            )
            false
        }
    }

    fun cancel() {
        val current = recognizer
        recognizer = null
        val wasListening = isListening
        isListening = false
        if (current != null) {
            if (wasListening) runCatching { current.cancel() }
            runCatching { current.destroy() }
        }
    }

    fun release() = cancel()

    private fun createListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            listener.onStatus("Puedes hablar ahora…")
        }

        override fun onBeginningOfSpeech() {
            listener.onStatus("Escuchando…")
        }

        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            listener.onStatus("Procesando la transcripción…")
        }

        override fun onError(error: Int) {
            if (!isListening) return
            destroyRecognizer()
            listener.onError(VoiceInputPolicy.errorMessage(error))
        }

        override fun onResults(results: Bundle?) {
            if (!isListening) return
            val recognized = VoiceInputPolicy.firstUsableResult(
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            )
            destroyRecognizer()
            if (recognized == null) {
                listener.onError("El servicio no devolvió una transcripción utilizable.")
            } else {
                listener.onResult(recognized)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun destroyRecognizer() {
        isListening = false
        val current = recognizer
        recognizer = null
        if (current != null) runCatching { current.destroy() }
    }

    companion object {
        fun isRecognitionAvailable(context: Context): Boolean =
            runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)
    }
}
