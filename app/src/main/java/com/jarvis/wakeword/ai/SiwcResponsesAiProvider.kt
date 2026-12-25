package com.jarvis.wakeword.ai

import android.content.Context
import com.jarvis.wakeword.ai.siwc.SiwcAuthorizationPolicy
import com.jarvis.wakeword.ai.siwc.SiwcConnectionSnapshot
import com.jarvis.wakeword.ai.siwc.SiwcInferenceAvailability
import com.jarvis.wakeword.ai.siwc.SiwcOAuthClient
import com.jarvis.wakeword.ai.siwc.SiwcScopePolicy
import com.jarvis.wakeword.ai.siwc.SiwcSessionException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * Responses API provider for the official SIWC OSS plan-usage grant.
 * It remains unavailable until a user completes authorization in JARVIS.
 */
class SiwcResponsesAiProvider(context: Context) : AiProvider {
    private val session = SiwcOAuthClient(context.applicationContext)

    @Volatile
    private var cachedModelSlug: String? = null

    @Volatile
    private var inferenceAvailability: SiwcInferenceAvailability =
        SiwcInferenceAvailability.NOT_CHECKED

    suspend fun connectionSnapshot(): SiwcConnectionSnapshot =
        session.connectionSnapshot(inferenceAvailability)

    override val displayName: String
        get() = if (session.isConnected()) {
            "ChatGPT plan usage (SIWC OSS)"
        } else {
            "No conectado — Sign in with ChatGPT OSS"
        }

    override suspend fun reply(
        conversation: List<ConversationMessage>,
        userMessage: String
    ): AiResult = withContext(Dispatchers.IO) {
        try {
            val credentials = session.loadCredentials()
                ?: return@withContext NotConfiguredAiProvider().reply(conversation, userMessage)
            if (!credentials.planUsageEnabled ||
                !SiwcScopePolicy.permitsInference(credentials.scopes)
            ) {
                return@withContext NotConfiguredAiProvider().reply(conversation, userMessage)
            }

            val accessToken = session.validAccessToken()
            val model = cachedModelSlug ?: discoverModel(accessToken).also {
                cachedModelSlug = it
            }

            val input = JSONArray()
            conversation.takeLast(MAX_CONTEXT_MESSAGES).forEach { message ->
                input.put(
                    JSONObject()
                        .put(
                            "role",
                            if (message.role == ConversationMessage.Role.USER) "user" else "assistant"
                        )
                        .put("content", message.content)
                )
            }
            input.put(JSONObject().put("role", "user").put("content", userMessage))

            val body = JSONObject()
                .put("model", model)
                .put("input", input)
                .put("store", false)
                .put("stream", true)

            streamResponse(accessToken, body)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: SiwcSessionException) {
            error.inferenceAvailability?.let { inferenceAvailability = it }
            AiResult.Unavailable(error.message ?: "La sesión SIWC no está disponible.")
        } catch (error: Exception) {
            AiResult.Unavailable(
                error.message?.take(240) ?: "No se pudo completar la solicitud a Responses API."
            )
        }
    }

