# JARVIS Wake Word v2 — Escucha continua y conversación nativa

Aplicación experimental para Samsung Galaxy A30s (Android 11 / API 30) que reconoce localmente «Hey Jarvis».

Esta configuración mantiene `targetSdk 30` para el dispositivo Android 11 probado y la distribución directa del APK. No está preparada para publicarse en Google Play: antes habría que migrar a un nivel API vigente y adaptar permisos y servicio de micrófono, y repetir las pruebas en Android recientes.

## Qué hace esta versión

- Escucha continua mediante un servicio en primer plano y una notificación persistente.
- Detección local con el modelo `HEY_JARVIS` (openWakeWord + ONNX Runtime).
- Vibración corta al detectar la frase.
- La vibración la genera una sola vez la aplicación; el canal de notificación de detección no añade una segunda vibración.
- Si JARVIS está seleccionado como asistente predeterminado, solicita una sesión nativa; en caso contrario, conserva una notificación para abrir la conversación propia de JARVIS.
- Siempre muestra una notificación de detección. Al tocarla se abre la conversación nativa de JARVIS y se solicita reconocimiento de voz tras mostrar un aviso de privacidad.
- Lectura manual de respuestas mediante Android TextToSpeech: prioriza una voz española `es-ES`, detecta variantes instaladas y permite detener la reproducción. No se reproduce nada automáticamente.
- Historial conversacional cifrado y opcional con AES-GCM y clave protegida por Android Keystore; permite activar/desactivar el guardado y borrar la copia local.
- Memoria estructurada local con cifrado, búsqueda, edición y borrado. El contexto relacionado se limita a tres recuerdos y 1.800 caracteres y se muestra solo en el dispositivo; no se transmite a ningún proveedor.
- Control de sensibilidad desde la pantalla.
- WakeLock parcial con límite de seguridad de 6 horas.
- Conexión opcional SIWC OSS con autorización explícita desde JARVIS, tokens cifrados en Android Keystore y proveedor independiente detrás de `AiProvider`.
- Compilación del APK mediante GitHub Actions.
- Verificación criptográfica del APK con `apksigner`, huella del certificado y suma SHA-256 antes de publicar el artefacto.

## Importante: solicitud no equivale a apertura

Android restringe la apertura de actividades desde segundo plano. Desde Android 10, un servicio en primer plano no obtiene por sí solo permiso para interrumpir al usuario abriendo otra aplicación. Además, el sistema puede bloquear una solicitud sin lanzar una excepción.

JARVIS distingue entre una solicitud del sistema y la apertura real de una actividad. Si Android permite iniciar la sesión del asistente, esta solicita abrir `ChatActivity`. Si JARVIS no es el asistente predeterminado o Android bloquea la apertura desde segundo plano, la notificación de detección ofrece una ruta controlada por el usuario hacia la conversación nativa.

Al entrar desde la detección, JARVIS muestra un aviso de privacidad antes de iniciar el reconocimiento de una sola orden. El servicio de reconocimiento configurado en Android puede procesar audio remotamente; no se garantiza funcionamiento sin conexión.

## Uso

1. Abre JARVIS Wake Word y concede el permiso del micrófono.
2. Ajusta la sensibilidad según el entorno.
3. Pulsa **Iniciar escucha continua**.
4. Di «Hey Jarvis».
5. Si Android no abre automáticamente `ChatActivity`, toca la notificación de detección.
6. Lee el aviso de privacidad y pulsa **Continuar** para solicitar una transcripción de una sola orden en español.

En Samsung, configura **Ajustes → Aplicaciones → JARVIS Wake Word → Batería → Sin restricciones** si el sistema detiene el servicio. La escucha continua consume batería y debe permanecer visible mediante su notificación.

## Compilar

En Android Studio o con:

```bash
gradle :app:testDebugUnitTest
gradle :app:assembleDebug
```

El APK de depuración se genera en `app/build/outputs/apk/debug/app-debug.apk`.
La canalización de CI solo publica el APK si el análisis Lint, las pruebas unitarias, la compilación y la verificación de firma terminan correctamente.

La canalización también puede generar un APK **release firmado de forma estable** cuando estén configurados los cuatro secretos de GitHub siguientes: `JARVIS_KEYSTORE_BASE64`, `JARVIS_KEYSTORE_PASSWORD`, `JARVIS_KEY_ALIAS` y `JARVIS_KEY_PASSWORD`. La clave privada se descodifica solo en el entorno temporal del runner y nunca se incluye en el repositorio ni en los artefactos.

