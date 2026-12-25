# Estado de implementación del MVP JARVIS

## Línea base y rama

- Repositorio: `santiagozc2014-star/JARVIS-comando-de-voz-`
- Rama de trabajo: `codex/jarvis-mvp-conversation`
- Commit de referencia: `5f15ab2b4fa6386b70217595f3330f70896b4863`
- Dispositivo objetivo: Samsung Galaxy A30s SM-A307G, Android 11 / API 30.
- No se han modificado `main` ni `jarvis/rebuild-android-project`.

## Funcionalidades implementadas en la rama

### Voz de entrada y activación

- La detección «Hey JARVIS» abre la interfaz nativa de JARVIS mediante la sesión del asistente o la notificación controlada por el usuario.
- La transcripción de una orden utiliza el servicio de reconocimiento de Android con idioma solicitado `es-ES`.
- Se muestra una explicación de privacidad antes de iniciar el reconocimiento; el motor configurado en Android podría procesar audio remotamente.
- Se gestiona el permiso de micrófono, la cancelación y la liberación de `SpeechRecognizer`.

### Voz de salida (TTS)

- Nuevo `JarvisTextToSpeechController` basado en Android `TextToSpeech`.
- Prefiere `es-ES`, comprueba las voces instaladas y admite una variante española disponible como alternativa.
- Maneja inicialización, errores, finalización, cancelación y `shutdown()`.
- La lectura es exclusivamente manual mediante «Leer respuesta»; no se inicia al recibir mensajes ni al abrir la pantalla.
- La nueva lectura sustituye a la anterior; hay control de parada y se detiene al abandonar la pantalla.
- El texto permanece disponible aunque no exista una voz española instalada.

### Historial y memoria local

- El historial conversacional sigue siendo opt-in y se cifra con AES-GCM; la clave se conserva en Android Keystore.
- El formato del historial incorpora magic/version y mantiene lectura compatible con el formato anterior.
- `ConversationRepository` serializa envíos, carga, borrado y persistencia con `Mutex`; publica snapshots inmutables y limita el contexto enviado al proveedor a 40 mensajes.
- El almacenamiento conserva como máximo 500 mensajes y rechaza entradas de usuario mayores de 8.000 caracteres.
- `MemoryRepository` y `EncryptedMemoryStore` se reutilizan; mantienen AES-GCM, Android Keystore y escrituras atómicas.
- Se evita crear recuerdos duplicados por título/contenido normalizados y se rechazan IDs duplicados al restaurar.
- La pantalla de memoria permite buscar, crear, editar, borrar entradas individuales y borrar toda la memoria.
- Al enviar una entrada, JARVIS busca hasta tres recuerdos relevantes y muestra un contexto local de máximo 1.800 caracteres. Este contexto es solo una vista local: no se añade a la solicitud del proveedor ni se transmite a servidores.
- No se guarda ningún recuerdo automáticamente.

### Estabilidad e interfaz

- `SiwcResponsesAiProvider` se integra detrás de `AiProvider`, con `NotConfiguredAiProvider` como fallback cuando no existe autorización válida o faltan scopes.
- La conexión permanece desactivada hasta la autorización explícita desde JARVIS.
- No se generan respuestas ficticias ni se envían mensajes si faltan `chatgpt.tokens.use.direct` y `resource.invoke`.
- Se actualiza la declaración de visibilidad de paquetes para descubrir servicios TTS en Android 11.
- README y aviso de privacidad describen las capacidades y límites actuales.

## Proveedor de IA y alternativas oficiales

No existe una alternativa de OpenAI que permita realizar solicitudes de IA desde esta aplicación Android sin una autorización o credencial de proveedor.

- **Sign in with ChatGPT (OSS):** es la ruta oficial sin API key convencional ni client secret. Requiere consentimiento del usuario para los scopes Responses API y que la autorización resulte elegible. La guía rápida menciona usuarios Plus/Pro elegibles; el Help Center también indica que las herramientas OSS compatibles pueden estar disponibles para todos los usuarios. La elegibilidad efectiva debe comprobarse mediante los scopes concedidos y la respuesta del servicio, no inferirse solo por el inicio de sesión.
- **OpenAI API key:** es un secreto y no puede incluirse en el APK ni en el repositorio. No se implementa.
- **Workload identity federation:** está pensada para cargas de trabajo con proveedor de identidad y configuración de servicio; no ofrece una credencial gratuita, autónoma y lista para una app Android local sin infraestructura.
- **Abrir la app ChatGPT:** no constituye una API oficial para enviar prompts y recuperar respuestas desde JARVIS.

