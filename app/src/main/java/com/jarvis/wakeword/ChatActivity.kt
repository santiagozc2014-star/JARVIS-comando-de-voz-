package com.jarvis.wakeword

import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.jarvis.wakeword.ai.AiProvider
import com.jarvis.wakeword.ai.AiResult
import com.jarvis.wakeword.ai.BackendAiProvider
import com.jarvis.wakeword.ai.ConversationMessage
import com.jarvis.wakeword.ai.ConversationRepository
import com.jarvis.wakeword.ai.EncryptedConversationHistoryStore
import com.jarvis.wakeword.ai.NotConfiguredAiProvider
import com.jarvis.wakeword.ai.SessionTokenStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Native conversation screen with opt-in encrypted history and backend streaming. */
class ChatActivity : AppCompatActivity() {
    private lateinit var transcript: LinearLayout
    private lateinit var input: EditText
    private lateinit var scroll: ScrollView
    private lateinit var sendButton: Button
    private lateinit var saveHistoryCheck: CheckBox
    private lateinit var clearHistoryButton: Button
    private lateinit var configureBackendButton: Button

    private val tokenStore by lazy { SessionTokenStore(this) }
    private val provider: AiProvider by lazy {
        if (BuildConfig.JARVIS_BACKEND_URL.isNotBlank()) {
            BackendAiProvider(BuildConfig.JARVIS_BACKEND_URL, tokenStore)
        } else NotConfiguredAiProvider()
    }
    private val conversation by lazy {
        ConversationRepository(provider, EncryptedConversationHistoryStore(this))
    }
    private val memoryPreferences by lazy {
        getSharedPreferences("jarvis_memory", MODE_PRIVATE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_chat)
        transcript = findViewById(R.id.chatTranscript)
        input = findViewById(R.id.chatInput)
        scroll = findViewById(R.id.chatScroll)
        sendButton = findViewById(R.id.chatSendButton)
        saveHistoryCheck = findViewById(R.id.chatSaveHistory)
        clearHistoryButton = findViewById(R.id.chatClearHistory)
        configureBackendButton = findViewById(R.id.chatConfigureBackend)

        val sessionStatus = if (tokenStore.readToken() == null) "pendiente" else "token guardado"
        val status = if (BuildConfig.JARVIS_BACKEND_URL.isBlank()) {
            "Backend no configurado"
        } else "Backend configurado · sesión $sessionStatus"
        findViewById<TextView>(R.id.chatProviderStatus).text = "$status · ${provider.displayName}"

        saveHistoryCheck.isChecked = memoryPreferences.getBoolean(KEY_SAVE_HISTORY, false)
        sendButton.setOnClickListener { sendMessage() }
        configureBackendButton.setOnClickListener { configureBackendSession() }
        saveHistoryCheck.setOnCheckedChangeListener { _, enabled -> setHistoryPersistence(enabled) }
        clearHistoryButton.setOnClickListener { confirmClearHistory() }
        if (saveHistoryCheck.isChecked) setHistoryPersistence(true) else showInitialMessages()
    }