    private suspend fun discoverModel(accessToken: String): String {
        val connection = URL("$API_BASE/models").openConnection() as HttpsURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = NETWORK_TIMEOUT_MS
        connection.readTimeout = NETWORK_TIMEOUT_MS
        connection.setRequestProperty("Authorization", "Bearer $accessToken")
        connection.setRequestProperty("Accept", "application/json")
        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (status == 403) {
                    val code = extractErrorCode(detail)
                    if (SiwcAuthorizationPolicy.isSubscriptionSharingIneligible(status, code)) {
                        inferenceAvailability = SiwcInferenceAvailability.USER_NOT_ELIGIBLE
                        session.disablePlanUsage()
                        throw SiwcSessionException(
                            "OpenAI indica que esta cuenta, espacio de trabajo o política de cuenta no es elegible para usar el plan en JARVIS. Se conserva la autenticación, pero el uso del plan queda deshabilitado."
                        )
                    }
                    inferenceAvailability = SiwcInferenceAvailability.POLICY_BLOCKED
                    throw IllegalStateException(
                        "OpenAI ha rechazado el acceso al catálogo de modelos por una política o permiso (HTTP 403). Las credenciales locales se conservan. ${detail.take(160)}"
                    )
                }
                inferenceAvailability = SiwcInferenceAvailability.TEMPORARILY_UNAVAILABLE
                throw IllegalStateException(apiErrorMessage(status, detail))
            }
            val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val models = json.optJSONArray("models") ?: JSONArray()
            for (index in 0 until models.length()) {
                val item = models.optJSONObject(index) ?: continue
                val slug = item.optString("slug")
                if (item.optString("visibility") == "list" && slug.isNotBlank()) {
                    return slug
                }
            }
            throw IllegalStateException("La cuenta no devolvió modelos disponibles para JARVIS.")
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun streamResponse(
        accessToken: String,
        body: JSONObject
    ): AiResult = withContext(Dispatchers.IO) {
        val connection = URL("$API_BASE/responses").openConnection() as HttpsURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = NETWORK_TIMEOUT_MS
        connection.readTimeout = STREAM_READ_TIMEOUT_MS
        connection.doOutput = true
        connection.setRequestProperty("Authorization", "Bearer $accessToken")
        connection.setRequestProperty("Content-Type", "application/json")
        connection.setRequestProperty("Accept", "text/event-stream")
        connection.setRequestProperty("Cache-Control", "no-store")

        try {
            connection.outputStream.use {
                it.write(body.toString().toByteArray(Charsets.UTF_8))
            }
            val status = connection.responseCode
            if (status !in 200..299) {
                val errorBody = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val code = extractErrorCode(errorBody)
                if (status == 403) {
                    if (SiwcAuthorizationPolicy.isSubscriptionSharingIneligible(status, code)) {
                        inferenceAvailability = SiwcInferenceAvailability.USER_NOT_ELIGIBLE
                        session.disablePlanUsage()
                        return@withContext AiResult.Unavailable(
                            "OpenAI indica que esta cuenta, espacio de trabajo o política de cuenta no es elegible para usar el plan en JARVIS. La autenticación se conserva, el uso del plan queda deshabilitado y no se repetirán solicitudes automáticamente."
                        )
                    }
                    inferenceAvailability = SiwcInferenceAvailability.POLICY_BLOCKED
                    return@withContext AiResult.Unavailable(
                        "OpenAI ha rechazado la solicitud por una política o permiso (HTTP 403). Las credenciales válidas se conservan; no se repetirá automáticamente."
                    )
                }
                inferenceAvailability = SiwcInferenceAvailability.TEMPORARILY_UNAVAILABLE
                return@withContext AiResult.Unavailable(apiErrorMessage(status, errorBody))
            }

            val output = StringBuilder()
            var completed = false
            var failure: String? = null
            var userNotEligible = false
            connection.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.forEach { line ->
                    if (!line.startsWith("data:")) return@forEach
                    val data = line.removePrefix("data:").trim()
                    if (data.isBlank() || data == "[DONE]") return@forEach
                    val event = runCatching { JSONObject(data) }.getOrNull() ?: return@forEach
                    when (event.optString("type")) {
                        "response.output_text.delta" -> output.append(event.optString("delta"))
                        "response.completed" -> completed = true
                        "response.failed", "error" -> {
                            val nested = event.optJSONObject("response")
                                ?.optJSONObject("error")
                                ?: event.optJSONObject("error")
                            val code = nested?.optString("code").orEmpty()
                            val message = nested?.optString("message").orEmpty()
                            if (SiwcAuthorizationPolicy.isSubscriptionSharingIneligible(403, code)) {
                                userNotEligible = true
                                failure = "OpenAI indica que esta cuenta, espacio de trabajo o política de cuenta no es elegible. Se conservará la autenticación, pero se deshabilitará el uso del plan."
                            } else {
                                inferenceAvailability = SiwcInferenceAvailability.TEMPORARILY_UNAVAILABLE
                                failure = message.ifBlank { "Responses API ha informado de un error." }
                            }
                        }
                    }
                }
            }
            if (userNotEligible) {
                inferenceAvailability = SiwcInferenceAvailability.USER_NOT_ELIGIBLE
                session.disablePlanUsage()
            }

            when {
                failure != null -> AiResult.Unavailable(failure!!)
                !completed -> {
                    inferenceAvailability = SiwcInferenceAvailability.TEMPORARILY_UNAVAILABLE
                    AiResult.Unavailable(
                    "La transmisión terminó sin el evento response.completed. No se ha repetido la solicitud."
                    )
                }
                output.isBlank() -> {
                    inferenceAvailability = SiwcInferenceAvailability.TEMPORARILY_UNAVAILABLE
                    AiResult.Unavailable(
                        "Responses API completó la solicitud sin texto de salida."
                    )
                }
                else -> {
                    inferenceAvailability = SiwcInferenceAvailability.AVAILABLE
                    AiResult.Success(output.toString().trim())
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun extractErrorCode(body: String): String {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return ""
        val nestedCode = json.optJSONObject("error")
            ?.optString("code")
            ?.takeIf { it.isNotBlank() }
        return nestedCode
            ?: json.optString("code").takeIf { it.isNotBlank() }
            ?: json.optString("error").takeIf { it.isNotBlank() }
            ?: ""
    }

    private fun apiErrorMessage(status: Int, body: String): String {
        val json = runCatching { JSONObject(body) }.getOrNull()
        val error = json?.optJSONObject("error")
        val detail = error?.optString("message")
            ?.takeIf { it.isNotBlank() }
            ?: json?.optString("detail")?.takeIf { it.isNotBlank() }
            ?: "OpenAI devolvió HTTP $status."
        return when (status) {
            401 -> "La autorización no ha sido aceptada. Reconecta ChatGPT manualmente desde JARVIS. $detail"
            403 -> "La solicitud ha sido bloqueada por permisos o política. No se repetirá automáticamente. $detail"
            429 -> "Se ha alcanzado un límite de uso. JARVIS no repetirá la solicitud; revisa el estado de uso de tu cuenta. $detail"
            503 -> "El servicio de uso del plan no está disponible temporalmente. No se ha cambiado a otra facturación. $detail"
            else -> detail.take(240)
        }
    }

    private companion object {
        const val API_BASE = "https://api.openai.com/v1"
        const val MAX_CONTEXT_MESSAGES = 40
        const val NETWORK_TIMEOUT_MS = 20_000
        const val STREAM_READ_TIMEOUT_MS = 120_000
    }
}
