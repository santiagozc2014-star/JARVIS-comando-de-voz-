package com.jarvis.wakeword.memory

/** Bounded local-only context preview. It is never sent to AiProvider or a remote service. */
object MemoryContextFormatter {
    const val MAX_ITEMS = 3
    const val MAX_CONTEXT_CHARS = 1800

    fun format(entries: List<MemoryEntry>): String {
        if (entries.isEmpty()) return ""
        val output = StringBuilder()
        for (entry in entries.take(MAX_ITEMS)) {
            val item = "• ${entry.title.trim()}: ${entry.content.trim()}"
            val separator = if (output.isEmpty()) 0 else 1
            val remaining = MAX_CONTEXT_CHARS - output.length - separator
            if (remaining <= 0) break
            if (item.length > remaining) {
                if (remaining > 1) {
                    if (separator == 1) output.append('\n')
                    output.append(item.take(remaining - 1)).append('…')
                }
                break
            }
            if (separator == 1) output.append('\n')
            output.append(item)
        }
        return output.toString()
    }
}
