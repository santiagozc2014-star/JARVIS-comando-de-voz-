# Validación de la integración con VoiceInteractionService

## Estado

La implementación Voice Interaction del commit base superó las comprobaciones automatizadas de CI. Los cambios de esta rama de MVP todavía no se han compilado ni ejecutado en CI. **Tampoco se ha validado en un dispositivo físico**. Esta guía define la prueba pendiente para el Samsung Galaxy A30s (Android 11 / API 30).

No instalar un APK de depuración como actualización de la instalación existente: los APK de GitHub Actions usan una firma temporal. Antes de sustituir una instalación, debe existir una firma estable y un plan de migración de datos. No desinstalar la versión que funciona para hacer esta prueba.

## Preparación

- [ ] Generar un APK release firmado con el keystore estable del proyecto.
- [ ] Comprobar que el certificado coincide con el de la instalación que se pretende actualizar.
- [ ] Si no coincide, detener la prueba de actualización y preparar una instalación paralela con otro applicationId, sin borrar la aplicación actual.
- [ ] Confirmar que `ChatActivity` abre manualmente desde la aplicación.
- [ ] Conceder a JARVIS el permiso de micrófono.
- [ ] Abrir JARVIS y comprobar que la pantalla informa del estado real del rol de asistente.

## Prueba del rol de asistente

1. En JARVIS, pulsar **Establecer JARVIS como asistente**.
2. Revisar el selector de Android y elegir JARVIS solo si el usuario desea que sea su asistente predeterminado.
3. Volver a JARVIS y comprobar que el estado indica que JARVIS es el asistente activo.
4. Si Android u One UI no ofrece el rol, registrar el resultado y comprobar la ruta de notificación que abre `ChatActivity`. No asumir que el rol está disponible en todos los firmwares.

## Prueba funcional

Realizar cada escenario varias veces y anotar el resultado:

| Escenario | Resultado esperado |
| --- | --- |
| Pantalla encendida, JARVIS seleccionado | La detección solicita una sesión de asistente Android; la sesión intenta abrir la conversación nativa de JARVIS |
| Pantalla apagada, JARVIS seleccionado | Android puede diferir o bloquear la actividad; la notificación debe seguir siendo el mecanismo de recuperación |
| JARVIS no seleccionado | No se intenta abrir una actividad desde el servicio en segundo plano; la notificación permite al usuario abrir `ChatActivity` |
| Servicio de reconocimiento no disponible | JARVIS muestra un aviso y mantiene disponible la entrada de texto manual |
| JARVIS detenido antes de procesar una detección pendiente | La apertura pendiente se cancela |
| Permiso de micrófono denegado | La escucha no debe iniciarse |

Para cada detección, verificar por separado:
- detección de «Hey Jarvis»;
- vibración;
- aparición de la notificación;
- resultado de la solicitud de sesión;
- apertura real de la conversación nativa de JARVIS;
- si el aviso de privacidad aparece y el reconocimiento de una orden se inicia solo tras confirmar.

Una solicitud aceptada por Android **no demuestra** que `ChatActivity` se haya mostrado. Abrir `ChatActivity` tampoco demuestra que el reconocimiento de voz se haya iniciado ni que haya transcrito correctamente.

## Diagnóstico

Filtrar Logcat por estas etiquetas:
- `JarvisVoiceInteraction`
- `JarvisVoiceSession`
- `VoiceInteractionBridge`
- `WakeWordService`

Mensajes importantes:
- `VoiceInteractionService listo`: el servicio de asistente recibió `onReady`.
- `Detección enviada a la sesión de asistente del sistema`: el puente envió el broadcast interno.
- `Solicitud de sesión de voz enviada al sistema`: se llamó a `showSession`; no confirma que la sesión haya abierto la aplicación.
- `Solicitud de apertura enviada desde la sesión de asistente`: se llamó a `startAssistantActivity`; no confirma que `ChatActivity` se mostrara.
- `JARVIS no es el asistente predeterminado`: se tomó la ruta anterior.

No desactivar las restricciones de seguridad de Android ni ocultar el indicador de micrófono para conseguir una apertura automática. Si el sistema bloquea la apertura en segundo plano, conservar la notificación como alternativa controlada por el usuario.

## Criterios de aceptación

La integración se considerará validada en el Galaxy A30s solo cuando:
1. Android permita seleccionar JARVIS como asistente predeterminado.
2. El servicio reciba `onReady` y permanezca disponible durante las pruebas.
3. Una detección real llegue al receptor y provoque la creación de la sesión.
4. La sesión solicite la apertura de la conversación nativa de JARVIS mediante la API de asistente.
5. El resultado se compruebe visualmente en el dispositivo, con pantalla encendida y apagada por separado.
6. El fallback de notificación siga funcionando cuando la apertura automática no ocurra.

Registrar versión de Android, versión de One UI, versión de JARVIS, huella del certificado, fecha y resultados. No registrar audio, mensajes privados ni tokens.


## Pruebas pendientes de TTS (Android TextToSpeech)

Estas comprobaciones requieren el teléfono o un emulador Android con un motor TTS instalado. La lectura no debe comenzar automáticamente.

| Escenario | Resultado esperado |
| --- | --- |
| Voz española es-ES instalada | El estado indica voz disponible y preferencia es-ES |
| Solo otra variante española instalada | Se selecciona la variante disponible y se informa el idioma |
| Sin voces españolas instaladas | Se informa el impedimento; la respuesta escrita sigue disponible |
| Pulsar «Leer respuesta» | Se inicia una sola reproducción de la última respuesta real de JARVIS |
| Pulsar «Detener voz» durante lectura | La reproducción se detiene y el estado cambia |
| Pulsar «Leer respuesta» repetidamente | La lectura anterior se sustituye; no se solapan voces |
| Salir de la pantalla durante lectura | El motor se detiene |
| Motor TTS falla al inicializar | Se muestra el error y la interfaz escrita permanece operativa |

## Pruebas pendientes de memoria e historial

| Escenario | Resultado esperado |
| --- | --- |
| Historial desactivado | No se persisten nuevas conversaciones |
| Activar historial | Se restaura la copia cifrada y las siguientes conversaciones se guardan |
| Desactivar historial | Se elimina la copia persistente; la sesión actual permanece en memoria hasta cerrar/limpiar |
| Borrar historial | Se elimina la copia local y el contexto de la sesión |
| Memoria local | Crear, buscar, editar y borrar un recuerdo; comprobar que no se envía por red |
| Borrar toda la memoria | Se eliminan todos los recuerdos tras confirmación |
| Recuerdo duplicado | Crear o editar con título y contenido equivalentes no crea una segunda entrada |
| Contexto de memoria | Como máximo tres recuerdos y 1.800 caracteres; solo se muestra localmente |
| Archivo de historial antiguo | Se lee el formato anterior y las siguientes escrituras usan el formato versionado |
| Archivo corrupto o clave no disponible | Se muestra un error; no se inventan ni reconstruyen datos |

No ejecutar pruebas destructivas de almacenamiento en la instalación que se usa a diario sin una copia de seguridad previa. La validación real de Android Keystore y AtomicFile requiere un entorno de prueba dedicado.
