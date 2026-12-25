# Arquitectura de Grabadora

Carpeta = package (`android/app/src/main/java/com/zirakusa/grabadora/`):

| Carpeta | Qué hay |
|---|---|
| `data/` | Lógica pura, con pruebas. `Recording` y `Names` (nombre «yyyyMMdd_HHmmss», nombres seguros, `.m4a`, sin repetidos «(2)»); `Clock` («00:00:03», «1:02:03», «44,77 KB») y `Run` (reloj de grabación que no cuenta las pausas); `Waveform` (nivel desde `getMaxAmplitude`, 20 por segundo, reducir a barras, normalizar, guardar en bytes) y `PeakMeter` (niveles desde muestras PCM); `Markers` (marcas ordenadas, sin dos en el mismo segundo, máx. 99), `Search` (sin acentos, más nuevas primero) y `Selection` (modo selección: qué permite la barra); `Settings` (formato M4A/AMR, calidad AAC 64/128/256 kbps, 44,1/48 kHz, tema, acento) y `MetaStore` (marcas y duración por id). `Format` y `Source` en `Recording.kt`. `Interruptions` (qué evento guarda, pausa o reanuda; no empezar en llamada ni sin 200 MB; regla de 1 s; `InterruptionLog`, `RecorderStatus`), `SearchHistory` (máx. 10, sin repetidos), `Entry.kt` (`WidgetLogic`, `ExternalRequest` con el tope de bytes, `Swipe`, `Tabs`) y `Playing.kt` (`PlayRules`: llamada, foco, auriculares, siguiente/anterior). |
| `ui/` | `RecState` (único dueño del estado: página, lista, pestaña, búsqueda e historial, fila abierta y deslizada, selección y diálogos, lo que suena, ajustes) y `GrabadoraApp` (lista, páginas encima y el panel de grabación que crece desde la cápsula; `AppActions`). |
| `ui/screens/` | `ListScreen` (título grande que se encoge con Buscar y Ajustes, pestañas, avisos, la cápsula «Grabar»), `Rows` (fila con mini-reproductor y deslizar, `Check`, `SourceTabs`, `SearchHistoryChips`), `SelectionParts` (Todo, «N elementos seleccionados», Compartir/Renombrar/Eliminar/Detalles, `ActionDialogs`) y `DetailsDialog`, `RecordSheet` (`RecordPanel`: «Grabando» con ✕ que pregunta, nombre, onda en vivo, «00:00:01», estado, Marcar · pausa · Guardar), `OutsidePanels` (`LockedPanel` y `ForAppPanel`), `WaveViews` (`LiveWave` con regla y cabezal rojo; `FileWave` con marcas y toque para buscar), `PlayerScreen` (−10 s, play, +10 s, 0,5×–2×, marcas), `SettingsScreen` (calidad, grabaciones anteriores, «Conexión IPC con Gateway Hub» y «Dejar que la IA escuche», icono, temas, privacidad, versión) (igual que en las apps hermanas), `Chrome` y `Texts`. Solo pintan y avisan. |
| `ui/theme/` | `Theme`: `ThemeMode` (Sistema de fábrica, Claro, Oscuro, Negro), `Accent` (rojo de fábrica…) y `RecColors`. |
| `mcp/` | Herramientas para Arka por IPC firmado (`HubLinkProvider` sobre `familia` › hub, `FAMILIA.md` §3; `McpMode` las responde): `Access` (READ/WRITE), `RecTools` (`rec_list`, `rec_get`, `rec_status`, `rec_transcript`; con escritura `rec_rename`, y `rec_audio` (audio por partes de `data/Audio.kt`) y `rec_transcribe` solo con «Dejar que la IA escuche las grabaciones», `RecorderData.aiListen`/`read`; nunca rutas, carpetas ni uris; a través de `RecorderData`), `McpHandler` (despacha JSON-RPC, sin HTTP ni tokens), `McpMode` (`LiveData` lee `Library`; `local` para Arka) y `HubLinkProvider` (módulo `rec_`, métodos `link`, `connect`, `disconnect`, `status` y `tool`). |
| `Library.kt` | Las grabaciones: Android 10+ en MediaStore Audio, `Music/Grabadora` (`RELATIVE_PATH`, `IS_PENDING` mientras graba; borrar = papelera en 11+); Android 8–9 en la carpeta de música propia de la app (sin permisos; se comparte con `FileProvider`). `SharedValues` (preferencias «grabadora»). |
| `RecorderService.kt` | Servicio en primer plano de tipo micrófono: `MediaRecorder` AAC/.m4a o AMR-WB/.amr, tope de bytes, muestrea la amplitud cada 50 ms, pausa/reanuda, marcas, descartar, notificación que solo abre el panel (sin botones: otra app podría pulsarlos). Vigila llamadas (modo de audio), foco de audio, micrófono silenciado, apagado/cambio de usuario y espacio, y aplica `Interruptions`; avisa con notificación y en la lista. Lo arrancan el botón rojo de la pantalla o del panel listo, el widget (puerta interna no exportada) y «Grabar para otra app»: siempre un toque de la persona. La orden `ACTION_RECORD` de `MainActivity` (exportada: cualquier app puede enviarla) solo abre el panel listo (`RecState.ready`, `ReadyPanel`), nunca el micrófono. |
| `RecordWidget.kt` / `RecordFromWidgetActivity.kt` | Widget 2×1 (`RemoteViews`, `WidgetLogic`) y su pantalla invisible que arranca el micrófono con el toque. Acceso directo estático en `res/xml/shortcuts.xml`. |
| `RecordForAppActivity.kt` | Petición estándar «grabar sonido» (`MediaStore.Audio.Media.RECORD_SOUND_ACTION`, tope `EXTRA_MAX_BYTES`/`EXTRA_SIZE_LIMIT`); devuelve el archivo con permiso de lectura, solo a la petición para la que se grabó (`Session.request`), y enseña qué app la pide. |
| `RecordPanelActivity.kt` | Toque de la notificación: sobre la pantalla de bloqueo solo el panel; desbloqueado, la app. |
| `Session.kt` | La grabación en curso (estado de Compose): nombre, reloj, niveles, marcas. El servicio escribe, la hoja lee. |
| `PlayerHub.kt` / `PlaybackService.kt` | El único reproductor (mini-reproductor, reproductor y segundo plano): `MediaSession` con botones del auricular, foco de audio, «ruidoso» (auriculares fuera), nada en llamada (`PlayRules`); servicio en primer plano de tipo reproducción con su notificación. |
| `Playback.kt` / `Waves.kt` | `MediaPlayer` (velocidad con `PlaybackParams`) y las ondas de cada archivo (guardadas al grabar o decodificadas una vez con `MediaCodec`, en `files/waves`). |
| `ArkaTranscribe.kt` | «Transcribir con Arka»: presta a Arka (misma firma) solo ese archivo (permiso de lectura), se enlaza a su `TranscribeService` (Messenger) mientras espera y recibe la respuesta en `TranscriptsProvider` (`<id>.transcripts`, permiso ACT y solo Arka en cada `call`: `transcript_progress` y `transcript_done` solo de lo que se pidió; `pending_transcripts` para «Rellenado» no presta nada, deja una pregunta). La primera respuesta puede traer `reason` (Arka 2: `open_arka`, `busy`): entonces no hay texto en camino. `NotesInbox` crea la nota en Notas (`com.zirakusa.notas.inbox`, `add_note`). Lo puro en `data/Transcripts.kt` (`TranscriptStore`, qué falta, título y cuerpo de la nota); `ui/screens/TranscriptCard.kt` pinta. |
| `Summary.kt` | `SummaryLines` (pura, con prueba) y `SummaryProvider`: grabando ahora, cuántas hay y la última, para la pantalla «Hoy» de Inicio. |
| `AppIcon.kt` | 5 iconos (alias `.Home`, `.HomeClaro`, `.HomeDorado`, `.HomeAzul`, `.HomeVerde`) y la tarjeta para elegirlos. |
| `MainActivity.kt` | Crea el estado; micrófono (explica antes), notificaciones, «Grabaciones anteriores»; órdenes al servicio; acceso directo y `ACTION_RECORD` → panel listo (nunca graba solo); marcas del reproductor (`MetaStore`); sigue a `PlayerHub`; compartir, renombrar y eliminar (pide permiso a Android para las de antes de reinstalar); «Ir al Hub». |

