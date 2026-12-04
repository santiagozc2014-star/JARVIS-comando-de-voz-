# Orquestación de especialistas JARVIS

## Objetivo y límites

Este documento define el sistema de trabajo para diez especialistas técnicos. La orquestación debe maximizar el paralelismo sin permitir que dos agentes cambien simultáneamente el mismo contrato o archivo crítico.

**La automatización de CI no equivale a un agente programador.** GitHub Actions puede compilar, probar, generar artefactos y validar PR. Para que un agente de IA reciba una tarea y escriba código automáticamente hace falta habilitar y autorizar un runtime de agentes (por ejemplo, un agente de programación conectado a GitHub), con sus permisos y límites. En la auditoría no se ha podido confirmar que ese runtime esté configurado. No se inventarán credenciales ni se enviarán tareas a chats externos desde este repositorio.

## Reglas innegociables

1. La rama de integración es `jarvis/rebuild-android-project`.
2. `main` permanece intacta. Ningún agente trabaja directamente sobre ella.
3. Cada tarea se trabaja en una rama propia: `agent/<area>/<issue>` o `jarvis/<area>-<id>`.
4. Cada entrega termina en un PR dirigido a `jarvis/rebuild-android-project`.
5. Ningún agente fusiona su propio PR. El supervisor revisa; la fusión requiere autorización del propietario.
6. No se almacenan claves API, contraseñas, tokens de dispositivo ni keystores en Git.
7. No se declara validación física a partir de CI. Las pruebas en Samsung Galaxy A30s / Android 11 deben identificarse como pruebas de dispositivo y quedar registradas por separado.
8. No se afirma que la apertura de una Activity implique que haya comenzado una sesión de voz.
9. Los fallos de CI se corrigen con evidencia. No se rebajan ni eliminan pruebas para obtener un resultado verde.
10. Los cambios que afecten a un módulo ajeno requieren coordinación con su propietario antes de editarlo.

## Los diez especialistas y sus límites de propiedad

| N.º | Especialista | Propiedad principal | Debe coordinar antes de tocar |
|---|---|---|---|
| 1 | Arquitectura Android | Manifest, configuración Android/Gradle, contratos entre servicios y documentación de arquitectura | Cualquier servicio o interfaz pública de módulo |
| 2 | Reconocimiento Hey JARVIS | Detector, captura de audio, servicio wake word y pruebas específicas | VoiceInteraction y rendimiento |
| 3 | VoiceInteraction | VoiceInteractionService, SessionService, Session, Bridge, política de lanzamiento | WakeWordService y actividades |
| 4 | IA conversacional | `backend/**`, proveedor IA, streaming, autenticación de backend | ChatActivity, memoria y seguridad |
| 5 | Memoria e identidad | `app/src/main/java/com/jarvis/wakeword/memory/**`, almacenamiento cifrado y contratos de memoria | ConversationRepository y proveedor IA |
| 6 | Voz natural | Módulo de STT/TTS y ciclo de conversación hablada | Wake word, IA y VoiceInteraction |
| 7 | UI/UX | Recursos visuales `app/src/main/res/**` y presentación | Activities y contratos de IA |
| 8 | Seguridad y privacidad | Auditoría transversal; autenticación, permisos, secretos y protección de datos | Cualquier cambio transversal de producción |
| 9 | Rendimiento | Medición, perfiles y optimizaciones justificadas | Detector, audio, servicios y persistencia |
| 10 | QA e integración | `app/src/test/**`, `backend/test/**`, matriz QA y regresiones | Propietarios de todos los módulos |

### Archivos compartidos

Estos archivos no se deben modificar en paralelo sin un acuerdo explícito:

- `WakeWordService.kt`: propietario primario, especialista Hey JARVIS.
- `VoiceInteractionBridge.kt` y servicios/sesiones VoiceInteraction: propietario primario, especialista VoiceInteraction.
- `ChatActivity.kt` y `activity_chat.xml`: cambios de lógica por IA; cambios visuales por UI/UX. Coordinar y separar commits o usar un contrato acordado.
- `ConversationRepository.kt`: propietario primario, especialista Memoria; IA consume su interfaz.
- `AndroidManifest.xml` y `app/build.gradle.kts`: propietario primario, Arquitectura; cambios por otros especialistas requieren revisión.

## Dependencias de trabajo

