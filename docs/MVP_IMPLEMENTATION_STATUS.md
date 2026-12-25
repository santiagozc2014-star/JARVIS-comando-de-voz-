# Estado de implementación del MVP

## Línea base y alcance de este cambio

- Base: `5f15ab2b4fa6386b70217595f3330f70896b4863`
- Rama de trabajo: `codex/jarvis-mvp-conversation`
- Compatibilidad prioritaria: Samsung Galaxy A30s, Android 11 / API 30.
- Alcance de este cambio: fases 1 y 2 (flujo de activación y reconocimiento de voz de una sola orden).

## Implementado en código

1. La sesión nativa del asistente solicita abrir `ChatActivity`, no la aplicación ChatGPT.
2. La notificación de detección abre `ChatActivity` y solicita comenzar el reconocimiento tras mostrar el aviso de privacidad.
3. Si JARVIS no es el asistente predeterminado, el servicio conserva la notificación como mecanismo de apertura controlado por el usuario; ya no intenta abrir otra aplicación como sustituto.
4. Se añade un controlador de `SpeechRecognizer` de una sola ejecución, idioma solicitado `es-ES`, comprobación de disponibilidad, cancelación y liberación mediante `destroy()`.
5. La interfaz explica que el servicio de reconocimiento configurado en Android podría procesar audio remotamente. No se asume disponibilidad offline.
6. Se añade la consulta de paquete requerida para descubrir `android.speech.RecognitionService` con `targetSdk 30`.
7. Se añaden pruebas unitarias puras para la selección de transcripción y mensajes de error del reconocimiento.

## Proveedor de IA: detenido antes de autorización

La documentación oficial actual de Sign in with ChatGPT describe un flujo OSS de registro dinámico sin API key convencional ni client secret. Sin embargo, para usar el plan ChatGPT deben solicitarse permisos Responses API separados y el titular de la cuenta debe autorizarlos expresamente. La elegibilidad del plan también debe comprobarse. Esta autorización no se ha iniciado ni concedido.

Por instrucción del proyecto, no se implementa ni activa el flujo de autorización hasta recibir aprobación expresa. El proveedor activo sigue siendo `NotConfiguredAiProvider`; no se simulan respuestas de IA ni se envían mensajes a un servicio remoto desde el proveedor de JARVIS.

Referencia: https://developers.openai.com/siwc/token-sharing-open-source/

## Pendiente antes de seguir

- Autorización explícita para implementar el flujo OSS de Sign in with ChatGPT (sin compartir tokens ni contraseñas en el chat).
- Proveedor de IA real y prueba de una solicitud autenticada.
- Síntesis de voz TTS en español.
- Contexto y selección explícita de recuerdos para el proveedor.
- Sincronización/serialización de `ConversationRepository` y pruebas de concurrencia.
- Pruebas automatizadas completas, build Android y validación física en el Galaxy A30s.

## Estado de verificación

Este cambio no se ha compilado ni probado en Android durante su preparación: el entorno actual carece de Gradle y Android SDK, y la conexión GitHub disponible permite lectura/escritura del repositorio pero no ejecutar Gradle. La suite y el build deberán ejecutarse en una CI o entorno Android válido. No se afirma ninguna prueba física.
