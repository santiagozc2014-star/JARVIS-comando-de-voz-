package com.jarvis.wakeword.ai.siwc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SiwcScopePolicyTest {
    @Test
    fun inferenceRequiresBothDirectAndResourceScopes() {
        assertTrue(
            SiwcScopePolicy.permitsInference(
                setOf(
                    SiwcScopePolicy.CHATGPT_TOKENS_USE_DIRECT,
                    SiwcScopePolicy.RESOURCE_INVOKE
                )
            )
        )
        assertFalse(
            SiwcScopePolicy.permitsInference(
                setOf(SiwcScopePolicy.CHATGPT_TOKENS_USE_DIRECT)
            )
        )
        assertFalse(
            SiwcScopePolicy.permitsInference(
                setOf(SiwcScopePolicy.RESOURCE_INVOKE)
            )
        )
    }

    @Test
    fun persistentSessionRequiresOfflineAccessAndOpenId() {
        val base = setOf(
            SiwcScopePolicy.CHATGPT_TOKENS_USE_DIRECT,
            SiwcScopePolicy.RESOURCE_INVOKE
        )
        assertFalse(SiwcScopePolicy.supportsPersistentSession(base))
        assertTrue(
            SiwcScopePolicy.supportsPersistentSession(
                base + SiwcScopePolicy.OPENID + SiwcScopePolicy.OFFLINE_ACCESS
            )
        )
    }

    @Test
    fun requestsExactlyTheDocumentedScopeSet() {
        assertEquals(
            setOf("openid", "profile", "email", "offline_access", "resource.invoke", "chatgpt.tokens.use.direct"),
            SiwcScopePolicy.requestedScopes
        )
    }
}
