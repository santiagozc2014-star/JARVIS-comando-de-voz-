package com.jarvis.wakeword

/** Selects an installed Spanish voice without assuming every device ships es-ES. */
internal object TtsLanguagePolicy {
    fun select(availableTags: Collection<String>): String? {
        val normalized = availableTags.map { it.replace('_', '-') }
        return normalized.firstOrNull { it.equals("es-ES", ignoreCase = true) }
            ?: normalized.firstOrNull { it.equals("es", ignoreCase = true) }
            ?: normalized.firstOrNull { it.substringBefore('-').equals("es", ignoreCase = true) }
    }
}
