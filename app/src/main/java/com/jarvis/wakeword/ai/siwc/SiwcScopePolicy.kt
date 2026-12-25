package com.jarvis.wakeword.ai.siwc

object SiwcScopePolicy {
    const val OPENID = "openid"
    const val PROFILE = "profile"
    const val EMAIL = "email"
    const val OFFLINE_ACCESS = "offline_access"
    const val RESOURCE_INVOKE = "resource.invoke"
    const val CHATGPT_TOKENS_USE_DIRECT = "chatgpt.tokens.use.direct"

    val requestedScopes: Set<String> = setOf(
        OPENID,
        PROFILE,
        EMAIL,
        OFFLINE_ACCESS,
        RESOURCE_INVOKE,
        CHATGPT_TOKENS_USE_DIRECT
    )

    fun permitsInference(grantedScopes: Set<String>): Boolean =
        CHATGPT_TOKENS_USE_DIRECT in grantedScopes &&
            RESOURCE_INVOKE in grantedScopes

    fun supportsPersistentSession(grantedScopes: Set<String>): Boolean =
        permitsInference(grantedScopes) &&
            OPENID in grantedScopes &&
            OFFLINE_ACCESS in grantedScopes
}
