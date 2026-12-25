package com.jarvis.wakeword

/**
 * Pure policy helpers for one-shot Android speech recognition.
 * Recognition is requested in Spanish; this does not guarantee offline support.
 */
internal object VoiceInputPolicy {
    const val LANGUAGE_TAG = "es-ES"

    fun firstUsableResult(results: List<String>?): String? =
        results.orEmpty()
            .asSequence()
            .map(String::trim)
            .firstOrNull { it.isNotEmpty() }

    fun errorMessage(errorCode: Int): String = when (errorCode) {
        1 -> "Se agotó el tiempo de conexión del reconocimiento."
        2 -> "No hay conexión con el servicio de reconocimiento."
        3 -> "El servicio no pudo capturar el audio."
        4 -> "El servicio de reconocimiento devolvió un error."
        5 -> "La solicitud de reconocimiento se canceló."
        6 -> "No se detectó voz. Inténtalo de nuevo."
        7 -> "No se entendió la orden. Inténtalo de nuevo."
        8 -> "El servicio de reconocimiento ya está ocupado."
        9 -> "JARVIS no tiene permiso para utilizar el micrófono."
        10 -> "El servicio ha limitado temporalmente las solicitudes."
        11 -> "Se perdió la conexión con el servicio de reconocimiento."
        12 -> "El servicio no admite el idioma solicitado."
        13 -> "Los datos del idioma solicitado no están disponibles."
        else -> "No se pudo completar el reconocimiento de voz (código $errorCode)."
    }
}
