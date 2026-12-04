package com.jarvis.wakeword.ai

/**
 * Provider contract for JARVIS.
 *
 * A real implementation must be backed by an explicitly authorized provider.
 * Never put API keys, OAuth client secrets, or refresh tokens in source code.
 */
interface AiProvider {
    val displayName: String

    suspend fun reply(
        conversation: List<ConversationMessage>,
        userMessage: String
    ): AiResult

    /**
     * Emits text as it arrives. Providers without streaming support retain a
     * safe compatibility implementation that emits only a completed response.
     */
    suspend fun replyStreaming(
        conversation: List<ConversationMessage>,
        userMessage: String,
        onTextDelta: (String) -> Unit
    ): AiResult {
        return when (val result = reply(conversation, userMessage)) {
            is AiResult.Success -> {
                onTextDelta(result.text)
                result
            }
            is AiResult.Unavailable -> result
        }
    }
}

data class ConversationMessage(
    val role: Role,
    val content: String
) {
    enum class Role { USER, ASSISTANT }
}

sealed class AiResult {
    data class Success(val text: String) : AiResult()
    data class Unavailable(val reason: String) : AiResult()
}
