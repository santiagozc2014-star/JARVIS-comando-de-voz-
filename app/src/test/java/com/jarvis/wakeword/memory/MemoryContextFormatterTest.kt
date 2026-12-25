package com.jarvis.wakeword.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryContextFormatterTest {
    private fun entry(id: String, title: String, content: String) =
        MemoryEntry(id, title, content, emptyList(), 1L, 1L)

    @Test fun returnsEmptyContextWithoutMemories() {
        assertEquals("", MemoryContextFormatter.format(emptyList()))
    }
    @Test fun limitsContextToThreeApprovedMemories() {
        val entries = (1..5).map { entry("id$it", "Título $it", "Contenido $it") }
        val context = MemoryContextFormatter.format(entries)
        assertTrue(context.contains("Título 1"))
        assertTrue(context.contains("Título 3"))
        assertFalse(context.contains("Título 4"))
    }
    @Test fun boundsContextLength() {
        val context = MemoryContextFormatter.format(listOf(entry("id", "Título", "x".repeat(3000))))
        assertTrue(context.length <= MemoryContextFormatter.MAX_CONTEXT_CHARS)
    }
}
