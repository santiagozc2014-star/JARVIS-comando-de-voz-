package com.jarvis.wakeword.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection

/**
 * Streams conversation text from the JARVIS backend. This client never knows
 * the OpenAI API key; it sends only a short-lived JARVIS session token.
 */
class BackendAiProvider(
    private val baseUrl: String,
    private val tokenStore: SessionTokenStore
) : AiProvider {
    override val displayName: String = "OpenAI Responses API (backend JARVIS)"

    override suspend fun reply(
        conversation: List<ConversationMessage>,
        userMessage: String
    ): AiResult = replyStreaming(conversation, userMessage) { }

    override suspend fun replyStreaming(
        conversation: List<ConversationMessage>,
        userMessage: String,
        onTextDelta: (String) -> Unit
    ): AiResult = withContext(Dispatchers.IO) {
        val token = tokenStore.readToken()
            ?: return@withContext AiResult.Unavailable(
                "Falta el token de sesión de JARVIS. Debe configurarlo el adulto responsable."
            )
        val normalizedBase = baseUrl.trim().trimEnd('/')
        if (normalizedBase.isEmpty()) {
            return@withContext AiResult.Unavailable("El servidor de JARVIS no está configurado.")
        }

        var connection: HttpURLConnection? = null
        try {
            val url = URL("$normalizedBase/v1/chat/stream")
            if (url.protocol != "https" && url.host !in setOf("localhost", "127.0.0.1", "10.0.2.2")) {
                return@withContext AiResult.Unavailable("El backend debe utilizar HTTPS.")
            }
            val opened: URLConnection = url.openConnection()
            val httpConnection = opened as? HttpURLConnection
                ?: return@withContext AiResult.Unavailable("El tipo de conexión del backend no es compatible.")
            connection = httpConnection
            httpConnection.requestMethod = "POST"
            httpConnection.connectTimeout = CONNECT_TIMEOUT_MS
            httpConnection.readTimeout = READ_TIMEOUT_MS
            httpConnection.doOutput = true
            httpConnection.setRequestProperty("Authorization", "Bearer $token")
            httpConnection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            httpConnection.setRequestProperty("Accept", "text/event-stream")

            val requestMessages = JSONArray()
            (conversation + ConversationMessage(ConversationMessage.Role.USER, userMessage)).takeLast(MAX_MESSAGES).forEach { message ->
                requestMessages.put(
                    JSONObject()
                        .put("role", if (message.role == ConversationMessage.Role.USER) "user" else "assistant")
                        .put("content", message.content)
                )
            }
            val body = JSONObject().put("messages", requestMessages).toString()
            httpConnection.outputStream.use { output ->
                output.write(body.toByteArray(Charsets.UTF_8))
            }

            val status = httpConnection.responseCode
            if (status != HttpURLConnection.HTTP_OK) {
                val errorBody = httpConnection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val message = runCatching {
                    JSONObject(errorBody).getJSONObject("error").optString("message")
                }.getOrNull().orEmpty()
                return@withContext AiResult.Unavailable(
                    when (status) {
                        HttpURLConnection.HTTP_UNAUTHORIZED -> "La sesión de JARVIS ha caducado o no es válida. Solicita al adulto responsable que la renueve."
                        HttpURLConnection.HTTP_TOO_MANY_REQUESTS -> "Se ha alcanzado el límite de uso. Inténtalo más tarde."
                        HttpURLConnection.HTTP_UNAVAILABLE, HttpURLConnection.HTTP_BAD_GATEWAY, HttpURLConnection.HTTP_GATEWAY_TIMEOUT ->
                            "El servicio de IA no está disponible temporalmente."
                        else -> message.ifBlank { "El backend rechazó la solicitud (HTTP $status)." }
                    }
                )
            }

            val accumulated = StringBuilder()
            var eventName = ""
            val data = StringBuilder()
            var completed = false
            var streamError: String? = null

            BufferedReader(InputStreamReader(httpConnection.inputStream, Charsets.UTF_8)).use { reader ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = reader.readLine() ?: break
                    when {
                        line.startsWith("event:") -> eventName = line.substringAfter(':').trim()
                        line.startsWith("data:") -> {
                            if (data.isNotEmpty()) data.append('\n')
                            data.append(line.substringAfter(':').trimStart())
                        }
                        line.isEmpty() -> {
                            if (data.isNotEmpty()) {
                                val event = runCatching { JSONObject(data.toString()) }.getOrNull()
                                when (eventName) {
                                    "delta" -> {
                                        val delta = event?.optString("text").orEmpty()
                                        if (delta.isNotEmpty()) {
                                            accumulated.append(delta)
                                            onTextDelta(delta)
                                        }
                                    }
                                    "done" -> completed = true
                                    "error" -> streamError = event?.optString("message")
                                        ?.takeIf { it.isNotBlank() } ?: "La generación se interrumpió."
                                }
                            }
                            eventName = ""
                            data.clear()
                            if (completed || streamError != null) break
                        }
                    }
                }
            }

            when {
                streamError != null -> AiResult.Unavailable(streamError!!)
                !completed -> AiResult.Unavailable("La conexión terminó antes de completar la respuesta.")
                accumulated.isEmpty() -> AiResult.Unavailable("El modelo no devolvió texto.")
                else -> AiResult.Success(accumulated.toString())
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: java.net.SocketTimeoutException) {
            AiResult.Unavailable("La conexión ha tardado demasiado. Comprueba Internet e inténtalo de nuevo.")
        } catch (_: java.io.IOException) {
            AiResult.Unavailable("Se perdió la conexión con el backend de JARVIS.")
        } catch (_: Exception) {
            AiResult.Unavailable("No se pudo procesar la respuesta del backend.")
        } finally {
            connection?.disconnect()
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 75_000
        const val MAX_MESSAGES = 24
    }
}
