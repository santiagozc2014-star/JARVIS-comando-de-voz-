package com.jarvis.wakeword

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TtsLanguagePolicyTest {
    @Test fun prefersSpanishSpainWhenInstalled() {
        assertEquals("es-ES", TtsLanguagePolicy.select(listOf("en-US", "es-MX", "es-ES")))
    }
    @Test fun fallsBackToGenericSpanishWhenSpainVariantIsMissing() {
        assertEquals("es", TtsLanguagePolicy.select(listOf("en-US", "es")))
    }
    @Test fun acceptsOtherInstalledSpanishRegionalVoice() {
        assertEquals("es-MX", TtsLanguagePolicy.select(listOf("en-US", "es-MX")))
    }
    @Test fun returnsNullWhenNoSpanishVoiceIsInstalled() {
        assertNull(TtsLanguagePolicy.select(listOf("en-US", "fr-FR")))
    }
}
