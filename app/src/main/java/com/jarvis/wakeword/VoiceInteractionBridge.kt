package com.jarvis.wakeword

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.service.voice.VoiceInteractionService
import android.util.Log

/**
 * Sends an ordered, package-scoped signal to the system-selected assistant.
 * The callback confirms that the in-app receiver ran and called showSession(),
 * not that Android created or displayed the session.
 */
object VoiceInteractionBridge {
    private const val TAG = "VoiceInteractionBridge"

    fun requestSession(context: Context, onRequestSubmitted: (Boolean) -> Unit) {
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
            Log.i(TAG, "JARVIS no es el asistente predeterminado; se necesita la ruta alternativa")
            onRequestSubmitted(false)
            return
        }

        try {
            context.sendOrderedBroadcast(
                Intent(JarvisVoiceInteractionService.ACTION_WAKE_WORD_DETECTED)
                    .setPackage(context.packageName),
                null,
                object : BroadcastReceiver() {
                    override fun onReceive(context: Context?, intent: Intent?) {
                        val submitted = resultCode == Activity.RESULT_OK
                        Log.i(
                            TAG,
                            if (submitted) {
                                "SESSION_REQUEST_ACKNOWLEDGED: el servicio ejecutó showSession(); onShow aún no confirmado"
                            } else {
                                "SESSION_REQUEST_NOT_ACKNOWLEDGED: el servicio no confirmó showSession()"
                            }
                        )
                        onRequestSubmitted(submitted)
                    }
                },
                Handler(Looper.getMainLooper()),
                Activity.RESULT_CANCELED,
                null,
                null
            )
        } catch (e: Exception) {
            Log.e(TAG, "No se pudo enviar la activación ordenada al asistente", e)
            onRequestSubmitted(false)
        }
    }
}
