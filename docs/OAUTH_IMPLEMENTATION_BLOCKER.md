# Estado de Sign in with ChatGPT (SIWC) para JARVIS

**Estado: proveedor no conectado; no se ha iniciado OAuth.**

## Capacidades y permisos

La documentación de OpenAI separa dos capacidades:

- **Identidad:** `openid profile email`.
- **Uso del plan ChatGPT en Responses API:** `offline_access resource.invoke chatgpt.tokens.use.direct`.

La identidad por sí sola no habilita inferencia. JARVIS solo podría activar un proveedor después de validar el ID token y confirmar que el token concede `chatgpt.tokens.use.direct` y `resource.invoke`.

## Elegibilidad: no inferirla solo por el tipo de cuenta

La guía rápida de OpenAI describe usuarios Plus y Pro elegibles para el uso del plan. El Help Center también indica que las herramientas open-source compatibles pueden estar disponibles para todos los usuarios de ChatGPT. La documentación de OSS, además, contempla que la autorización pueda no conceder el permiso de plan.

Por tanto, el tipo de plan por sí solo no permite confirmar que JARVIS vaya a ser admitido. La comprobación fiable se produce al revisar los scopes concedidos y la respuesta real del servicio. OpenAI documenta el error `subscription_sharing_user_not_eligible` (403) para casos en los que el usuario, workspace o política no permiten ese uso.

No se ha abierto el navegador, iniciado una sesión, solicitado permisos ni obtenido tokens. No se ha realizado ninguna petición de inferencia. El bloqueo es preventivo: no se activará ni se presentará como disponible una conexión cuya elegibilidad no haya sido confirmada.

## Decisión actual

1. Se conserva `NotConfiguredAiProvider` como proveedor activo.
2. No se simulan respuestas ni se envían mensajes a OpenAI.
3. No se añaden API keys, contraseñas ni client secrets.
4. No se solicita al usuario compartir credenciales ni realizar pagos.
5. No se consulta el historial privado de ChatGPT: SIWC no concede ese acceso.
6. La ruta SIWC OSS queda como posible integración futura, siempre con conexión desactivada por defecto, consentimiento explícito, comprobación de scopes y manejo del error de elegibilidad.

## Alternativas oficiales consideradas

- **SIWC OSS:** única ruta OpenAI documentada para apps open-source que puede evitar una API key convencional y un client secret. Sigue dependiendo del consentimiento y de que OpenAI autorice el uso del plan.
- **OpenAI API key:** es un secreto de autenticación; no debe incorporarse al APK, al repositorio ni a una aplicación cliente. Descartada para este MVP.
- **Workload identity federation:** opción para cargas de trabajo con proveedor de identidad y configuración de servicio; no proporciona una conexión autónoma sin infraestructura ni credenciales de workload.
- **Abrir la aplicación ChatGPT:** no es una API oficial de conversación para que JARVIS envíe prompts y reciba respuestas estructuradas.

No se encontró una alternativa oficial de OpenAI que permita inferencia desde esta app Android sin autorización de usuario ni credenciales.

## Requisitos para una futura integración SIWC OSS

- Registro dinámico inicial con `client_id=dynamic_agent_client`; guardar y reutilizar el `client_id` emitido.
- `ext_agent_host_id` estable por instalación.
- Authorization Code + PKCE S256, con `state` y OIDC `nonce` nuevos por intento.
- Callback loopback HTTP en `127.0.0.1`, usando exactamente la misma URI en autorización e intercambio.
- Validación JWKS, issuer, audience, expiración y nonce del ID token.
- Activar inferencia solo con scopes concedidos suficientes.
- Tokens protegidos localmente; nunca en código fuente, logs, URLs, GitHub o conversaciones.
- Renovación serializada y sustitución atómica del refresh token rotatorio.
- Tratar `access_denied`, `invalid_grant`, expiración, revocación y `subscription_sharing_user_not_eligible` sin bucles ni fallback de pago.
- Usar `store: false` cuando la API y el flujo lo permitan; no enviar memoria local salvo autorización específica futura.

## Referencias oficiales

- [OpenAI SIWC Quickstart](https://developers.openai.com/siwc/quickstart)
- [OpenAI OSS overview](https://developers.openai.com/siwc/token-sharing-open-source/)
- [OpenAI OSS registration and sign-in](https://developers.openai.com/siwc/token-sharing-open-source/sign-in)
- [OpenAI accounts and sessions](https://developers.openai.com/siwc/token-sharing-open-source/profiles-and-sessions)
- [OpenAI errors and recovery](https://developers.openai.com/siwc/token-sharing-open-source/errors-and-recovery)
- [OpenAI Help Center: Using your ChatGPT plan in other apps and sites](https://help.openai.com/en/articles/20001542-using-your-chatgpt-plan-in-other-apps-and-sites)
- [OpenAI API authentication](https://developers.openai.com/api/reference/overview/)

**Revisión:** 25-12-2026.
