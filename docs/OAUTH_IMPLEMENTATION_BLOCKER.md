# Sign in with ChatGPT OSS — integración Android de JARVIS

**Estado de esta rama:** integración Kotlin preparada; conexión desactivada por defecto. No se ha iniciado OAuth, no se han obtenido tokens y no se ha enviado ninguna solicitud de inferencia.

## Alcance y límites de compatibilidad

OpenAI documenta SIWC para aplicaciones open source y herramientas locales, pero no publica un SDK Kotlin/Android ni certifica expresamente una aplicación Android nativa. JARVIS implementa el protocolo documentado con APIs Android y Java estándar. Es una adaptación técnica, no una plataforma Android oficialmente validada.

Los componentes protocolarios respaldados por la documentación son:

- Registro inicial con `client_id=dynamic_agent_client`; el `client_id` emitido por OpenAI se conserva para el siguiente inicio de sesión.
- `ext_agent_host_id` estable por instalación, generado como UUIDv4 con prefijo `urn:uuid:`.
- Authorization Code + PKCE S256, con `state` y OIDC `nonce` nuevos por intento.
- Navegador externo y callback HTTP loopback en `127.0.0.1`, ruta `/auth/callback`.
- Scopes solicitados: `openid profile email offline_access resource.invoke chatgpt.tokens.use.direct`.
- Recurso: `https://api.openai.com/v1`.
- Intercambio del código con el `client_id` emitido, el mismo `redirect_uri` y el PKCE verifier.
- Validación del ID token mediante JWKS RS256, issuer, audience, expiración, nonce y subject.
- Renovación OAuth con refresh token rotatorio y revocación del refresh token.
- Cifrado AES-GCM de credenciales mediante una clave de Android Keystore y escritura atómica.

La aplicación usa el puerto loopback 1455 para el callback. El listener se enlaza exclusivamente a `127.0.0.1`; no se abre a la red local. El listener permanece en el proceso de la aplicación mientras el navegador está abierto. Android puede terminar procesos en segundo plano, por lo que la continuidad del callback y la recuperación tras interrupciones requieren pruebas físicas. Si el listener se pierde, el intento falla y el usuario puede iniciarlo manualmente de nuevo.

## Autorización y elegibilidad

La conexión solo comienza cuando el usuario pulsa **Continuar con ChatGPT** (o **Reautorizar ChatGPT**) en JARVIS y confirma el aviso. El navegador externo muestra el inicio de sesión, registro y consentimiento de OpenAI.

JARVIS no activa inferencia por el mero hecho de recibir un ID token. Exige que la respuesta del token conceda tanto:

- `chatgpt.tokens.use.direct`
- `resource.invoke`

También exige `openid` y `offline_access` para validar identidad y mantener una sesión renovable. Si faltan los permisos de inferencia o el refresh token, JARVIS no guarda el nuevo conjunto de tokens ni activa el proveedor; si ya existía una sesión válida de la misma identidad, la conserva. El `client_id` emitido se conserva para que una nueva autorización pueda ser iniciada manualmente.

En una reautorización, el `sub` del nuevo ID token validado debe coincidir exactamente con el `subject` previamente almacenado. Si cambia, JARVIS rechaza la operación y no sustituye ni elimina las credenciales anteriores. Para cambiar deliberadamente de cuenta, primero hay que desconectar la cuenta existente.

El estado de cuenta o plan no se adivina. Solo un HTTP 403 cuyo código sea exactamente `subscription_sharing_user_not_eligible` se clasifica como no elegibilidad para el uso del plan. En ese caso JARVIS deshabilita el uso del plan, pero conserva la autenticación y las credenciales cifradas. Otros 403 se clasifican como rechazo de política/permisos y no borran ni revocan credenciales. No hay reintentos automáticos ni bucles OAuth. Los errores 401, 403, 429 y 503 se muestran sin cambiar a otro método de facturación.

La interfaz diferencia autenticación validada, scopes de inferencia concedidos, estado de validez/renovación de la sesión y disponibilidad de inferencia. Esta última permanece como «todavía no comprobada» hasta que una solicitud Responses API termine correctamente; consultar el catálogo de modelos no se presenta como prueba de inferencia.

## Privacidad y almacenamiento

- No se utilizan endpoints privados de ChatGPT, cookies, sesiones del navegador ni scraping.
- No se accede a conversaciones privadas ni a la memoria de ChatGPT.
- No se incluyen API keys, client secrets, contraseñas ni tokens en el código o GitHub.
- Los access, refresh e ID tokens se guardan cifrados con AES-GCM y Android Keystore.
- Los tokens nunca se escriben en logs, analytics, URLs ni mensajes de diagnóstico.
- `ext_agent_host_id` y el `client_id` emitido se guardan como identificadores, no como credenciales.
- La memoria local estructurada de JARVIS no se añade a la solicitud de IA.
- Después de autorizar, JARVIS transmite el mensaje actual y hasta 40 mensajes anteriores de la conversación local para proporcionar contexto. El aviso de conexión lo explica antes de abrir el navegador.
- El historial persistente local sigue siendo opt-in y cifrado.

