# Instrucciones del repositorio JARVIS para GitHub Copilot

Este proyecto es una aplicación Android Kotlin para Samsung Galaxy A30s / Android 11 (API 30). Lee `AGENTS.md` y `docs/ORQUESTACION_AGENTES.md` antes de realizar cambios.

Reglas críticas:
- La rama de integración es `jarvis/rebuild-android-project`; nunca modifiques `main`.
- Trabaja en una rama propia y abre un PR draft hacia la rama de integración.
- No fusiones PR ni hagas push directo a la rama base.
- Respeta los límites de propiedad de cada especialista y coordina cambios en archivos compartidos.
- Nunca incluyas secretos, tokens, API keys, keystores ni datos personales en Git, logs o issues.
- No guardes ni transmitas audio sin autorización y justificación.
- No simules funciones ni resultados de pruebas.
- Separa CI, pruebas unitarias, pruebas instrumentadas y pruebas físicas en el Galaxy A30s.
- No rebajes pruebas para obtener un resultado verde.
- Si hay conflictos o falta una decisión, detente, documenta el bloqueo y solicita revisión.
