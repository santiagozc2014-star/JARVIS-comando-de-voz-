# Validación de la integración con VoiceInteractionService

## Estado

La integración usa las API oficiales disponibles en Android 11 (API 30). La CI anterior compiló el proyecto y ejecutó Lint y tests unitarios, pero esta rama todavía requiere una ejecución nueva de CI y validación física en el Samsung Galaxy A30s. No se debe declarar validación en dispositivo sin probarlo.

## Qué significan los tres resultados

1. **SESSION_REQUEST_ACKNOWLEDGED**: el receptor interno confirmó que el servicio estaba listo y llamó a showSession(). No confirma que Android haya creado la sesión.
2. **VOICE_SESSION_ON_SHOW**: Android invocó el callback onShow() de la sesión. En esta implementación la UI propia de la sesión está desactivada, por lo que este evento no demuestra que ChatGPT sea visible.
3. **ASSISTANT_ACTIVITY_REQUEST_SUBMITTED**: la sesión llamó a startAssistantActivity() sin excepción. Android 11 no ofrece aquí un callback de finalización para confirmar que la aplicación externa apareció en pantalla. Debe comprobarse visualmente.
4. **Conversación de voz iniciada**: solo se confirma cuando la interfaz de ChatGPT muestra su modo Voz activo y permite conversar. Android no controla este estado dentro de ChatGPT.

No confundir ninguno de estos eventos.

## Preparación

- [ ] Generar un APK release firmado con el keystore estable del proyecto.
- [ ] Comprobar que el certificado coincide con el de la instalación que se pretende actualizar.
- [ ] Si no coincide, detener la prueba de actualización y preparar una instalación paralela con otro applicationId, sin borrar la aplicación actual.
- [ ] Confirmar que ChatGPT está instalado y abre manualmente.
- [ ] Conceder a JARVIS el permiso de micrófono.
- [ ] En ChatGPT, abrir Configuración > Voz y activar **Iniciar con Voz** si se desea que la app intente entrar automáticamente en una conversación nueva o vacía.
- [ ] En JARVIS, comprobar que Android ha concedido ROLE_ASSISTANT.

## Prueba del rol de asistente

1. En JARVIS, pulsar **Establecer JARVIS como asistente**.
2. Elegir JARVIS en el selector del sistema si el usuario desea convertirlo en asistente predeterminado.
3. Volver a JARVIS y comprobar RoleManager.isRoleHeld(RoleManager.ROLE_ASSISTANT).
4. Si el rol no está disponible en One UI, registrar el resultado y no asumir que la integración de asistente está activa.

## Prueba funcional en Galaxy A30s

Realizar cada escenario al menos cinco veces, anotando por separado cada etapa:

| Escenario | Comprobación |
| --- | --- |
| Pantalla encendida, JARVIS seleccionado | Broadcast, callback onShow, petición a ChatGPT y visibilidad real |
| Pantalla bloqueada | Registrar si la sesión se muestra; no asumir soporte Keyguard |
| Pantalla apagada | Registrar comportamiento del sistema y restricciones Samsung |
| JARVIS no seleccionado | Se utiliza la ruta alternativa de apertura |
| ChatGPT no instalado | Se solicita abrir ChatActivity de JARVIS |
| JARVIS detenido antes de procesar detección pendiente | La apertura pendiente se cancela |
| Permiso de micrófono denegado | La escucha no debe iniciarse |
| ChatGPT con Iniciar con Voz desactivado | La app puede abrirse sin entrar en modo Voz |
| ChatGPT con Iniciar con Voz activado | Comprobar si la versión instalada inicia Voz al abrir un chat nuevo o vacío |

## APIs: elección correcta

- VoiceInteractionService.showSession() solicita al framework que muestre la sesión.
- VoiceInteractionSessionService.onNewSession() crea la instancia de sesión que solicita Android.
- VoiceInteractionSession.onShow() confirma que el framework ha mostrado la sesión.
- startAssistantActivity() es la vía preferida para solicitar la apertura de una Activity desde una sesión de asistente. Está disponible desde API 26.
- startVoiceActivity() crea una tarea de interacción por voz con CATEGORY_VOICE y soporte de VoiceInteractor. No es un comando para activar el modo Voz de una aplicación de terceros.
- RoleManager.ROLE_ASSISTANT permite solicitar y comprobar el rol desde API 29; la concesión requiere acción del usuario.

No activar supportsAssist ni solicitar capturas/contexto de otras aplicaciones sin una necesidad funcional y consentimiento explícito. La activación «Hey JARVIS» no necesita leer el contenido de la aplicación en primer plano.

## ChatGPT: límite de integración

La app Android de ChatGPT documenta la opción **Iniciar con Voz** en Configuración > Voz. Cuando está activada, Voz se inicia automáticamente al abrir ChatGPT en una conversación nueva o vacía.

No se ha identificado una API pública documentada de Android que permita a una aplicación externa ordenar a ChatGPT que active directamente su modo Voz o confirmar que este se ha iniciado. JARVIS puede solicitar abrir ChatGPT; el inicio efectivo de Voz depende de la aplicación oficial, su configuración, permisos y estado.

## Diagnóstico Logcat

Filtrar por:
- JarvisVoiceInteraction
- JarvisVoiceSession
- VoiceInteractionBridge
- WakeWordService

Eventos:
- SESSION_REQUEST_ACKNOWLEDGED: el servicio recibió la activación y llamó a showSession().
- VOICE_SESSION_ON_SHOW: Android invocó onShow(); la interfaz de la sesión está desactivada.
- ASSISTANT_ACTIVITY_REQUEST_SUBMITTED: llamada a startAssistantActivity() completada sin excepción; no confirma visibilidad.
- ASSISTANT_ACTIVITY_REQUEST_FAILED: excepción al solicitar la Activity.
- JARVIS_FALLBACK_REQUEST_SUBMITTED: solicitud alternativa a ChatActivity; no confirma visibilidad.

La visibilidad de ChatGPT y el inicio de Voz deben comprobarse en pantalla. No registrar audio, mensajes privados ni tokens.

## Criterios de aceptación

1. Android permite seleccionar JARVIS como asistente predeterminado.
2. El servicio recibe onReady() y showSession() se ejecuta tras una detección.
3. La sesión recibe onShow().
4. La sesión solicita ChatGPT mediante startAssistantActivity().
5. La aparición real de ChatGPT se confirma visualmente en el teléfono.
6. El modo Voz se comprueba por separado, con Iniciar con Voz activado y desactivado.
7. La notificación de recuperación permanece disponible si Android no muestra la interfaz.
8. Se repiten las pruebas con pantalla encendida, bloqueada y apagada.

Registrar versión Android, One UI, JARVIS, versión de ChatGPT, huella del certificado, fecha y resultados. No registrar audio, mensajes privados ni tokens.