- Arquitectura define contratos y límites antes de cambios transversales.
- Hey JARVIS y VoiceInteraction pueden trabajar en paralelo si respetan la frontera entre detección y activación.
- IA y Memoria pueden trabajar en paralelo usando interfaces acordadas; no deben editar el mismo repositorio de conversación.
- Voz natural depende de contratos estables de IA, captura y sesión.
- UI/UX puede avanzar en recursos visuales y prototipos, pero no cambiar lógica de IA o servicios.
- Seguridad revisa todos los módulos y bloquea secretos o exposición de datos.
- Rendimiento mide antes y después; no cambia umbrales o pipeline sin el propietario.
- QA prepara pruebas desde el inicio y realiza regresión de integración al final.

## Ciclo autónomo de cada tarea

1. El supervisor crea una tarea con objetivo, archivos permitidos, archivos prohibidos, dependencias y criterios de aceptación.
2. El agente reclama la tarea y crea una rama desde la última versión de la rama de desarrollo.
3. El agente trabaja solo dentro de su ámbito y actualiza la tarea con bloqueos.
4. Abre un PR con resumen, archivos modificados, riesgos, pruebas ejecutadas y pruebas pendientes.
5. GitHub Actions ejecuta lint, pruebas unitarias, compilación y pruebas de backend cuando corresponda.
6. Un revisor distinto del autor comprueba el diff, los contratos, la seguridad y las pruebas.
7. Si falla, el agente recibe el fallo concreto y puede corregirlo; máximo dos ciclos automáticos antes de escalar al supervisor.
8. El supervisor comprueba conflictos y orden de integración.
9. La integración queda pendiente de autorización expresa. Nunca se fusiona automáticamente.

## Comprobaciones automáticas

El workflow `.github/workflows/jarvis-pr-gates.yml` añade una primera puerta de calidad para PR dirigidos a `jarvis/rebuild-android-project`:

- Android Lint.
- Pruebas unitarias Android.
- Compilación APK debug.
- Pruebas de backend Node.js si existe `backend/package.json`.
- Artefacto APK debug y reporte Lint.

Tiene permisos de solo lectura y no usa secretos. No instala APK en un teléfono ni prueba micrófono, batería, pantalla apagada o VoiceInteraction real.

## Auditoría inicial — 2026-12-04

Repositorio: `santiagozc2014-star/JARVIS-comando-de-voz-`.

- Rama por defecto de GitHub: `main`.
- Rama de desarrollo acordada: `jarvis/rebuild-android-project`.
- La rama de desarrollo está 125 commits por delante de `main`; no se debe cambiar la base ni mezclar ambas ramas automáticamente.
- Las ramas consultadas aparecen sin protección (`protected: false`) y la API de rulesets devuelve una lista vacía.
- El workflow Android que existe en la rama de desarrollo solo se activa con push a esa rama o ejecución manual; no tiene evento `pull_request`.
- PR #1–#5 no muestran check runs en sus commits consultados.
- PR #6 muestra cuatro check runs completados correctamente: pruebas backend y Android, en dos ejecuciones. Esto no sustituye pruebas físicas.

### PR abiertos detectados

| PR | Área | Observación |
|---|---|---|
| #1 | Rendimiento | Plan documental; sin mediciones en el Galaxy A30s |
| #2 | UI/UX | Cambios de layouts y recursos; sin CI en el commit |
| #3 | Hey JARVIS | Ajuste del tipo de foreground service; tests añadidos, sin ejecución en su commit |
| #4 | QA | Plan y tests; sin CI en el commit |
| #5 | VoiceInteraction | Cambios de activación y handoff; sin check runs en el commit |
| #6 | IA | Backend y streaming; cuatro check runs verdes |

### Conflictos potenciales identificados

- PR #3 y PR #5 modifican `WakeWordService.kt`.
- PR #2 y PR #6 modifican `app/src/main/res/layout/activity_chat.xml`.

No integrar estos pares sin una revisión conjunta del diff y una resolución explícita de propiedad.

## Lo que falta para autonomía real de programación

- Confirmar qué runtime de agentes se va a utilizar y si está habilitado para esta cuenta/repositorio.
- Autorizar una GitHub App o integración de agente con permisos mínimos, limitada a crear ramas, commits y PR.
- Definir límites de gasto, tiempo, número de reintentos y concurrencia.
- Añadir protección de rama y exigir los checks de CI.
- Configurar un mecanismo de despacho y retorno de tareas. Hasta que exista esa integración, los diez chats no reciben mensajes ni se coordinan automáticamente por el mero hecho de que este documento exista.

## Estado de implementación

Esta rama contiene la primera base de orquestación: workflow de calidad, registro de especialistas y formulario de tareas. Es una propuesta revisable, no está activa en la rama de desarrollo hasta que el PR sea aprobado e integrado.
