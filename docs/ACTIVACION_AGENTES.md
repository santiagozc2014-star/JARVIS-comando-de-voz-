# Activación real de los agentes JARVIS

## Lo que ya está preparado

La rama `jarvis/orchestration-foundation` contiene:

- `AGENTS.md`: reglas comunes que pueden leer agentes compatibles con AGENTS.md, incluido Codex.
- `.github/copilot-instructions.md`: instrucciones generales de Copilot.
- Diez perfiles `.github/agents/*.agent.md`: los diez especialistas de JARVIS.
- `docs/ORQUESTACION_AGENTES.md`: propiedad de módulos, dependencias, límites y flujo de PR.
- `.github/workflows/jarvis-pr-gates.yml`: comprobaciones automáticas de Android y backend.

## Importante: preparado no significa activado

Los perfiles personalizados de GitHub Copilot Cloud Agent aparecen en su selector después de que los perfiles se integren en la rama predeterminada del repositorio. La rama predeterminada actual es `main`.

Por la regla de este proyecto, `main` no se modifica ni se fusiona nada allí. Por tanto, los perfiles de este PR no activan por sí solos Copilot Cloud Agent. Pueden utilizarse en entornos de desarrollo que lean perfiles de la rama de trabajo, pero no se debe afirmar que ya están disponibles en GitHub.com.

GitHub Copilot Cloud Agent requiere un plan Copilot de pago. La disponibilidad de Codex Cloud depende del plan y del entorno de la cuenta. No se debe contratar un plan ni crear una clave API solo para hacer que esta configuración funcione.

## Formas de completar la activación

1. **Mantener main intacta (opción actual):** conservar los perfiles en `jarvis/rebuild-android-project` y usarlos desde un entorno de agentes que pueda abrir esa rama y leer `AGENTS.md`.
2. **GitHub Copilot Cloud Agent:** requiere que el propietario decida cómo hacer que los perfiles estén en la rama predeterminada. Una opción es cambiar la rama predeterminada a `jarvis/rebuild-android-project`; esto no modifica el contenido de `main`, pero cambia la configuración global del repositorio y requiere autorización explícita.
3. **Automatización con GitHub Actions y un agente externo:** requiere credenciales de agente guardadas como secretos de Actions, límites de gasto y permisos de escritura mínimos. No se configura sin que el propietario seleccione proveedor y apruebe los costes/credenciales. Nunca pegar claves en chats ni commits.

## Límite operativo

Los chats de ChatGPT no son agentes de GitHub que se puedan asignar como responsables de Issues mediante esta integración. Un perfil de agente define instrucciones reutilizables; un runtime compatible es quien ejecuta el código, mantiene sesiones y abre PR.

Hasta que se habilite ese runtime, GitHub Actions puede compilar y probar cambios, pero no inventar ni programar trabajo nuevo por sí solo.

## Flujo recomendado una vez activado el runtime

- El supervisor crea tareas pequeñas con archivos permitidos, archivos prohibidos, dependencias y criterios de aceptación.
- Los especialistas independientes reciben tareas sin solaparse en archivos compartidos.
- Cada especialista crea una rama y un PR draft.
- CI valida cada PR automáticamente.
- QA y Seguridad revisan cambios de otros agentes.
- El supervisor resuelve conflictos y propone orden de integración.
- La fusión continúa reservada al propietario; nunca se hace automáticamente.

## Restricciones de seguridad

No dar acceso a secretos de producción, no exponer claves API a agentes, no permitir despliegues ni cambios de configuración global sin autorización, y no permitir que un agente fusione su propio PR.
