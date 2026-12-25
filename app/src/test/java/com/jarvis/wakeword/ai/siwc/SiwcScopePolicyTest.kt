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

    @Test
    fun reauthorizationMustKeepThePreviouslyValidatedSubject() {
        assertTrue(SiwcAuthorizationPolicy.sameIdentity("user-123", "user-123"))
        assertFalse(SiwcAuthorizationPolicy.sameIdentity("user-123", "different-user"))
        assertFalse(SiwcAuthorizationPolicy.sameIdentity("user-123", ""))
        assertTrue(SiwcAuthorizationPolicy.sameIdentity(null, "first-user"))
        assertFalse(SiwcAuthorizationPolicy.sameIdentity(null, ""))
    }

    @Test
    fun onlyExactEligibility403IsTreatedAsPlanIneligibility() {
        assertTrue(
            SiwcAuthorizationPolicy.isSubscriptionSharingIneligible(
                403,
                "subscription_sharing_user_not_eligible"
            )
        )
        assertFalse(
            SiwcAuthorizationPolicy.isSubscriptionSharingIneligible(
                403,
                "region_not_supported"
            )
        )
        assertFalse(
            SiwcAuthorizationPolicy.isSubscriptionSharingIneligible(
                401,
                "subscription_sharing_user_not_eligible"
            )
        )
        assertTrue(
            SiwcAuthorizationPolicy.isSubscriptionSharingIneligibleCode(
                "subscription_sharing_user_not_eligible"
            )
        )
        assertFalse(
            SiwcAuthorizationPolicy.isSubscriptionSharingIneligibleCode("region_not_supported")
        )
    }

    @Test
    fun refreshCredentialsAreInvalidatedOnlyForExplicitInvalidGrantCodes() {
        assertTrue(SiwcAuthorizationPolicy.invalidatesRefreshToken(400, "invalid_grant"))
        assertTrue(SiwcAuthorizationPolicy.invalidatesRefreshToken(400, "refresh_token_reused"))
        assertFalse(SiwcAuthorizationPolicy.invalidatesRefreshToken(403, "region_not_supported"))
        assertFalse(SiwcAuthorizationPolicy.invalidatesRefreshToken(503, "service_unavailable"))
        assertFalse(SiwcAuthorizationPolicy.invalidatesRefreshToken(400, "invalid_request"))
    }

    @Test
    fun revocationUsesHttpSuccessRatherThanResponseJsonFields() {
        assertTrue(SiwcAuthorizationPolicy.revocationSucceeded(200))
        assertTrue(SiwcAuthorizationPolicy.revocationSucceeded(204))
        assertFalse(SiwcAuthorizationPolicy.revocationSucceeded(400))
        assertFalse(SiwcAuthorizationPolicy.revocationSucceeded(503))
    }

    @Test
    fun connectionStatusSeparatesAuthenticationPermissionsSessionAndInference() {
        val snapshot = SiwcConnectionSnapshot(
            authenticated = true,
            permissionsGranted = true,
            planUsageEnabled = true,
            sessionValidity = SiwcSessionValidity.RENEWAL_REQUIRED,
            inferenceAvailability = SiwcInferenceAvailability.NOT_CHECKED
        )
        val text = snapshot.toDisplayText()
        assertTrue(text.contains("Autenticación: validada"))
        assertTrue(text.contains("Permisos de inferencia: concedidos"))
        assertTrue(text.contains("Sesión: requiere renovación"))
        assertTrue(text.contains("Inferencia: todavía no comprobada"))
    }
}
