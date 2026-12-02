package com.jarvis.wakeword

/**
 * Reports only the stage that this process can actually observe.
 * A request being dispatched or submitted does not prove that Android
 * displayed the target app, and app visibility does not prove voice mode began.
 */
enum class LaunchRequestResult(val userMessage: String) {
    SYSTEM_ASSISTANT_SESSION_REQUEST_SUBMITTED("El servicio de asistente ejecutó showSession(). La llamada no confirma que onShow() se haya producido."),
    CHATGPT_REQUESTED("Se solicitó abrir ChatGPT. Que aparezca en pantalla todavía no está confirmado."),
    ASSIST_REQUESTED("Se solicitó abrir el asistente del sistema. La apertura todavía no está confirmada."),
    PLAY_STORE_REQUESTED("Se solicitó abrir Play Store porque ChatGPT no está disponible."),
    FAILED("No se pudo enviar ninguna solicitud de apertura.")
}

internal interface LaunchRequestGateway {
    fun requestAssistant(): Boolean
    fun requestChatGPT(): Boolean
    fun requestPlayStore(): Boolean
}

internal object LaunchRequestPolicy {
    fun execute(gateway: LaunchRequestGateway): LaunchRequestResult {
        if (safeAttempt { gateway.requestChatGPT() }) {
            return LaunchRequestResult.CHATGPT_REQUESTED
        }
        if (safeAttempt { gateway.requestAssistant() }) {
            return LaunchRequestResult.ASSIST_REQUESTED
        }
        if (safeAttempt { gateway.requestPlayStore() }) {
            return LaunchRequestResult.PLAY_STORE_REQUESTED
        }
        return LaunchRequestResult.FAILED
    }

    private inline fun safeAttempt(action: () -> Boolean): Boolean =
        try {
            action()
        } catch (_: Exception) {
            false
        }
}
