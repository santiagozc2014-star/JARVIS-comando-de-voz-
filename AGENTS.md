# JARVIS — instrucciones para agentes de programación

JARVIS es una aplicación Android Kotlin para Samsung Galaxy A30s (Android 11/API 30). La rama de integración acordada es `jarvis/rebuild-android-project`; `main` debe permanecer intacta.

## Flujo obligatorio
1. Inspecciona la rama y el código real antes de editar.
2. Trabaja en una rama independiente creada desde la rama de integración indicada.
3. Respeta la propiedad de archivos definida en `docs/ORQUESTACION_AGENTES.md`.
4. Coordina antes de tocar archivos compartidos: `WakeWordService.kt`, `VoiceInteractionBridge.kt`, `ChatActivity.kt`, `activity_chat.xml`, `ConversationRepository.kt`, `AndroidManifest.xml` y Gradle.
5. Ejecuta las pruebas pertinentes y registra los comandos y resultados reales.
6. Abre un PR draft hacia `jarvis/rebuild-android-project`.
7. Nunca hagas push directo a la rama de integración ni fusiones un PR.

## Seguridad
- No guardes secretos, API keys, tokens, keystores, contraseñas ni datos privados en Git.
- No almacenes ni transmitas audio sin una necesidad aprobada.
- No elimines pruebas fallidas para conseguir CI verde.
- No declares pruebas físicas si no se han realizado en el Samsung Galaxy A30s.
- No afirmes que una Activity abierta significa que se inició una sesión de voz.
- No hagas cambios de alcance amplio sin descomponerlos y documentar dependencias.

## Validación
El workflow `.github/workflows/jarvis-pr-gates.yml` ejecuta Android Lint, pruebas unitarias y compilación APK debug. Las pruebas backend solo se ejecutan si existe `backend/package.json` en la rama del PR. El CI no prueba hardware, batería, micrófono ni comportamiento con pantalla apagada.

## Fuente de verdad
Lee `docs/ORQUESTACION_AGENTES.md` para roles, límites, dependencias, conflictos ya identificados y estado de la auditoría. Si la documentación y el código discrepan, el código actual y la evidencia reproducible tienen prioridad; documenta la discrepancia.