    private fun configureBackendSession() {
        if (BuildConfig.JARVIS_BACKEND_URL.isBlank()) {
            Toast.makeText(this, "Falta configurar JARVIS_BACKEND_URL en la compilación. No introduzcas aquí una clave API.", Toast.LENGTH_LONG).show()
            return
        }
        val tokenInput = EditText(this).apply {
            hint = "Token de sesión de JARVIS"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            maxLines = 1
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 8, 48, 0)
            addView(tokenInput)
            addView(TextView(this@ChatActivity).apply {
                text = "Solo el adulto responsable debe proporcionar el token temporal del backend. Nunca introduzcas una clave API de OpenAI."
                textSize = 12f
                setPadding(0, 12, 0, 0)
            })
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Configurar sesión segura")
            .setView(container)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Guardar token", null)
            .setNeutralButton("Eliminar token", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                try {
                    tokenStore.saveToken(tokenInput.text.toString())
                    findViewById<TextView>(R.id.chatProviderStatus).text =
                        "Backend configurado · token guardado · ${provider.displayName}"
                    Toast.makeText(this, "Token de sesión guardado cifrado.", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                } catch (_: Exception) {
                    tokenInput.error = "El token está vacío o no es válido."
                }
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                tokenStore.clearToken()
                findViewById<TextView>(R.id.chatProviderStatus).text =
                    "Backend configurado · sesión pendiente · ${provider.displayName}"
                Toast.makeText(this, "Token local eliminado.", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun setHistoryPersistence(enabled: Boolean) {
        saveHistoryCheck.isEnabled = false
        lifecycleScope.launch {
            try {
                if (enabled) {
                    conversation.enablePersistence()
                    memoryPreferences.edit().putBoolean(KEY_SAVE_HISTORY, true).apply()
                    renderHistory()
                    Toast.makeText(this@ChatActivity, "Historial local cifrado activado.", Toast.LENGTH_SHORT).show()
                } else {
                    conversation.disablePersistence()
                    memoryPreferences.edit().putBoolean(KEY_SAVE_HISTORY, false).apply()
                    Toast.makeText(this@ChatActivity, "Guardado desactivado; copia local eliminada.", Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {
                saveHistoryCheck.setOnCheckedChangeListener(null)
                saveHistoryCheck.isChecked = !enabled
                saveHistoryCheck.setOnCheckedChangeListener { _, checked -> setHistoryPersistence(checked) }
                Toast.makeText(this@ChatActivity, "No se pudo cambiar la configuración del historial.", Toast.LENGTH_LONG).show()
            } finally {
                saveHistoryCheck.isEnabled = true
            }
        }
    }

    private fun sendMessage() {
        val message = input.text.toString().trim()
        if (message.isEmpty() || !sendButton.isEnabled) return
        addMessage("TÚ", message)
        input.text.clear()
        sendButton.isEnabled = false
        val assistantBubble = addMessage("JARVIS", "Conectando…")
        val partial = StringBuilder()
        lifecycleScope.launch {
            try {
                when (val result = conversation.sendStreaming(message) { delta ->
                    partial.append(delta)
                    runOnUiThread {
                        assistantBubble.text = "JARVIS\n$partial"
                        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
                    }
                }) {
                    is AiResult.Success -> {
                        assistantBubble.text = "JARVIS\n${result.text}"
                        conversation.persistenceWarning?.let {
                            Toast.makeText(this@ChatActivity, it, Toast.LENGTH_LONG).show()
                        }
                    }
                    is AiResult.Unavailable -> {
                        transcript.removeView(assistantBubble)
                        addMessage("SISTEMA", result.reason)
                    }
                }
            } catch (cancelled: CancellationException) {
                transcript.removeView(assistantBubble)
                throw cancelled
            } catch (_: Exception) {
                transcript.removeView(assistantBubble)
                addMessage("SISTEMA", "No se pudo completar la solicitud. Comprueba la conexión e inténtalo de nuevo.")
            } finally {
                sendButton.isEnabled = true
            }
        }
    }

    private fun confirmClearHistory() {
        AlertDialog.Builder(this)
            .setTitle("Borrar historial local")
            .setMessage("Se eliminará el historial guardado en este dispositivo y el contexto de esta sesión. Esta acción no se puede deshacer.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Borrar") { _, _ ->
                lifecycleScope.launch {
                    try {
                        conversation.clearHistory()
                        transcript.removeAllViews()
                        showInitialMessages()
                        Toast.makeText(this@ChatActivity, "Historial local borrado.", Toast.LENGTH_SHORT).show()
                    } catch (_: Exception) {
                        Toast.makeText(this@ChatActivity, "No se pudo borrar el archivo de historial.", Toast.LENGTH_LONG).show()
                    }
                }
            }
            .show()
    }

    private fun renderHistory() {
        transcript.removeAllViews()
        val history = conversation.history()
        if (history.isEmpty()) {
            showInitialMessages()
            return
        }
        history.forEach { message ->
            val sender = when (message.role) {
                ConversationMessage.Role.USER -> "TÚ"
                ConversationMessage.Role.ASSISTANT -> "JARVIS"
            }
            addMessage(sender, message.content)
        }
    }

    private fun showInitialMessages() {
        transcript.removeAllViews()
        addMessage("JARVIS", "Interfaz conversacional inicializada.")
        val status = when {
            BuildConfig.JARVIS_BACKEND_URL.isBlank() ->
                "El backend todavía no está configurado. No se envían mensajes a ningún modelo."
            tokenStore.readToken() == null ->
                "Backend preparado; falta una sesión autorizada. No se envían mensajes hasta configurarla."
            else ->
                "Backend configurado. Las respuestas se generarán mediante el servicio remoto cuando esté disponible."
        }
        addMessage("SISTEMA", status)
    }

    private fun addMessage(sender: String, body: String): TextView {
        val item = TextView(this).apply {
            text = "$sender\n$body"
            textSize = 16f
            setTextColor(getColor(R.color.jarvis_text))
            setPadding(14, 12, 14, 12)
            gravity = Gravity.START
            setBackgroundResource(R.drawable.chat_message_background)
        }
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = 12 }
        transcript.addView(item, params)
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
        return item
    }

    private companion object {
        const val KEY_SAVE_HISTORY = "save_history"
    }
}
