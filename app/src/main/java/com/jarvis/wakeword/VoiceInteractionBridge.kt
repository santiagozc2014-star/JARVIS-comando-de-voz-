package com.jarvis.wakeword

import android.content.Context
import android.content.Intent
import android.service.voice.VoiceInteractionService
import android.util.Log

/**
 * Delivers an in-app activation signal to the system-selected
 * VoiceInteractionService. A true return value means only that the broadcast
 * was dispatched without a synchronous error; it is NOT confirmation that
 * showSession() ran or that a session became visible.
 */
object VoiceInteractionBridge {
    private const val TAG = "VoiceInteractionBridge"

    fun requestSession(context: Context): Boolean {
        val active = try {
            VoiceInteractionService.isActiveService(
                context,
                JarvisVoiceInteractionService.component(context)
            )
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo comprobar el asistente activo", e)
            false
        }
        if (!active) {
            Log.i(TAG, "JARVIS no es el asistente predeterminado; se usará la ruta alternativa")
            return false
        }
        return try {
            context.sendBroadcast(
                Intent(JarvisVoiceInteractionService.ACTION_WAKE_WORD_DETECTED)
                    .setPackage(context.packageName)
            )
            Log.i(TAG, "ACTIVATION_BROADCAST_DISPATCHED: señal enviada; sesión aún no confirmada")
            true
        } catch (e: Exception) {
            Log.e(TAG, "No se pudo enviar la activación al asistente", e)
            false
        }
    }
}
