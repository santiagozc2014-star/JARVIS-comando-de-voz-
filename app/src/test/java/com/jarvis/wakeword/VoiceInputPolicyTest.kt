package com.jarvis.wakeword

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceInputPolicyTest {

    @Test
    fun requestsSpanishSpainLocale() {
        assertEquals("es-ES", VoiceInputPolicy.LANGUAGE_TAG)
    }

    @Test
    fun firstUsableResultTrimsAndSkipsBlankEntries() {
        assertEquals(
            "abre la memoria",
            VoiceInputPolicy.firstUsableResult(listOf("  ", " abre la memoria "))
        )
    }

    @Test
    fun firstUsableResultReturnsNullForNoUsableText() {
        assertNull(VoiceInputPolicy.firstUsableResult(listOf("", "   ")))
        assertNull(VoiceInputPolicy.firstUsableResult(null))
    }

    @Test
    fun networkErrorsExplainConnectivityProblem() {
        assertEquals(
            "No hay conexión con el servicio de reconocimiento.",
            VoiceInputPolicy.errorMessage(2)
        )
    }

    @Test
    fun noMatchExplainsThatTheCommandWasNotUnderstood() {
        assertEquals(
            "No se entendió la orden. Inténtalo de nuevo.",
            VoiceInputPolicy.errorMessage(7)
        )
    }

    @Test
    fun permissionErrorExplainsMicrophonePermission() {
        assertEquals(
            "JARVIS no tiene permiso para utilizar el micrófono.",
            VoiceInputPolicy.errorMessage(9)
        )
    }
}
