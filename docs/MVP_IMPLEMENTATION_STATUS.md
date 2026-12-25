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

## OAuth de Sign in with ChatGPT: bloqueado por elegibilidad

Se inspeccionó la implementación actual: `ChatActivity` instancia `NotConfiguredAiProvider`, cuyo contrato devuelve `AiResult.Unavailable` sin enviar mensajes a ningún servicio remoto. No hay integración OAuth ni dependencias OAuth en la rama.

La documentación oficial distingue los scopes de identidad (`openid profile email`) de los scopes de uso del plan ChatGPT (`offline_access resource.invoke chatgpt.tokens.use.direct`). Para el segundo caso, la documentación OSS identifica Plus y Pro como planes elegibles. La cuenta disponible para esta sesión figura como Free y no cumple esa condición documentada.

Se aplicó la condición de parada indicada por el usuario: no se implementó el flujo OAuth, no se inició sesión, no se abrió el navegador y no se solicitaron permisos. Tampoco se solicitó ni almacenó ningún secreto o token. El proveedor activo permanece como `NotConfiguredAiProvider`; no se simulan respuestas de IA.

El detalle técnico y los requisitos oficiales para reanudar están en [OAUTH_IMPLEMENTATION_BLOCKER.md](OAUTH_IMPLEMENTATION_BLOCKER.md). No se abre PR porque la integración solicitada no se ha podido completar de forma elegible.

## Pendiente antes de seguir

- Resolver el bloqueo de elegibilidad conforme a las condiciones oficiales, sin compartir credenciales en el chat ni efectuar cambios de plan como parte de esta tarea.
- Solo después, implementar OAuth OSS con consentimiento manual, PKCE, validación OIDC/JWKS, comprobación de scopes, almacenamiento seguro y renovación/revocación de tokens.
- Proveedor de IA real y prueba de una solicitud autenticada.
- Síntesis de voz TTS en español.
- Contexto y selección explícita de recuerdos para el proveedor.
- Sincronización/serialización de `ConversationRepository` y pruebas de concurrencia.
- Pruebas automatizadas completas, build Android y validación física en el Galaxy A30s.

## Estado de verificación

Este cambio documental no se ha compilado ni probado en Android: el entorno actual carece de Gradle y Android SDK, y la conexión GitHub disponible permite lectura/escritura del repositorio pero no ejecutar Gradle. No se han añadido pruebas OAuth porque no se implementó OAuth al aplicarse la condición de parada. No se afirma ninguna prueba superada ni prueba física.

## Referencias oficiales

- https://developers.openai.com/siwc/token-sharing-open-source/
- https://developers.openai.com/siwc/token-sharing-open-source/sign-in
- https://developers.openai.com/siwc/token-sharing-open-source/profiles-and-sessions
- https://developers.openai.com/siwc/quickstart
