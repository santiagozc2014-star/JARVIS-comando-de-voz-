package com.jarvis.wakeword

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.jarvis.wakeword.ai.AiResult
import com.jarvis.wakeword.ai.ConversationMessage
import com.jarvis.wakeword.ai.ConversationRepository
import com.jarvis.wakeword.ai.EncryptedConversationHistoryStore
import com.jarvis.wakeword.ai.NotConfiguredAiProvider
import com.jarvis.wakeword.memory.EncryptedMemoryStore
import com.jarvis.wakeword.memory.MemoryContextFormatter
import com.jarvis.wakeword.memory.MemoryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Native conversation screen with opt-in, encrypted local history and
 * user-triggered, one-shot Android speech recognition.
 */
class ChatActivity : AppCompatActivity() {

    private lateinit var transcript: LinearLayout
    private lateinit var input: EditText
    private lateinit var scroll: ScrollView
    private lateinit var sendButton: Button
    private lateinit var micButton: Button
    private lateinit var voiceStatus: TextView
    private lateinit var saveHistoryCheck: CheckBox
    private lateinit var clearHistoryButton: Button
    private lateinit var readResponseButton: Button
    private lateinit var stopSpeechButton: Button
    private lateinit var speechStatus: TextView
    private lateinit var memoryContextStatus: TextView

    private var voiceInputController: VoiceInputController? = null
    private var isSending = false
    private var ttsReady = false
    private var lastAssistantResponse: String = ""
    private var ttsController: JarvisTextToSpeechController? = null
    private val conversation by lazy {
        ConversationRepository(
            NotConfiguredAiProvider(),
            EncryptedConversationHistoryStore(this)
        )
    }

    private val memoryRepository by lazy { MemoryRepository(EncryptedMemoryStore(applicationContext)) }

    private val memoryPreferences by lazy {
        getSharedPreferences("jarvis_memory", MODE_PRIVATE)
    }