La creación y custodia del keystore debe realizarla un adulto responsable. Debe conservarse una copia de seguridad segura fuera de GitHub; perder esa clave impediría publicar futuras actualizaciones compatibles. No compartas contraseñas ni archivos de clave en el chat. Hasta que los cuatro secretos estén configurados, el flujo seguirá produciendo únicamente el APK debug temporal.


**Aviso de instalación:** el APK de depuración de GitHub Actions se firma con una clave temporal del entorno de compilación. No debe tratarse como una actualización instalable garantizada sobre una versión anterior. Para actualizaciones sin desinstalar ni perder datos habrá que configurar una clave de firma estable, custodiada por un adulto responsable, mediante secretos de GitHub. No se debe subir la clave privada al repositorio.

En la revisión del 22-11-2026 se confirmó que el certificado del APK de la ejecución #87 es distinto al del APK de la ejecución #72. Android rechazará el nuevo APK como actualización de aquella instalación. **No desinstales la versión que ya funciona ni instales este APK encima.** Desinstalar puede borrar los datos locales. La clave privada temporal de la ejecución antigua no está disponible; antes de migrar habrá que acordar una instalación segura y conservar los datos que se quieran mantener.

La pantalla de conversación usa `SiwcResponsesAiProvider` detrás de `AiProvider`, con `NotConfiguredAiProvider` como fallback seguro. La conexión SIWC OSS está desactivada por defecto y solo se inicia desde JARVIS con confirmación explícita. La inferencia requiere que OpenAI conceda `chatgpt.tokens.use.direct` y `resource.invoke`; si faltan, JARVIS no envía solicitudes. La reautorización exige la misma identidad OIDC, los errores de elegibilidad se distinguen de otros 403 sin borrar credenciales válidas y la interfaz separa autenticación, permisos, sesión e inferencia. La implementación Android aún no se ha validado en un dispositivo real ni compilado en este entorno. El reconocimiento de voz utiliza el servicio que Android tenga configurado y puede ser remoto; se solicita confirmación antes de cada sesión. La lectura TTS solo comienza al pulsar **Leer respuesta**.

En GitHub: abre **Actions → Build JARVIS Android APK** y descarga el artefacto `JARVISWakeWord-debug-apk` cuando la ejecución termine correctamente.

## Archivos principales

- `MainActivity.kt` — interfaz, permisos, sensibilidad y estado.
- `WakeWordService.kt` — escucha, vibración, WakeLock y notificación.
- `WakeWordDetector.kt` — integración del motor openWakeWord.
- `JarvisVoiceInteractionSession.kt` — apertura de la conversación nativa.
- `LaunchRequestPolicy.kt` — orden de intentos y resultado comunicado.
- `NotificationHelper.kt` — notificaciones de escucha y detección.
- `JarvisTextToSpeechController.kt` — salida TTS manual, idioma español, cancelación y liberación del motor.
- `MemoryRepository.kt` / `EncryptedMemoryStore.kt` — memoria local explícita cifrada con Android Keystore.
- `ConversationRepository.kt` / `EncryptedConversationHistoryStore.kt` — historial opcional, serializado, acotado y cifrado.

## Licencias

- Código de la aplicación: uso personal.
- openwakeword-android: Apache 2.0.
- Modelo HEY_JARVIS: CC BY-NC-SA 4.0 (uso no comercial).

Proyecto experimental. La validación final de reconocimiento de voz y apertura debe realizarse en el Galaxy A30s real.

## Voz, memoria y límites del MVP

- La voz de salida usa el motor TTS instalado en Android. Se prefiere `es-ES`; si no está disponible, se acepta otra voz española instalada. Si no hay voz compatible, la respuesta escrita sigue disponible.
- La lectura es manual y exclusiva: cada nueva reproducción sustituye la anterior, existe un control para detenerla y el motor se detiene al abandonar la pantalla.
- La memoria solo conserva recuerdos guardados expresamente por el usuario. La búsqueda local puede mostrar hasta tres coincidencias con un máximo de 1.800 caracteres; ese contexto no se incorpora a solicitudes de red.
- El historial conversacional se guarda únicamente si el usuario activa la casilla correspondiente. Al desactivarla se elimina la copia persistente; borrar el historial elimina también el contenido en memoria de la sesión.
- El formato del historial cifrado incorpora versión y mantiene lectura compatible con el formato anterior.
- La integración SIWC OSS está disponible en el código, pero no conectada por defecto. Requiere autorización explícita, scopes de plan concedidos y validación en Android antes de considerarla funcional.
- Las pruebas unitarias nuevas cubren selección de idioma TTS, límites del contexto local, deduplicación de recuerdos y serialización de solicitudes conversacionales. Deben ejecutarse en un entorno Android/Gradle antes de considerar el build verificado.
