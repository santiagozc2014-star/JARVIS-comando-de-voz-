package com.jarvis.wakeword.memory

import java.text.Normalizer
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Manages structured memories explicitly saved by the user.
 *
 * This repository does not infer or save facts automatically. A future UI or
 * assistant action must ask for approval before calling add().
 */
class MemoryRepository(
    private val store: MemoryStore,
    private val clock: () -> Long = System::currentTimeMillis,
    private val idFactory: () -> String = { UUID.randomUUID().toString() }
) {
    private val mutex = Mutex()
    private var loaded = false
    private val entries = linkedMapOf<String, MemoryEntry>()

    suspend fun add(title: String, content: String, tags: List<String> = emptyList()): MemoryEntry =
        mutex.withLock {
            ensureLoaded()
            val cleanTitle = title.trim()
            val cleanContent = content.trim()
            require(cleanTitle.isNotEmpty()) { "El título de la memoria no puede estar vacío." }
            require(cleanContent.isNotEmpty()) { "El contenido de la memoria no puede estar vacío." }

            val duplicate = entries.values.firstOrNull {
                normalize(it.title) == normalize(cleanTitle) &&
                    normalize(it.content) == normalize(cleanContent)
            }
            if (duplicate != null) return@withLock duplicate

            val now = clock()
            val entry = MemoryEntry(
                id = idFactory(),
                title = cleanTitle,
                content = cleanContent,
                tags = normalizeTags(tags),
                createdAtMillis = now,
                updatedAtMillis = now
            )
            require(!entries.containsKey(entry.id)) { "El identificador de memoria ya existe." }
            entries[entry.id] = entry
            try {
                persist()
            } catch (error: Exception) {
                entries.remove(entry.id)
                throw error
            }
            entry
        }

    suspend fun update(
        id: String,
        title: String,
        content: String,
        tags: List<String> = emptyList()
    ): MemoryEntry? = mutex.withLock {
        ensureLoaded()
        val previous = entries[id] ?: return@withLock null
        val cleanTitle = title.trim()
        val cleanContent = content.trim()
        require(cleanTitle.isNotEmpty()) { "El título de la memoria no puede estar vacío." }
        require(cleanContent.isNotEmpty()) { "El contenido de la memoria no puede estar vacío." }

        val duplicate = entries.values.firstOrNull {
            it.id != id &&
                normalize(it.title) == normalize(cleanTitle) &&
                normalize(it.content) == normalize(cleanContent)
        }
        if (duplicate != null) return@withLock duplicate

        val updated = previous.copy(
            title = cleanTitle,
            content = cleanContent,
            tags = normalizeTags(tags),
            updatedAtMillis = clock()
        )
        entries[id] = updated
        try {
            persist()
        } catch (error: Exception) {
            entries[id] = previous
            throw error
        }
        updated
    }

    suspend fun delete(id: String): Boolean = mutex.withLock {
        ensureLoaded()
        val removed = entries.remove(id) ?: return@withLock false
        try {
            persist()
        } catch (error: Exception) {
            entries[id] = removed
            throw error
        }
        true
    }

    suspend fun clear() = mutex.withLock {
        ensureLoaded()
        val previous = entries.toMap()
        entries.clear()
        try {
            store.clear()
        } catch (error: Exception) {
            entries.putAll(previous)
            throw error
        }
    }

    suspend fun all(): List<MemoryEntry> = mutex.withLock {
        ensureLoaded()
        entries.values.sortedByDescending { it.updatedAtMillis }
    }

    /**
     * Case- and accent-insensitive keyword search.
     * Every query term must occur in the title, content, or tags.
     */
    suspend fun search(query: String, limit: Int = DEFAULT_LIMIT): List<MemoryEntry> =
        mutex.withLock {
            require(limit in 1..MAX_LIMIT) { "El límite de búsqueda no es válido." }
            ensureLoaded()
            val terms = tokenize(query)
            if (terms.isEmpty()) return@withLock emptyList()

            entries.values
                .mapNotNull { entry ->
                    val title = normalize(entry.title)
                    val content = normalize(entry.content)
                    val tags = entry.tags.map(::normalize)
                    val searchable = listOf(title, content) + tags
                    if (!terms.all { term -> searchable.any { it.contains(term) } }) {
                        return@mapNotNull null
                    }
                    val score = terms.sumOf { term ->
                        (if (title.contains(term)) 4 else 0) +
                            (if (tags.any { it.contains(term) }) 3 else 0) +
                            (if (content.contains(term)) 1 else 0)
                    }
                    entry to score
                }
                .sortedWith(
                    compareByDescending<Pair<MemoryEntry, Int>> { it.second }
                        .thenByDescending { it.first.updatedAtMillis }
                )
                .take(limit)
                .map { it.first }
        }

    private suspend fun ensureLoaded() {
        if (loaded) return
        val restored = store.readAll()
        require(restored.size == restored.map { it.id }.distinct().size) {
            "El almacenamiento contiene identificadores de memoria duplicados."
        }
        entries.clear()
        restored.forEach { entry -> entries[entry.id] = entry }
        loaded = true
    }

    private suspend fun persist() {
        store.writeAll(entries.values.toList())
    }

    private fun normalizeTags(tags: List<String>): List<String> =
        tags.map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy(::normalize)
            .take(MAX_TAGS)

    private fun tokenize(value: String): List<String> =
        normalize(value)
            .split(WORD_SEPARATOR)
            .filter { it.isNotBlank() }
            .distinct()

    private fun normalize(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(DIACRITICS, "")
            .lowercase(Locale.ROOT)

    private companion object {
        const val DEFAULT_LIMIT = 20
        const val MAX_LIMIT = 100
        const val MAX_TAGS = 20
        val WORD_SEPARATOR = Regex("[^\\p{L}\\p{N}]+")
        val DIACRITICS = Regex("\\p{Mn}+")
    }
}