Reglas:
- Texto visible en `res/values/strings.xml` (español) y `values-en`.
- Colores siempre de `RecColors`; el botón de grabar y el cabezal son siempre rojos (`RecColors.Record`).
- Archivos de pantalla de unas 150 líneas como mucho; si crece, se divide.
- `ScreenshotsTest` y `NewScreensTest` usan fechas fijas (noviembre de 2026, Ecuador). Los diálogos se capturan con `captureScreenRoboImage`;
  el de «Renombrar» no tiene captura (su campo de texto no deja a Compose quedarse quieto en Robolectric).

## Ajustes compartidos (módulo `familia/`)
`android/familia` trae los Ajustes que toda la familia copia de Stone: Temas y personalización (`LookPage`: vista previa,
tema, acento con «Mío», tamaño de letra, icono), Pantalla inmersiva, Idioma, Conexión IPC con Gateway Hub, Opiniones y sugerencias (con
«Agitar para reportar» y captura) y «Sobre Grabadora». El tema de la app lo envuelve con `FamiliaHost` y le pasa sus colores;
Ajustes pinta `FamiliaSettingsRows` y abre `FamiliaPageScreen`. **No se edita aquí**: el original vive en Inicio
(`laucher-mcp/android/familia`) y se copia con `python3 tools/sync_familia.py`. Sus pruebas corren con
`:app:testDebugUnitTest`.

## Quién hace cada cosa (1.0.1)
- **Origen:** `data/Origins.kt` (`Origin`, `StartDoor`, `StopDoor`). Cada puerta se nombra en el `Intent` interno (`RecorderService.EXTRA_DOOR`);
  sin puerta, el servicio no graba. Se guarda en `MetaStore` (`o_<id>`), lo pinta `DetailsDialog` y sale en `rec_get` (`origin`).
- **Lo que pide la IA:** `RecTools.ask` → `AskNotes` (notificación sin botones ni nombres) → `data/Requests.kt` (3 a la vez, 5 cada diez
  minutos, una hora) → `ui/AskDesk.kt` y `ui/screens/AskScreen.kt`: la persona lee y confirma lo que se enseñó, una vez, o nada.
- **Lo que sale:** nombres y textos solo por `data/Veil.kt` (`Secrets`, la misma copia que SMS, Teléfono y Filem).
- **Grabación corta del widget:** `ShortTakes`; el aviso abre la app y `ShortTakeDialog` pregunta.
- **`MainActivity` es exportada:** nada de lo que llega en su `Intent` graba, detiene, borra, responde ni enciende (`DoorsTest`).

## Notas de 1.0.0
- `FamiliaApp(..., mcp = false)`: las líneas «[mcp]» de las páginas legales compartidas hablan del relay y OkHttp, que
  Grabadora ya no tiene; su propia privacidad (`privacy_text`) explica la conexión IPC con Arka.
- Sin probar aún en un teléfono real: interrupciones, widget, acceso directo, grabar para otra app, segundo plano con
  auriculares, pantalla de bloqueo, AMR y la pestaña «Otras grabadoras».
