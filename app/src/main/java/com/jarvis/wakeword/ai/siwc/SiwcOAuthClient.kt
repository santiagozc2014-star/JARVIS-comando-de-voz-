package com.jarvis.wakeword.ai.siwc

import android.app.Activity
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.math.BigInteger
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.RSAPublicKeySpec
import java.util.Base64
import javax.net.ssl.HttpsURLConnection

sealed class SiwcConnectionResult {
    data class Connected(val email: String) : SiwcConnectionResult()
    data class PermissionsNotGranted(val message: String) : SiwcConnectionResult()
    data object Cancelled : SiwcConnectionResult()
    data class Failed(val message: String) : SiwcConnectionResult()
}

class SiwcSessionException(
    message: String,
    val inferenceAvailability: SiwcInferenceAvailability? = null
) : Exception(message)

/**
 * Native Android implementation of the documented SIWC OSS authorization-code flow.
 * The loopback listener binds only to 127.0.0.1. No browser cookies or private
 * ChatGPT endpoints are used.
 */
class SiwcOAuthClient(context: android.content.Context) {
    private val appContext = context.applicationContext
    private val hostStore = SiwcHostStore(appContext)
    private val credentialStore = SiwcCredentialStore(appContext)
    private val refreshMutex = Mutex()

    fun isConnected(): Boolean = credentialStore.hasStoredCredentials()

    suspend fun loadCredentials(): SiwcCredentials? = credentialStore.read()

    suspend fun connectionSnapshot(
        inferenceAvailability: SiwcInferenceAvailability
    ): SiwcConnectionSnapshot {
        val credentials = credentialStore.read()
            ?: return SiwcConnectionSnapshot(
                authenticated = hostStore.lastAuthenticationCompleted(),
                permissionsGranted = hostStore.lastPermissionsGranted(),
                planUsageEnabled = false,
                sessionValidity = if (
                    hostStore.lastAuthenticationCompleted() &&
                    hostStore.lastPermissionsGranted()
                ) SiwcSessionValidity.EXPIRED else SiwcSessionValidity.NO_SESSION,
                inferenceAvailability = inferenceAvailability
            )
        val now = System.currentTimeMillis() / 1000L
        val sessionValidity = when {
            credentials.expiresAtEpochSeconds > now + TOKEN_REFRESH_SKEW_SECONDS ->
                SiwcSessionValidity.VALID
            credentials.refreshToken.isNotBlank() ->
                SiwcSessionValidity.RENEWAL_REQUIRED
            else -> SiwcSessionValidity.EXPIRED
        }
        return SiwcConnectionSnapshot(
            authenticated = credentials.subject.isNotBlank(),
            permissionsGranted = SiwcScopePolicy.permitsInference(credentials.scopes),
            planUsageEnabled = credentials.planUsageEnabled,
            sessionValidity = sessionValidity,
            inferenceAvailability = inferenceAvailability
        )
    }

