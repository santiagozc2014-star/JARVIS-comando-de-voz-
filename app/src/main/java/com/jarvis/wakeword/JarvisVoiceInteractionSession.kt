package com.jarvis.wakeword

import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.util.Log

/**
 * Opens JARVIS's own conversation screen from an Android-owned assistant session.
 * The Activity starts one-shot speech recognition only after showing a disclosure.
 */
class JarvisVoiceInteractionSession(context: JarvisVoiceInteractionSessionService) :
    VoiceInteractionSession(context) {

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        setUiEnabled(false)

        val target = Intent(getContext(), ChatActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(ChatActivity.EXTRA_START_VOICE_INPUT, true)
        }

        try {
            startAssistantActivity(target)
            Log.i(TAG, "Solicitud de apertura de la conversación nativa enviada")
        } catch (assistantLaunchError: Exception) {
            Log.w(TAG, "startAssistantActivity falló; probando startVoiceActivity", assistantLaunchError)
            try {
                startVoiceActivity(target)
                Log.i(TAG, "Solicitud alternativa startVoiceActivity enviada")
            } catch (voiceLaunchError: Exception) {
                Log.e(TAG, "No se pudo abrir la conversación nativa desde la sesión", voiceLaunchError)
            }
        } finally {
            // The detection notification remains available as a user-controlled
            // fallback if Android declines both assistant-originated launches.
            finish()
        }
    }

    companion object {
        private const val TAG = "JarvisVoiceSession"
    }
}
