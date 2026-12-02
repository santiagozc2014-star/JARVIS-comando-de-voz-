package com.jarvis.wakeword

import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.util.Log

/**
 * Handoff from an Android-owned assistant session to the selected destination.
 *
 * startAssistantActivity() is the appropriate API for launching the external
 * ChatGPT app from an assistant session. It submits a system-managed launch
 * request; Android 11 provides no callback here proving that a third-party
 * package became visible or entered its own voice mode.
 */
class JarvisVoiceInteractionSession(context: JarvisVoiceInteractionSessionService) :
    VoiceInteractionSession(context) {

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        Log.i(TAG, "VOICE_SESSION_ON_SHOW: Android invocó el callback de sesión; la UI de sesión está desactivada")
        setUiEnabled(false)

        val chatGptIntent = getContext().packageManager
            .getLaunchIntentForPackage(CHATGPT_PACKAGE)
        val primaryTarget = chatGptIntent ?: Intent(getContext(), ChatActivity::class.java)
        val fallbackTarget = Intent(getContext(), ChatActivity::class.java)

        try {
            startAssistantActivity(primaryTarget)
            Log.i(
                TAG,
                if (chatGptIntent != null) {
                    "ASSISTANT_ACTIVITY_REQUEST_SUBMITTED: destino ChatGPT; visibilidad no confirmada"
                } else {
                    "ASSISTANT_ACTIVITY_REQUEST_SUBMITTED: destino ChatActivity de JARVIS"
                }
            )
        } catch (primaryError: Exception) {
            Log.e(TAG, "ASSISTANT_ACTIVITY_REQUEST_FAILED: no se pudo solicitar el destino principal", primaryError)
            if (chatGptIntent != null) {
                try {
                    startAssistantActivity(fallbackTarget)
                    Log.i(TAG, "JARVIS_FALLBACK_REQUEST_SUBMITTED: visibilidad no confirmada")
                } catch (fallbackError: Exception) {
                    Log.e(TAG, "JARVIS_FALLBACK_REQUEST_FAILED", fallbackError)
                }
            }
        } finally {
            // The assistant activity is launched in its own system-managed task.
            // Finishing this hidden session does not acknowledge destination
            // visibility or voice-mode activation.
            finish()
        }
    }

    companion object {
        private const val TAG = "JarvisVoiceSession"
        private const val CHATGPT_PACKAGE = "com.openai.chatgpt"
    }
}
