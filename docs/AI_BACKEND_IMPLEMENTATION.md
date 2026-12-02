# AI-01 — Motor conversacional con backend seguro

## Estado de esta entrega

Esta rama incorpora el cliente Android, el contrato de streaming y el servicio backend para OpenAI Responses API. No contiene una clave API ni un endpoint desplegado. La integración remota solo podrá activarse después de que un adulto responsable configure la cuenta API, despliegue el backend HTTPS y autorice una sesión de dispositivo.

ChatGPT Plus no incluye automáticamente uso de API ni cubre su facturación.

## Flujo

Android ChatActivity
→ BackendAiProvider
→ HTTPS + token JARVIS de corta duración
→ backend Node.js
→ OpenAI Responses API (stream=true, store=false)
→ eventos SSE delta/done/error
→ ChatActivity actualiza la respuesta incrementalmente.

La API key de OpenAI y el secreto de firma JWT viven únicamente en el entorno de servidor. Android guarda el token de sesión de JARVIS cifrado mediante AES-GCM y Android Keystore. Ese token no es la API key.

## Configuración

- Backend: seguir `backend/README.md`.
- Android: compilar con la propiedad Gradle no secreta `JARVIS_BACKEND_URL=https://...`.
- Sesión: el adulto responsable emite un token temporal desde el entorno confiable y lo introduce en «Configurar conexión».
- Sin URL o sin token válido, el cliente falla de forma explícita y no inventa respuestas.

## Límites actuales

- Esta fase es chat de texto, no audio en tiempo real.
- El contexto reciente se envía en cada solicitud; se limitan a 24 mensajes y 32.000 caracteres.
- El servidor no persiste conversaciones y solicita `store: false`.
- La limitación por dispositivo es en memoria y no es adecuada para despliegues con varias instancias.
- No hay revocación individual de tokens; rotar el secreto invalida todos.
- No hay lista de allowlist de dispositivos ni portal de autenticación; la emisión de tokens es una operación supervisada de servidor.
- Las pruebas con OpenAI real requieren configuración de cuenta y facturación por parte de un adulto. No se ha simulado esa llamada.
- La compatibilidad final con el Galaxy A30s debe comprobarse físicamente.

## Validación

Backend: `cd backend && npm test`.

Android: `gradle :app:testDebugUnitTest :app:assembleDebug` (JDK 17; Gradle 8.2.x; Android SDK instalado).

No registrar tokens, prompts, mensajes privados ni respuestas completas en logs.