    suspend fun connect(activity: Activity): SiwcConnectionResult {
        return try {
            withContext(Dispatchers.IO) {
                val previous = credentialStore.read()
                val savedClientId = hostStore.issuedClientId()
                val server = ServerSocket()
                server.reuseAddress = false
                server.bind(
                    InetSocketAddress(InetAddress.getByName(LOOPBACK_HOST), FIRST_REGISTRATION_PORT),
                    1
                )
                server.soTimeout = CALLBACK_TIMEOUT_MS

                server.use {
                    val redirectUri = "http://$LOOPBACK_HOST:$FIRST_REGISTRATION_PORT$CALLBACK_PATH"
                    val state = randomUrlSafe(32)
                    val nonce = randomUrlSafe(32)
                    val verifier = randomUrlSafe(32)
                    val challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
                        MessageDigest.getInstance("SHA-256")
                            .digest(verifier.toByteArray(StandardCharsets.US_ASCII))
                    )

                    val clientIdForAuthorization = savedClientId ?: DYNAMIC_CLIENT_ID
                    val authorization = Uri.parse(AUTHORIZATION_ENDPOINT).buildUpon()
                        .appendQueryParameter("client_id", clientIdForAuthorization)
                        .appendQueryParameter("ext_agent_host_id", hostStore.hostId())
                        .appendQueryParameter("response_type", "code")
                        .appendQueryParameter("redirect_uri", redirectUri)
                        .appendQueryParameter("scope", SiwcScopePolicy.requestedScopes.joinToString(" "))
                        .appendQueryParameter("resource", API_RESOURCE)
                        .appendQueryParameter("state", state)
                        .appendQueryParameter("nonce", nonce)
                        .appendQueryParameter("code_challenge_method", "S256")
                        .appendQueryParameter("code_challenge", challenge)

                    if (savedClientId == null) {
                        authorization.appendQueryParameter("agent_name_hint", "JARVIS")
                    } else if (previous != null) {
                        authorization.appendQueryParameter("id_token_hint", previous.idToken)
                        if (previous.email.isNotBlank()) {
                            authorization.appendQueryParameter("login_hint", previous.email)
                        }
                    } else {
                        // This explicit user-initiated retry follows a previous sign-in
                        // that did not leave a usable token grant (for example, consent
                        // to plan usage was declined). Ask OpenAI to show consent again.
                        authorization.appendQueryParameter("prompt", "consent")
                    }

                    withContext(Dispatchers.Main) {
                        activity.startActivity(
                            Intent(Intent.ACTION_VIEW, authorization.build())
                        )
                    }

                    val callback = acceptCallback(server)
                    if (!constantTimeEquals(callback.state, state)) {
                        return@withContext SiwcConnectionResult.Failed(
                            "La respuesta OAuth no superó la validación de state."
                        )
                    }
                    if (!callback.issuer.isNullOrBlank() && callback.issuer != ISSUER) {
                        return@withContext SiwcConnectionResult.Failed(
                            "El emisor de la respuesta OAuth no es válido."
                        )
                    }
                    if (!callback.error.isNullOrBlank()) {
                        return@withContext if (callback.error == "access_denied") {
                            SiwcConnectionResult.Cancelled
                        } else {
                            SiwcConnectionResult.Failed(
                                "OpenAI no completó la autorización (${callback.error})."
                            )
                        }
                    }

                    val code = callback.code
                    if (code.isNullOrBlank()) {
                        return@withContext SiwcConnectionResult.Failed(
                            "El callback no contiene un código de autorización."
                        )
                    }

                    val issuedClientId = if (savedClientId == null) {
                        callback.clientId?.takeIf {
                            it.isNotBlank() && it != DYNAMIC_CLIENT_ID
                        } ?: return@withContext SiwcConnectionResult.Failed(
                            "El registro dinámico no devolvió un client_id válido."
                        )
                    } else {
                        if (!callback.clientId.isNullOrBlank() && callback.clientId != savedClientId) {
                            return@withContext SiwcConnectionResult.Failed(
                                "El client_id del callback no coincide con el registro seleccionado."
                            )
                        }
                        savedClientId
                    }

                    // OpenAI requires retaining the issued ID before code exchange.
                    if (savedClientId == null) hostStore.saveIssuedClientId(issuedClientId)

                    val tokenResponse = postForm(
                        TOKEN_ENDPOINT,
                        linkedMapOf(
                            "grant_type" to "authorization_code",
                            "client_id" to issuedClientId,
                            "code" to code,
                            "redirect_uri" to redirectUri,
                            "code_verifier" to verifier,
                            "resource" to API_RESOURCE
                        )
                    ).body

                    val accessToken = tokenResponse.optString("access_token")
                    val idToken = tokenResponse.optString("id_token")
                    val refreshToken = tokenResponse.optString("refresh_token")
                    val grantedScopes = tokenResponse.optString("scope")
                        .split(Regex("\\s+"))
                        .filter { it.isNotBlank() }
                        .toSet()

                    if (tokenResponse.optString("token_type").equals("Bearer", ignoreCase = true).not()) {
                        return@withContext SiwcConnectionResult.Failed(
                            "OpenAI no devolvió un token Bearer válido."
                        )
                    }
                    if (accessToken.isBlank() || idToken.isBlank()) {
                        return@withContext SiwcConnectionResult.Failed(
                            "La respuesta de tokens no contiene las credenciales OIDC requeridas."
                        )
                    }

                    val claims = validateIdToken(idToken, issuedClientId, nonce)
                    val newSubject = claims.getString("sub")
                    if (!SiwcAuthorizationPolicy.sameIdentity(previous?.subject, newSubject)) {
                        return@withContext SiwcConnectionResult.Failed(
                            "La cuenta autorizada no coincide con la identidad guardada en JARVIS. Se han conservado las credenciales anteriores; no se ha sustituido la cuenta."
                        )
                    }
                    hostStore.recordAuthorizationOutcome(
                        authenticated = true,
                        permissionsGranted = SiwcScopePolicy.permitsInference(grantedScopes)
                    )
                    if (!SiwcScopePolicy.permitsInference(grantedScopes)) {
                        return@withContext SiwcConnectionResult.PermissionsNotGranted(
                            "La cuenta se ha autenticado, pero OpenAI no concedió chatgpt.tokens.use.direct y resource.invoke. No se han modificado las credenciales anteriores y la inferencia permanece desactivada."
                        )
                    }
                    if (!SiwcScopePolicy.supportsPersistentSession(grantedScopes) || refreshToken.isBlank()) {
                        return@withContext SiwcConnectionResult.PermissionsNotGranted(
                            "La autorización no incluye los permisos necesarios para mantener una sesión renovable. No se han modificado las credenciales anteriores y JARVIS no activará la inferencia."
                        )
                    }

                    val expiresIn = tokenResponse.optLong("expires_in", 0L)
                    if (expiresIn <= 0L) {
                        return@withContext SiwcConnectionResult.Failed(
                            "OpenAI devolvió una duración de token no válida."
                        )
                    }

                    val email = claims.optString("email")
                    credentialStore.write(
                        SiwcCredentials(
                            clientId = issuedClientId,
                            email = email,
                            subject = newSubject,
                            idToken = idToken,
                            accessToken = accessToken,
                            refreshToken = refreshToken,
                            expiresAtEpochSeconds = System.currentTimeMillis() / 1000L + expiresIn,
                            scopes = grantedScopes
                        )
                    )
                    hostStore.recordAuthorizationOutcome(
                        authenticated = true,
                        permissionsGranted = true
                    )
                    SiwcConnectionResult.Connected(email)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: SocketTimeoutException) {
            SiwcConnectionResult.Failed(
                "El inicio de sesión expiró. No se ha conectado JARVIS; puedes iniciar otro intento manualmente."
            )
        } catch (error: Exception) {
            SiwcConnectionResult.Failed(
                error.message?.take(240) ?: "No se pudo completar la conexión SIWC."
            )
        }
    }

    suspend fun validAccessToken(): String = refreshMutex.withLock {
        val current = credentialStore.read()
            ?: throw SiwcSessionException("JARVIS no tiene una conexión ChatGPT autorizada.")
        if (!current.planUsageEnabled ||
            !SiwcScopePolicy.permitsInference(current.scopes)
        ) {
            throw SiwcSessionException("El permiso de uso del plan ChatGPT no está activo.")
        }

        val now = System.currentTimeMillis() / 1000L
        if (current.expiresAtEpochSeconds > now + TOKEN_REFRESH_SKEW_SECONDS) {
            return@withLock current.accessToken
        }
        if (current.refreshToken.isBlank()) {
            credentialStore.clear()
            throw SiwcSessionException("La sesión ha caducado. Reconecta ChatGPT manualmente desde JARVIS.")
        }

        val refreshed = try {
            postForm(
                TOKEN_ENDPOINT,
                linkedMapOf(
                    "grant_type" to "refresh_token",
                    "client_id" to current.clientId,
                    "refresh_token" to current.refreshToken,
                    "resource" to API_RESOURCE
                )
            ).body
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: SiwcOAuthHttpException) {
            if (SiwcAuthorizationPolicy.invalidatesRefreshToken(error.status, error.errorCode)) {
                credentialStore.clear()
                throw SiwcSessionException(
                    "La sesión renovable ya no es válida. Reconecta ChatGPT manualmente desde JARVIS."
                )
            }
            if (SiwcAuthorizationPolicy.isSubscriptionSharingIneligible(error.status, error.errorCode)) {
                credentialStore.disablePlanUsage()
                throw SiwcSessionException(
                    "OpenAI indica que la cuenta no es elegible para uso del plan. La autenticación y las credenciales se conservan.",
                    SiwcInferenceAvailability.USER_NOT_ELIGIBLE
                )
            }
            throw SiwcSessionException(
                "OpenAI rechazó la renovación (HTTP ${error.status}, ${error.errorCode.ifBlank { "sin código" }}). Se conservaron las credenciales; no se repetirá automáticamente.",
                if (error.status == 403) SiwcInferenceAvailability.POLICY_BLOCKED else null
            )
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw SiwcSessionException(
                "No se pudo renovar la sesión por un fallo de red o servicio. Se conservaron las credenciales; inténtalo más tarde."
            )
        }

        val newAccessToken = refreshed.optString("access_token")
        val newRefreshToken = refreshed.optString("refresh_token")
        val expiresIn = refreshed.optLong("expires_in", 0L)
        if (newAccessToken.isBlank() || newRefreshToken.isBlank() || expiresIn <= 0L) {
            throw SiwcSessionException("La renovación no devolvió un conjunto de tokens válido.")
        }
        val returnedScopes = refreshed.optString("scope")
            .takeIf { it.isNotBlank() }
            ?.split(Regex("\\s+"))
            ?.filter { it.isNotBlank() }
            ?.toSet() ?: current.scopes
        val updated = current.copy(
            accessToken = newAccessToken,
            refreshToken = newRefreshToken,
            expiresAtEpochSeconds = now + expiresIn,
            scopes = returnedScopes,
            planUsageEnabled = current.planUsageEnabled &&
                SiwcScopePolicy.permitsInference(returnedScopes)
        )
        credentialStore.write(updated)
        if (!SiwcScopePolicy.permitsInference(returnedScopes)) {
            throw SiwcSessionException(
                "La sesión se ha renovado, pero OpenAI ya no concede los permisos de inferencia. Las credenciales renovadas se han conservado y JARVIS no enviará solicitudes."
            )
        }
        newAccessToken
    }

    suspend fun disablePlanUsage() {
        credentialStore.disablePlanUsage()
    }

    /**
     * Revokes the renewable session. Local tokens are cleared even if remote
     * revocation cannot be confirmed; the result reports that distinction.
     */
    suspend fun disconnect(): Boolean = withContext(Dispatchers.IO) {
        val current = credentialStore.read()
        if (current == null) {
            hostStore.clearAuthorizationOutcome()
            return@withContext true
        }
        var confirmed = false
        try {
            val configuration = getJson(OIDC_CONFIGURATION)
            val endpoint = configuration.getString("revocation_endpoint")
            require(endpoint.startsWith("https://auth.openai.com/"))
            val response = postForm(
                endpoint,
                linkedMapOf(
                    "token" to current.refreshToken,
                    "token_type_hint" to "refresh_token",
                    "client_id" to current.clientId
                ),
                acceptEmptyBody = true
            )
            confirmed = SiwcAuthorizationPolicy.revocationSucceeded(response.status)
        } catch (_: Exception) {
            confirmed = false
        } finally {
            credentialStore.clear()
            hostStore.clearAuthorizationOutcome()
        }
        confirmed
    }

    private fun validateIdToken(
        idToken: String,
        expectedClientId: String,
        expectedNonce: String
    ): JSONObject {
        val parts = idToken.split(".")
        require(parts.size == 3) { "El ID token tiene un formato no válido." }
        val decoder = Base64.getUrlDecoder()
        val header = JSONObject(String(decoder.decode(parts[0]), Charsets.UTF_8))
        val claims = JSONObject(String(decoder.decode(parts[1]), Charsets.UTF_8))
        require(header.optString("alg") == "RS256") {
            "El algoritmo de firma del ID token no está admitido."
        }
        val keyId = header.optString("kid")
        require(keyId.isNotBlank()) { "El ID token no contiene kid." }

        val configuration = getJson(OIDC_CONFIGURATION)
        require(configuration.getString("issuer") == ISSUER)
        val jwksUri = configuration.getString("jwks_uri")
        require(jwksUri.startsWith("https://auth.openai.com/"))
        val keys = getJson(jwksUri).getJSONArray("keys")
        val jwk = (0 until keys.length())
            .map { keys.getJSONObject(it) }
            .firstOrNull {
                it.optString("kid") == keyId &&
                    it.optString("kty") == "RSA" &&
                    (it.optString("use").isBlank() || it.optString("use") == "sig") &&
                    (it.optString("alg").isBlank() || it.optString("alg") == "RS256")
            }
            ?: throw IllegalArgumentException("No se encontró la clave pública para validar el ID token.")

        val modulus = BigInteger(1, decoder.decode(jwk.getString("n")))
        val exponent = BigInteger(1, decoder.decode(jwk.getString("e")))
        val publicKey = KeyFactory.getInstance("RSA")
            .generatePublic(RSAPublicKeySpec(modulus, exponent))
        val verifier = Signature.getInstance("SHA256withRSA")
        verifier.initVerify(publicKey)
        verifier.update("${parts[0]}.${parts[1]}".toByteArray(StandardCharsets.US_ASCII))
        require(verifier.verify(decoder.decode(parts[2]))) {
            "La firma del ID token no es válida."
        }

        require(claims.optString("iss") == ISSUER) { "El emisor del ID token no es válido." }
        val audience = claims.opt("aud")
        val audienceMatches = when (audience) {
            is String -> audience == expectedClientId
            is org.json.JSONArray -> (0 until audience.length()).any {
                audience.optString(it) == expectedClientId
            }
            else -> false
        }
        require(audienceMatches) { "La audiencia del ID token no coincide con el cliente." }
        if (audience is org.json.JSONArray && audience.length() > 1) {
            require(claims.optString("azp") == expectedClientId) {
                "El authorized party del ID token no coincide con el cliente."
            }
        }
        val now = System.currentTimeMillis() / 1000L
        require(claims.optLong("exp", 0L) > now) { "El ID token ha caducado." }
        val issuedAt = claims.optLong("iat", 0L)
        require(issuedAt > 0L && issuedAt <= now + 60L) { "La fecha de emisión del ID token no es válida." }
        require(claims.optLong("nbf", 0L) <= now) { "El ID token todavía no es válido." }
        require(claims.optString("nonce") == expectedNonce) { "El nonce del ID token no coincide." }
        require(claims.optString("sub").isNotBlank()) { "El ID token no contiene subject." }
        return claims
    }

    private fun acceptCallback(server: ServerSocket): Callback {
        server.accept().use { socket ->
            socket.soTimeout = CALLBACK_TIMEOUT_MS
            val reader = BufferedReader(
                InputStreamReader(socket.getInputStream(), Charsets.UTF_8)
            )
            val requestLine = reader.readLine()
                ?: throw IllegalArgumentException("El callback loopback está vacío.")
            var headerCount = 0
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                headerCount += line.length
                require(headerCount <= MAX_HEADER_CHARS) { "El callback contiene cabeceras demasiado grandes." }
            }

            val parts = requestLine.split(" ")
            if (parts.size < 2 || parts[0] != "GET") {
                writeCallbackResponse(socket, 400, "Solicitud no válida.")
                throw IllegalArgumentException("El callback loopback no es una solicitud GET válida.")
            }
            val callbackUri = Uri.parse("http://$LOOPBACK_HOST${parts[1]}")
            if (callbackUri.path != CALLBACK_PATH) {
                writeCallbackResponse(socket, 404, "Ruta de callback no válida.")
                throw IllegalArgumentException("La ruta del callback no coincide con la registrada.")
            }
            writeCallbackResponse(
                socket,
                200,
                "Autorización recibida. Puedes volver a JARVIS."
            )
            return Callback(
                code = callbackUri.getQueryParameter("code"),
                state = callbackUri.getQueryParameter("state").orEmpty(),
                clientId = callbackUri.getQueryParameter("client_id"),
                error = callbackUri.getQueryParameter("error"),
                issuer = callbackUri.getQueryParameter("iss")
            )
        }
    }