El uso del plan consume la cuota aplicable a la cuenta. Si el usuario ya tiene habilitado por separado el uso de créditos para aplicaciones, podrían consumirse esos créditos. JARVIS no modifica esa preferencia, no compra créditos y no solicita pagos. El usuario debe revisar sus límites de uso antes de autorizar.

## Responses API soportada

La integración usa exclusivamente:

- `GET https://api.openai.com/v1/models` para obtener los modelos visibles para la cuenta.
- `POST https://api.openai.com/v1/responses` para inferencia.
- Token OAuth como Bearer token.
- `store: false` y `stream: true` en cada solicitud HTTP de inferencia.
- `input` como array con el contexto conversacional explícito.
- Lectura de eventos SSE hasta `response.completed`.

Se selecciona el primer modelo devuelto con `visibility=list`; no existe todavía selector manual de modelos.

Limitaciones documentadas del flujo de plan usage en preview:

- No se usa `previous_response_id` por HTTP; el historial necesario se reenvía en `input`.
- No se envían mensajes explícitos de rol `system`; la integración utiliza roles user/assistant.
- No se envían campos no admitidos como `background`, `conversation`, `metadata`, `temperature`, `top_p`, `truncation` o `user`.
- No están soportados en este flujo Image Generation, File Search, Code Interpreter, computer use nativo, hosted MCP/connectors, Responses `tool_search`, Files API, transcripción API ni entradas de audio/vídeo.
- JARVIS no envía audio: la entrada de voz existente se transcribe localmente mediante el servicio de reconocimiento de Android y el texto se envía solo al pulsar Enviar tras conectar.

## Renovación y desconexión

Los access tokens duran aproximadamente una hora. Los refresh tokens tienen una vida documentada de 30 días y rotan tras cada renovación correcta. JARVIS serializa las renovaciones y reemplaza access token, refresh token, scopes y expiración en una sola escritura cifrada. Los errores explícitos de refresh-token inválido/caducado/reutilizado invalidan la sesión local; los errores de red, servicio, región o política conservan las credenciales. La cancelación de la corrutina se propaga y no se transforma en un error de renovación ordinario.

Al desconectar, JARVIS intenta revocar el refresh token usando el endpoint publicado por el documento OIDC. Un HTTP 2xx confirma la revocación según el protocolo, incluso si la respuesta no incluye un campo JSON `revoked`; cualquier respuesta no-2xx o fallo de red se informa como no confirmada. Después elimina siempre las credenciales locales por decisión explícita del usuario. Si no puede confirmar la revocación remota, lo indica al usuario y recomienda desconectar también desde los ajustes de ChatGPT. El identificador del registro y el host ID se conservan para una posible autorización futura iniciada manualmente.

## Verificación pendiente

No se ha ejecutado Gradle, Android Lint, JUnit, build APK ni pruebas en el Samsung Galaxy A30s. El entorno de trabajo carece de Gradle, Android SDK y ADB. Antes de activar la integración como funcional deben verificarse:

1. Compilación, Lint y pruebas unitarias en un entorno Android/Gradle.
2. Listener loopback y retorno del navegador en Android 11.
3. Continuidad del proceso al cambiar a Chrome y volver a JARVIS.
4. Registro inicial dinámico y reautorización con el client ID emitido.
5. Validación de ID token con JWKS real.
6. Cifrado, persistencia, rotación y revocación de tokens.
7. Respuestas SSE, límites, errores de elegibilidad y desconexión.
8. Ausencia de tokens en logs, archivos no cifrados y repositorio.
9. Reautorización con la misma identidad y rechazo seguro de un `sub` diferente.
10. Respuestas HTTP 403 de elegibilidad exacta frente a región/política genérica, sin borrar credenciales válidas.
11. Renovación con errores de token inválido frente a errores transitorios, y revocación 2xx/no-2xx.

Hasta completar esas comprobaciones, la integración debe considerarse **implementación no validada**. No se ha declarado ninguna conexión real ni elegibilidad de cuenta.

## Documentación oficial

- [SIWC OSS overview](https://developers.openai.com/siwc/token-sharing-open-source)
- [Registration and sign-in](https://developers.openai.com/siwc/token-sharing-open-source/sign-in)
- [Accounts and sessions](https://developers.openai.com/siwc/token-sharing-open-source/profiles-and-sessions)
- [Models and inference](https://developers.openai.com/siwc/token-sharing-open-source/models-and-inference)
- [Preview limitations](https://developers.openai.com/siwc/token-sharing-open-source/preview-limitations)
- [Errors and recovery](https://developers.openai.com/siwc/token-sharing-open-source/errors-and-recovery)
- [OpenID configuration](https://auth.openai.com/.well-known/openid-configuration)
- [OpenAI Cookbook: Sign in with ChatGPT](https://developers.openai.com/cookbook/articles/sign-in-with-chatgpt)

**Revisión:** 25-12-2026. Correcciones de revisión del PR #8: identidad, elegibilidad 403, estado de conexión, renovación y revocación.
