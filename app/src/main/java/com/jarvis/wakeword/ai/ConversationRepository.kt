package com.jarvis.wakeword.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Owns local conversation history and serializes provider calls and persistence.
 * Only explicitly enabled history is persisted; provider context is bounded.
 */
class ConversationRepository(
    private val provider: AiProvider,
    private val historyStore: ConversationHistoryStore? = null
) {
    private val mutex = Mutex()
    private val messages = mutableListOf<ConversationMessage>()

    @Volatile
    private var visibleHistory: List<ConversationMessage> = emptyList()

    var isPersistenceEnabled: Boolean = false
        private set
    var persistenceWarning: String? = null
        private set

    val providerName: String
        get() = provider.displayName

    /** Returns an immutable snapshot safe to render while a send is suspended. */
    fun history(): List<ConversationMessage> = visibleHistory

    suspend fun enablePersistence(): Boolean = mutex.withLock {
        val store = historyStore ?: return@withLock false
        val restored = store.read().takeLast(MAX_STORED_MESSAGES)
        if (messages.isEmpty() || restored.isNotEmpty()) {
            messages.clear()
            messages.addAll(restored)
            publishHistory()
        }
        isPersistenceEnabled = true
        persistenceWarning = null
        if (messages.isNotEmpty()) persistCurrentHistory()
        true
    }

    suspend fun disablePersistence(): Boolean = mutex.withLock {
        val store = historyStore ?: return@withLock false
        store.clear()
        isPersistenceEnabled = false
        persistenceWarning = null
        true
    }

    suspend fun send(userMessage: String): AiResult = mutex.withLock {
        val normalized = userMessage.trim()
        if (normalized.isEmpty()) {
            return@withLock AiResult.Unavailable("El mensaje está vacío.")
        }
        if (normalized.length > MAX_USER_MESSAGE_CHARS) {
            return@withLock AiResult.Unavailable("El mensaje supera el límite de longitud permitido.")
        }

        // Serialize requests: providers never receive overlapping mutable turns.
        val context = messages.takeLast(MAX_CONTEXT_MESSAGES).toList()
        val result = provider.reply(context, normalized)
        if (result is AiResult.Success) {
            val answer = result.text.trim()
            if (answer.isEmpty()) {
                return@withLock AiResult.Unavailable("El proveedor devolvió una respuesta vacía.")
            }
            messages += ConversationMessage(ConversationMessage.Role.USER, normalized)
            messages += ConversationMessage(ConversationMessage.Role.ASSISTANT, answer)
            if (messages.size > MAX_STORED_MESSAGES) {
                messages.subList(0, messages.size - MAX_STORED_MESSAGES).clear()
            }
            publishHistory()
            if (isPersistenceEnabled) persistCurrentHistory()
            return@withLock AiResult.Success(answer)
        }
        result
    }

    suspend fun clearHistory() = mutex.withLock {
        historyStore?.clear()
        messages.clear()
        publishHistory()
        persistenceWarning = null
    }

    private fun publishHistory() {
        visibleHistory = messages.toList()
    }

    /** Must be called while mutex is held. */
    private suspend fun persistCurrentHistory() {
        try {
            historyStore?.write(messages.toList())
            persistenceWarning = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            persistenceWarning = "No se pudo guardar el historial cifrado en este dispositivo."
        }
    }

    private companion object {
        const val MAX_CONTEXT_MESSAGES = 40
        const val MAX_STORED_MESSAGES = 500
        const val MAX_USER_MESSAGE_CHARS = 8_000
    }
}