    private fun writeCallbackResponse(socket: Socket, status: Int, message: String) {
        val body = "<!doctype html><html><meta charset=\"utf-8\"><title>JARVIS</title><body><p>$message</p></body></html>"
        val bytes = body.toByteArray(Charsets.UTF_8)
        val reason = if (status == 200) "OK" else if (status == 404) "Not Found" else "Bad Request"
        val headers = "HTTP/1.1 $status $reason\r\n" +
            "Content-Type: text/html; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        socket.getOutputStream().apply {
            write(headers.toByteArray(Charsets.US_ASCII))
            write(bytes)
            flush()
        }
    }

    private data class OAuthHttpResponse(
        val status: Int,
        val body: JSONObject
    )

    private fun postForm(
        endpoint: String,
        fields: Map<String, String>,
        acceptEmptyBody: Boolean = false
    ): OAuthHttpResponse {
        require(endpoint.startsWith("https://auth.openai.com/"))
        val connection = URL(endpoint).openConnection() as HttpsURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = NETWORK_TIMEOUT_MS
        connection.readTimeout = NETWORK_TIMEOUT_MS
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        connection.setRequestProperty("Accept", "application/json")
        val body = fields.entries.joinToString("&") { (key, value) ->
            "${formEncode(key)}=${formEncode(value)}"
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val errorJson = runCatching { JSONObject(responseText) }.getOrNull()
                val code = errorJson?.optString("error").orEmpty()
                val description = errorJson?.optString("error_description").orEmpty()
                throw SiwcOAuthHttpException(status, code, description)
            }
            val json = if (acceptEmptyBody || responseText.isBlank()) {
                JSONObject()
            } else {
                JSONObject(responseText)
            }
            return OAuthHttpResponse(status, json)
        } finally {
            connection.disconnect()
        }
    }

    private fun getJson(endpoint: String): JSONObject {
        require(endpoint.startsWith("https://auth.openai.com/"))
        val connection = URL(endpoint).openConnection() as HttpsURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = NETWORK_TIMEOUT_MS
        connection.readTimeout = NETWORK_TIMEOUT_MS
        try {
            val status = connection.responseCode
            if (status !in 200..299) throw IllegalStateException("OpenAI devolvió HTTP $status.")
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    private fun randomUrlSafe(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        SecureRandom().nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private fun formEncode(value: String): String =
        URLEncoder.encode(value, "UTF-8")

    private fun constantTimeEquals(first: String, second: String): Boolean =
        MessageDigest.isEqual(
            first.toByteArray(StandardCharsets.UTF_8),
            second.toByteArray(StandardCharsets.UTF_8)
        )

    private class SiwcOAuthHttpException(
        val status: Int,
        val errorCode: String,
        description: String
    ) : Exception(
        listOf(errorCode, description).filter { it.isNotBlank() }.joinToString(": ")
            .ifBlank { "OpenAI devolvió HTTP $status." }
    )

    private data class Callback(
        val code: String?,
        val state: String,
        val clientId: String?,
        val error: String?,
        val issuer: String?
    )

    private companion object {
        const val ISSUER = "https://auth.openai.com"
        const val OIDC_CONFIGURATION = "https://auth.openai.com/.well-known/openid-configuration"
        const val AUTHORIZATION_ENDPOINT = "https://auth.openai.com/api/accounts/authorize"
        const val TOKEN_ENDPOINT = "https://auth.openai.com/api/accounts/oauth/token"
        const val API_RESOURCE = "https://api.openai.com/v1"
        const val DYNAMIC_CLIENT_ID = "dynamic_agent_client"
        const val LOOPBACK_HOST = "127.0.0.1"
        const val FIRST_REGISTRATION_PORT = 1455
        const val CALLBACK_PATH = "/auth/callback"
        const val CALLBACK_TIMEOUT_MS = 180_000
        const val NETWORK_TIMEOUT_MS = 20_000
        const val TOKEN_REFRESH_SKEW_SECONDS = 90L
        const val MAX_HEADER_CHARS = 16 * 1024
    }
}
