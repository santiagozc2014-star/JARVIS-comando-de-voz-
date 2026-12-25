# Bloqueo de integración OAuth: elegibilidad de ChatGPT

**Estado: detenido antes de implementar o iniciar OAuth.**

## Motivo

La documentación oficial de Sign in with ChatGPT para aplicaciones de código abierto separa:

- **Identidad:** scopes `openid profile email`.
- **Uso del plan ChatGPT en Responses API:** scopes adicionales `offline_access resource.invoke chatgpt.tokens.use.direct`.

La segunda capacidad es la necesaria para conectar JARVIS a un proveedor de IA mediante el plan ChatGPT. La documentación oficial identifica a las cuentas ChatGPT Plus y Pro como elegibles para este uso. La cuenta de ChatGPT disponible para esta sesión figura como Free; por tanto, no cumple la elegibilidad documentada para el proveedor de IA solicitado.

La autorización del usuario para modificar el código no sustituye la elegibilidad de la cuenta ni constituye consentimiento OAuth. No se ha abierto el navegador, iniciado un flujo de autorización, solicitado permisos ni obtenido tokens.

## Decisión técnica

De acuerdo con el alcance autorizado y su condición de parada:

1. No se implementa en esta iteración el cliente OAuth ni el proveedor de inferencia.
2. Se conserva `NotConfiguredAiProvider` como proveedor activo.
3. No se simulan respuestas ni se envían mensajes a OpenAI.
4. No se añade ninguna API key, contraseña o client secret.
5. No se solicita al usuario que comparta credenciales ni se recomienda realizar un pago o cambiar de plan.
6. No se abre un PR incompleto. La rama de trabajo queda disponible para reanudar el trabajo si se confirma una cuenta elegible y el titular autoriza expresamente el flujo desde la propia aplicación.

La autenticación de identidad por sí sola no habilitaría inferencia: el proveedor solo podrá activarse después de validar el ID token y confirmar que la respuesta del token concede `chatgpt.tokens.use.direct` y `resource.invoke`.

## Requisitos oficiales que deberán respetarse al reanudar

- Registro OSS dinámico con `client_id=dynamic_agent_client` únicamente en el primer registro; conservar el `client_id` emitido para futuras sesiones.
- `ext_agent_host_id` estable por instalación.
- Authorization Code + PKCE S256, `state` y OIDC `nonce` nuevos por intento.
- Callback loopback HTTP en `127.0.0.1`, conservando exactamente URI, ruta y puerto durante autorización e intercambio.
- Validación de firma JWKS, issuer, audience, expiración y nonce del ID token.
- Activar inferencia solo si los scopes concedidos incluyen los permisos de Responses API necesarios.
- Proteger tokens en almacenamiento local seguro; nunca en código fuente, logs, URLs, GitHub o conversaciones.
- Renovar con el `client_id` emitido y sustituir atómicamente el refresh token rotatorio; serializar renovaciones.
- Respetar cancelación, `access_denied`, `invalid_grant`, expiración y revocación.
- No solicitar ni inferir acceso al historial privado de ChatGPT: SIWC no lo concede.

## Verificación de implementación

No se añadieron clases OAuth, dependencias ni pruebas OAuth porque se aplicó la condición de parada por elegibilidad. No se ha ejecutado compilación ni suite de pruebas: el entorno de trabajo disponible carece de Gradle y Android SDK. No se afirma ninguna prueba superada.

## Referencias oficiales

- OpenAI, [Overview: Sign in with ChatGPT para open-source](https://developers.openai.com/siwc/token-sharing-open-source/)
- OpenAI, [Registration and sign-in](https://developers.openai.com/siwc/token-sharing-open-source/sign-in)
- OpenAI, [Accounts and sessions](https://developers.openai.com/siwc/token-sharing-open-source/profiles-and-sessions)
- OpenAI, [Quickstart](https://developers.openai.com/siwc/quickstart)

**Revisión:** 25-12-2026.