    private val requestMicrophonePermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startVoiceRecognition()
        } else {
            voiceStatus.text = "Permiso de micrófono denegado."
            Toast.makeText(this, "JARVIS necesita permiso de micrófono para transcribir una orden.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_chat)

        transcript = findViewById(R.id.chatTranscript)
        input = findViewById(R.id.chatInput)
        scroll = findViewById(R.id.chatScroll)
        sendButton = findViewById(R.id.chatSendButton)
        micButton = findViewById(R.id.chatMicButton)
        voiceStatus = findViewById(R.id.chatVoiceStatus)
        saveHistoryCheck = findViewById(R.id.chatSaveHistory)
        clearHistoryButton = findViewById(R.id.chatClearHistory)
        readResponseButton = findViewById(R.id.chatReadResponse)
        stopSpeechButton = findViewById(R.id.chatStopSpeech)
        speechStatus = findViewById(R.id.chatSpeechStatus)
        memoryContextStatus = findViewById(R.id.chatMemoryContextStatus)

        findViewById<TextView>(R.id.chatProviderStatus).text =
            "Proveedor: ${conversation.providerName} · No conectado"

        saveHistoryCheck.isChecked =
            memoryPreferences.getBoolean(KEY_SAVE_HISTORY, false)

        sendButton.setOnClickListener { sendMessage() }
        readResponseButton.isEnabled = false
        stopSpeechButton.isEnabled = false
        readResponseButton.setOnClickListener {
            val response = lastAssistantResponse
            if (response.isNotBlank() && ttsReady) {
                if (ttsController?.speak(response) != true) speechStatus.text = "No se pudo iniciar la lectura."
            } else {
                speechStatus.text = "Todavía no hay una respuesta de JARVIS disponible para leer."
            }
        }
        stopSpeechButton.setOnClickListener { ttsController?.stop() }
        ttsController = JarvisTextToSpeechController(applicationContext, object : JarvisTextToSpeechController.Listener {
            override fun onReady(languageTag: String) {
                ttsReady = true
                speechStatus.text = "Voz disponible ($languageTag). La lectura es manual."
                readResponseButton.isEnabled = lastAssistantResponse.isNotBlank()
            }
            override fun onUnavailable(reason: String) {
                ttsReady = false
                speechStatus.text = reason
                readResponseButton.isEnabled = false
            }
            override fun onStarted() {
                speechStatus.text = "Leyendo respuesta…"
                stopSpeechButton.isEnabled = true
            }
            override fun onCompleted() {
                speechStatus.text = "Lectura completada."
                stopSpeechButton.isEnabled = false
            }
            override fun onStopped() {
                speechStatus.text = "Lectura detenida."
                stopSpeechButton.isEnabled = false
            }
            override fun onError(reason: String) {
                speechStatus.text = reason
                stopSpeechButton.isEnabled = false
            }
        })
        micButton.setOnClickListener {
            if (voiceInputController?.isListening == true) {
                stopVoiceRecognition()
            } else {
                requestVoiceInput()
            }
        }
        saveHistoryCheck.setOnCheckedChangeListener { _, enabled ->
            setHistoryPersistence(enabled)
        }
        clearHistoryButton.setOnClickListener { confirmClearHistory() }

        if (saveHistoryCheck.isChecked) {
            setHistoryPersistence(true)
        } else {
            showInitialMessages()
        }

        if (intent.getBooleanExtra(EXTRA_START_VOICE_INPUT, false)) {
            // Wait until the native conversation screen is visible before
            // asking the user to begin a one-shot recognition session.
            window.decorView.post { requestVoiceInput() }
        }
    }

    private fun requestVoiceInput() {
        if (!VoiceInputController.isRecognitionAvailable(this)) {
            voiceStatus.text = "No hay servicio de reconocimiento disponible."
            Toast.makeText(this, "Configura un servicio de reconocimiento de voz en Android.", Toast.LENGTH_LONG).show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Privacidad del reconocimiento de voz")
            .setMessage(
                "JARVIS utilizará el servicio de reconocimiento configurado en Android para transcribir esta orden en español. " +
                    "Según el servicio y sus ajustes, el audio podría procesarse en servidores remotos. " +
                    "Esta aplicación no puede garantizar el reconocimiento sin conexión. " +
                    "La escucha solo comenzará cuando pulses Continuar."
            )
            .setNegativeButton("Cancelar") { _, _ ->
                voiceStatus.text = "Reconocimiento de voz cancelado."
            }
            .setPositiveButton("Continuar") { _, _ ->
                val permissionGranted = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED

                if (permissionGranted) {
                    startVoiceRecognition()
                } else {
                    requestMicrophonePermission.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
            .show()
    }

    private fun startVoiceRecognition() {
        if (!VoiceInputController.isRecognitionAvailable(this)) {
            voiceStatus.text = "El servicio de reconocimiento dejó de estar disponible."
            return
        }

        stopVoiceRecognition(updateStatus = false)
        val controller = VoiceInputController(this, object : VoiceInputController.Listener {
            override fun onStatus(message: String) {
                voiceStatus.text = message
                micButton.text = "Cancelar escucha"
            }

            override fun onResult(text: String) {
                voiceInputController = null
                voiceStatus.text = "Transcripción recibida."
                input.setText(text)
                input.setSelection(input.text.length)
                sendMessage()
            }

            override fun onError(message: String) {
                voiceInputController = null
                voiceStatus.text = message
                micButton.text = "Hablar"
            }
        })
        voiceInputController = controller

        if (!controller.start()) {
            voiceInputController = null
            micButton.text = "Hablar"
        }
    }

    private fun stopVoiceRecognition(updateStatus: Boolean = true) {
        voiceInputController?.release()
        voiceInputController = null
        micButton.text = "Hablar"
        if (updateStatus) voiceStatus.text = "Reconocimiento detenido."
    }

    private fun setHistoryPersistence(enabled: Boolean) {
        saveHistoryCheck.isEnabled = false
        lifecycleScope.launch {
            try {
                if (enabled) {
                    conversation.enablePersistence()
                    memoryPreferences.edit().putBoolean(KEY_SAVE_HISTORY, true).apply()
                    renderHistory()
                    Toast.makeText(
                        this@ChatActivity,
                        "Historial local cifrado activado.",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    conversation.disablePersistence()
                    memoryPreferences.edit().putBoolean(KEY_SAVE_HISTORY, false).apply()
                    Toast.makeText(
                        this@ChatActivity,
                        "Guardado desactivado; copia local eliminada.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (_: Exception) {
                saveHistoryCheck.setOnCheckedChangeListener(null)
                saveHistoryCheck.isChecked = !enabled
                saveHistoryCheck.setOnCheckedChangeListener { _, checked ->
                    setHistoryPersistence(checked)
                }
                Toast.makeText(
                    this@ChatActivity,
                    "No se pudo cambiar la configuración del historial.",
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                saveHistoryCheck.isEnabled = true
            }
        }
    }

    private fun sendMessage() {
        val message = input.text.toString().trim()
        if (message.isEmpty() || isSending) return

        addMessage("TÚ", message)
        input.text.clear()
        isSending = true
        sendButton.isEnabled = false
        micButton.isEnabled = false

        lifecycleScope.launch {
            try {
                val localContext = try {
                    MemoryContextFormatter.format(memoryRepository.search(message, limit = MemoryContextFormatter.MAX_ITEMS))
                } catch (_: Exception) {
                    ""
                }
                memoryContextStatus.text = if (localContext.isBlank()) {
                    "Memoria local: sin coincidencias. Ningún recuerdo se envía a servidores."
                } else {
                    "Contexto local relacionado (solo en este dispositivo):\n$localContext\nNo se ha enviado a ningún servidor."
                }
                when (val result = conversation.send(message)) {
                    is AiResult.Success -> {
                        lastAssistantResponse = result.text
                        readResponseButton.isEnabled = ttsReady && lastAssistantResponse.isNotBlank()
                        addMessage("JARVIS", result.text)
                        conversation.persistenceWarning?.let {
                            Toast.makeText(this@ChatActivity, it, Toast.LENGTH_LONG).show()
                        }
                    }
                    is AiResult.Unavailable -> addMessage("SISTEMA", result.reason)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                addMessage("SISTEMA", "No se pudo procesar el mensaje. No se ha confirmado ninguna conexión.")
            } finally {
                isSending = false
                sendButton.isEnabled = true
                micButton.isEnabled = true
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
                        Toast.makeText(
                            this@ChatActivity,
                            "Historial local borrado.",
                            Toast.LENGTH_SHORT
                        ).show()
                    } catch (_: Exception) {
                        Toast.makeText(
                            this@ChatActivity,
                            "No se pudo borrar el archivo de historial.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            .show()
    }

    private fun renderHistory() {
        transcript.removeAllViews()
        val history = conversation.history()
        lastAssistantResponse = history.lastOrNull { it.role == ConversationMessage.Role.ASSISTANT }?.content.orEmpty()
        readResponseButton.isEnabled = ttsReady && lastAssistantResponse.isNotBlank()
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
        lastAssistantResponse = ""
        readResponseButton.isEnabled = false
        transcript.removeAllViews()
        addMessage("JARVIS", "Interfaz conversacional inicializada.")
        addMessage(
            "SISTEMA",
            "El reconocimiento de voz en español está disponible mediante el servicio configurado en Android. " +
                "La conexión de inteligencia artificial todavía no está autorizada ni configurada."
        )
    }

    private fun addMessage(sender: String, body: String) {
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
    }

    override fun onStop() {
        stopVoiceRecognition(updateStatus = false)
        ttsController?.stop()
        speechStatus.text = "Lectura detenida al salir de la pantalla."
        stopSpeechButton.isEnabled = false
        super.onStop()
    }

    override fun onDestroy() {
        stopVoiceRecognition(updateStatus = false)
        ttsController?.shutdown()
        ttsController = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_START_VOICE_INPUT = "com.jarvis.wakeword.START_VOICE_INPUT"
        private const val KEY_SAVE_HISTORY = "save_history"
    }
}
