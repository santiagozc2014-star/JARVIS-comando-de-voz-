package com.jarvis.wakeword.ai.siwc

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class SiwcCredentials(
    val clientId: String,
    val email: String,
    val subject: String,
    val idToken: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochSeconds: Long,
    val scopes: Set<String>,
    val planUsageEnabled: Boolean = true
)

class SiwcHostStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "siwc_host_registration",
        Context.MODE_PRIVATE
    )

    @Synchronized
    fun hostId(): String {
        val existing = preferences.getString(KEY_HOST_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = "urn:uuid:${UUID.randomUUID()}"
        check(preferences.edit().putString(KEY_HOST_ID, created).commit()) {
            "No se pudo guardar el identificador local de JARVIS."
        }
        return created
    }

    fun issuedClientId(): String? = preferences.getString(KEY_CLIENT_ID, null)

    fun saveIssuedClientId(clientId: String) {
        require(clientId.isNotBlank() && clientId != "dynamic_agent_client")
        check(preferences.edit().putString(KEY_CLIENT_ID, clientId).commit()) {
            "No se pudo guardar el registro OAuth de JARVIS."
        }
    }

    fun recordAuthorizationOutcome(authenticated: Boolean, permissionsGranted: Boolean) {
        check(
            preferences.edit()
                .putBoolean(KEY_AUTHENTICATED, authenticated)
                .putBoolean(KEY_PERMISSIONS_GRANTED, permissionsGranted)
                .commit()
        ) { "No se pudo guardar el estado de autorización SIWC." }
    }

    fun lastAuthenticationCompleted(): Boolean =
        preferences.getBoolean(KEY_AUTHENTICATED, false)

    fun lastPermissionsGranted(): Boolean =
        preferences.getBoolean(KEY_PERMISSIONS_GRANTED, false)

    fun clearAuthorizationOutcome() {
        check(
            preferences.edit()
                .remove(KEY_AUTHENTICATED)
                .remove(KEY_PERMISSIONS_GRANTED)
                .commit()
        ) { "No se pudo borrar el estado de autorización SIWC." }
    }

    private companion object {
        const val KEY_HOST_ID = "ext_agent_host_id"
        const val KEY_CLIENT_ID = "issued_client_id"
        const val KEY_AUTHENTICATED = "last_authentication_completed"
        const val KEY_PERMISSIONS_GRANTED = "last_permissions_granted"
    }
}

/**
 * OAuth credentials are encrypted with an AES-GCM key held by Android Keystore.
 * Tokens are never placed in preferences, logs, URLs, or source control.
 */
class SiwcCredentialStore(context: Context) {
    private val atomicFile = AtomicFile(
        File(context.applicationContext.filesDir, FILE_NAME)
    )

    fun hasStoredCredentials(): Boolean = atomicFile.baseFile.exists()

    suspend fun read(): SiwcCredentials? = withContext(Dispatchers.IO) {
        val encrypted = try {
            atomicFile.openRead().use { input ->
                if (atomicFile.baseFile.length() > MAX_FILE_BYTES) {
                    throw IllegalStateException("El archivo OAuth supera el tamaño permitido.")
                }
                input.readBytes()
            }
        } catch (_: FileNotFoundException) {
            return@withContext null
        }
        decrypt(encrypted)
    }

    suspend fun write(credentials: SiwcCredentials) = withContext(Dispatchers.IO) {
        require(credentials.clientId.isNotBlank())
        require(credentials.accessToken.isNotBlank())
        require(credentials.refreshToken.isNotBlank())
        val payload = serialize(credentials)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.iv + cipher.doFinal(payload)
        require(encrypted.size <= MAX_FILE_BYTES)

        val output = atomicFile.startWrite()
        try {
            output.write(encrypted)
            atomicFile.finishWrite(output)
        } catch (error: Exception) {
            atomicFile.failWrite(output)
            throw error
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        atomicFile.delete()
    }

    suspend fun disablePlanUsage() {
        val current = read() ?: return
        write(current.copy(planUsageEnabled = false))
    }

    private fun serialize(credentials: SiwcCredentials): ByteArray {
        val scopes = JSONArray()
        credentials.scopes.sorted().forEach(scopes::put)
        return JSONObject()
            .put("version", FORMAT_VERSION)
            .put("client_id", credentials.clientId)
            .put("email", credentials.email)
            .put("subject", credentials.subject)
            .put("id_token", credentials.idToken)
            .put("access_token", credentials.accessToken)
            .put("refresh_token", credentials.refreshToken)
            .put("expires_at", credentials.expiresAtEpochSeconds)
            .put("scopes", scopes)
            .put("plan_usage_enabled", credentials.planUsageEnabled)
            .toString()
            .toByteArray(Charsets.UTF_8)
    }

    private fun decrypt(encrypted: ByteArray): SiwcCredentials {
        if (encrypted.size < IV_BYTES + TAG_BYTES) {
            throw IllegalStateException("El archivo de credenciales está incompleto.")
        }
        val iv = encrypted.copyOfRange(0, IV_BYTES)
        val ciphertext = encrypted.copyOfRange(IV_BYTES, encrypted.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, iv))
        return deserialize(cipher.doFinal(ciphertext))
    }

    private fun deserialize(payload: ByteArray): SiwcCredentials {
        val json = JSONObject(String(payload, Charsets.UTF_8))
        require(json.getInt("version") == FORMAT_VERSION)
        val scopeArray = json.getJSONArray("scopes")
        val scopes = buildSet {
            for (index in 0 until scopeArray.length()) add(scopeArray.getString(index))
        }
        return SiwcCredentials(
            clientId = json.getString("client_id"),
            email = json.optString("email"),
            subject = json.getString("subject"),
            idToken = json.getString("id_token"),
            accessToken = json.getString("access_token"),
            refreshToken = json.getString("refresh_token"),
            expiresAtEpochSeconds = json.getLong("expires_at"),
            scopes = scopes,
            planUsageEnabled = json.optBoolean("plan_usage_enabled", true)
        )
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val FILE_NAME = "jarvis_siwc_credentials.enc"
        const val KEY_ALIAS = "com.jarvis.wakeword.siwc.credentials"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val TAG_BYTES = TAG_BITS / 8
        const val MAX_FILE_BYTES = 64 * 1024
        const val FORMAT_VERSION = 1
    }
}
