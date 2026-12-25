package com.jarvis.wakeword.ai.siwc

/**
 * Pure policy decisions for SIWC identity, eligibility, renewal and revocation.
 * Kept independent of Android and networking so the rules can be unit tested.
 */
object SiwcAuthorizationPolicy {
    const val SUBSCRIPTION_SHARING_USER_NOT_ELIGIBLE =
        "subscription_sharing_user_not_eligible"

    private val invalidRefreshGrantCodes = setOf(
        "invalid_grant",
        "invalid_refresh_token",
        "refresh_token_expired",
        "refresh_token_invalidated",
        "refresh_token_reused"
    )

    fun sameIdentity(previousSubject: String?, newSubject: String): Boolean {
        if (previousSubject == null) return newSubject.isNotBlank()
        return previousSubject.isNotBlank() &&
            newSubject.isNotBlank() &&
            previousSubject == newSubject
    }

    fun isSubscriptionSharingIneligibleCode(errorCode: String): Boolean =
        errorCode == SUBSCRIPTION_SHARING_USER_NOT_ELIGIBLE

    fun isSubscriptionSharingIneligible(httpStatus: Int, errorCode: String): Boolean =
        httpStatus == 403 && isSubscriptionSharingIneligibleCode(errorCode)

    fun invalidatesRefreshToken(httpStatus: Int, errorCode: String): Boolean =
        httpStatus in 400..499 && errorCode in invalidRefreshGrantCodes

    fun revocationSucceeded(httpStatus: Int): Boolean =
        httpStatus in 200..299
}

enum class SiwcInferenceAvailability {
    NOT_CHECKED,
    AVAILABLE,
    USER_NOT_ELIGIBLE,
    POLICY_BLOCKED,
    TEMPORARILY_UNAVAILABLE
}

enum class SiwcSessionValidity {
    NO_SESSION,
    VALID,
    RENEWAL_REQUIRED,
    EXPIRED
}

data class SiwcConnectionSnapshot(
    val authenticated: Boolean,
    val permissionsGranted: Boolean,
    val planUsageEnabled: Boolean,
    val sessionValidity: SiwcSessionValidity,
    val inferenceAvailability: SiwcInferenceAvailability
) {
    fun toDisplayText(): String {
        val auth = if (authenticated) "Autenticación: validada" else "Autenticación: no realizada"
        val permissions = if (permissionsGranted) {
            "Permisos de inferencia: concedidos"
        } else {
            "Permisos de inferencia: no concedidos"
        }
        val plan = if (planUsageEnabled) {
            "Uso del plan: habilitado"
        } else {
            "Uso del plan: deshabilitado"
        }
        val session = when (sessionValidity) {
            SiwcSessionValidity.NO_SESSION -> "Sesión: inexistente"
            SiwcSessionValidity.VALID -> "Sesión: válida"
            SiwcSessionValidity.RENEWAL_REQUIRED -> "Sesión: requiere renovación"
            SiwcSessionValidity.EXPIRED -> "Sesión: caducada"
        }
        val inference = when (inferenceAvailability) {
            SiwcInferenceAvailability.NOT_CHECKED -> "Inferencia: todavía no comprobada"
            SiwcInferenceAvailability.AVAILABLE -> "Inferencia: respuesta verificada"
            SiwcInferenceAvailability.USER_NOT_ELIGIBLE -> "Inferencia: cuenta no elegible para uso del plan"
            SiwcInferenceAvailability.POLICY_BLOCKED -> "Inferencia: rechazada por política o permisos"
            SiwcInferenceAvailability.TEMPORARILY_UNAVAILABLE -> "Inferencia: error temporal o de servicio"
        }
        return listOf(auth, permissions, plan, session, inference).joinToString("\n")
    }
}