No se ha iniciado sesión, solicitado consentimiento ni comprobado elegibilidad mediante una solicitud real. El proveedor sigue desconectado hasta que exista una vía autorizada y verificable que no requiera pagos ni exponer secretos.

## Pruebas añadidas

- Selección de idioma español TTS.
- Formateo y límites del contexto de memoria local.
- Prevención de recuerdos duplicados al crear y editar.
- Serialización de envíos concurrentes y límite de contexto del proveedor.
- Se conservan las pruebas existentes de memoria, historial y reconocimiento de voz.

## Verificación pendiente

El entorno de trabajo dispone de Java 21 y Kotlin compiler, pero no de Gradle, Android SDK, SDK Manager ni ADB. Por ello no se han ejecutado:

- `gradle :app:lintDebug`
- `gradle :app:testDebugUnitTest`
- `gradle :app:assembleDebug`
- Pruebas instrumentadas de TTS/Keystore/SpeechRecognizer.
- Instalación ni validación física en el Galaxy A30s.

No se declara ningún build ni test como superado. El workflow actual de GitHub Actions se dispara por push a la rama base o manualmente; no se ha ejecutado en esta rama de trabajo.

## Límites restantes

- La conversación inteligente real sigue bloqueada: `NotConfiguredAiProvider` no genera respuestas.
- No se ha verificado el comportamiento de voz en un motor TTS real ni el funcionamiento de `es-ES` en el teléfono.
- El reconocimiento de voz depende del servicio configurado en Android y de su disponibilidad.
- No se ha validado la recuperación física de Android Keystore después de restauración, reinstalación o cambio de dispositivo.
- La validación final de «Hey JARVIS» requiere el dispositivo real y sus ajustes de batería/permisos.



## Actualización 25-12-2026 — Sign in with ChatGPT OSS para Android

Se ha preparado una implementación nativa Kotlin del flujo SIWC OSS en `ai/siwc` y un proveedor `SiwcResponsesAiProvider` detrás de la interfaz `AiProvider`.

- La conexión está desactivada por defecto y solo empieza desde el botón de JARVIS con confirmación explícita.
- Implementa registro dinámico, host ID UUIDv4 persistente, Authorization Code + PKCE, state, nonce, callback loopback, intercambio de tokens y validación ID token/JWKS RS256.
- Los tokens se cifran con AES-GCM y Android Keystore; se implementan renovación serializada y revocación.
- El proveedor solo admite inferencia si el token concede `chatgpt.tokens.use.direct` y `resource.invoke`; si no, usa `NotConfiguredAiProvider`.
- La inferencia utiliza únicamente Responses API pública, con `store=false`, `stream=true`, contexto explícito y modelo visible de la cuenta.
- La reautorización exige coincidencia exacta del `sub` con la identidad previamente validada; un cambio de identidad no sustituye credenciales.
- Solo `HTTP 403 + subscription_sharing_user_not_eligible` deshabilita el uso del plan. Otros 403 conservan las credenciales válidas.
- El estado de JARVIS distingue autenticación, scopes, validez/renovación de sesión y disponibilidad de inferencia comprobada.
- Errores explícitos de refresh token inválido invalidan la sesión; fallos transitorios o de política conservan las credenciales. La revocación se confirma por código HTTP 2xx, no por un campo JSON no documentado.
- El aviso de conexión explica que se envían el mensaje actual y hasta 40 mensajes previos, pero no la memoria local. También advierte del uso de cuota y del posible consumo de créditos si la cuenta ya lo permite.
- No se ha iniciado OAuth, no se han obtenido tokens, no se ha verificado elegibilidad y no se ha enviado inferencia.
- La documentación OpenAI no certifica expresamente Android nativo; el protocolo se ha adaptado con APIs estándar. El callback loopback y la supervivencia del proceso requieren validación física.
- No se ha ejecutado Gradle, Lint, JUnit ni APK build en esta rama. No hay validación en el Samsung Galaxy A30s.

Se añadieron pruebas unitarias para identidad, clasificación de elegibilidad 403, errores de renovación, éxito HTTP de revocación y separación de estados de conexión. No se han ejecutado aún Gradle, Lint ni JUnit. Consultar `docs/OAUTH_IMPLEMENTATION_BLOCKER.md` para el alcance, limitaciones oficiales, privacidad y checklist de validación.
