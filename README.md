# Grabadora (grabadora de sonido MCP)

Grabadora de sonido para Android, clara u oscura con acento rojo. Parte de la familia de Stone, Luma, Calculadora,
Notas, Filem, Nivel, Reloj y las demás: tu IA (Claude, ChatGPT…) puede **ver y renombrar tus grabaciones** por MCP,
nunca grabar ni escuchar.

## Estado (1.0.2)

> Lo nuevo de 1.0.1 y 1.0.2 está probado con pruebas unitarias y de pantalla, **no en un teléfono real**.

- **Grabar:** la cápsula roja «Grabar» se abre en el panel: onda en vivo con regla y cabezal, reloj, pausa, marcas,
  Guardar y ✕ (pregunta antes de descartar). M4A (AAC) o AMR en Música/Grabadora, también con la pantalla apagada
  (la notificación solo abre el panel). Detalles dice **quién inició y detuvo** cada grabación. Menos de un segundo no se guarda.
- **Interrupciones:** una llamada, otra app con el micrófono o que empieza a sonar, apagar el teléfono o quedarse sin
  espacio guardan y detienen; un sonido corto pausa y sigue. Siempre lo dice.
- **Entradas:** widget 2×1, acceso directo «Empezar a grabar», «Grabar para otra app» (con tope de tamaño) y panel sobre la
  pantalla de bloqueo. Siempre las toca la persona; la IA nunca graba. El acceso directo y cualquier otra app que pida
  «grabar» solo abren el panel listo, con el botón rojo enfocado: **el micrófono empieza solo con tu toque**. El widget
  graba al tocarlo porque llega por una puerta interna que otras apps no pueden abrir; si dura menos de 5 s, la app
  pregunta si la conservas.
- **Reproducir:** mini-reproductor en la fila; reproductor con onda y marcas (añadir y borrar), −10 s / +10 s, velocidad 0,5×–2×; en segundo
  plano con botones del auricular, pausa al desconectar y nunca durante una llamada.
- **Lista:** título que se encoge, búsqueda con búsquedas recientes, pestañas de origen (solo si hay más de una),
  deslizar para Renombrar/Eliminar, selección con Compartir, Renombrar, Eliminar (papelera del teléfono en Android 11+)
  y Detalles.
- **Ajustes:** formato, calidad, frecuencia, grabaciones anteriores, **Conexión IPC con Gateway Hub** (1, 7 o 30 días), «Dejar que la IA
  escuche las grabaciones», icono, temas, privacidad y versión.
- **Herramientas para Arka (IPC firmado):** `rec_list`, `rec_get`, `rec_status`, `rec_transcript` y, con escritura,
  `rec_rename`, y `rec_audio` y `rec_transcribe` (estas dos solo con «Dejar que la IA escuche las grabaciones»). `rec_rename` y `rec_transcribe` **solo proponen**: lo confirmas tú dentro de
  Grabadora. Los códigos en nombres y textos salen tapados. La IA solo escucha con ese interruptor encendido,
  o cuando tú tocas «Transcribir con Arka» en una grabación (la única excepción: presta esa grabación a Arka). Nunca
  dicen dónde está un archivo (ni ruta, ni carpeta, ni uri). No hay herramienta para grabar ni para borrar.
- **Resumen para Inicio** en la pantalla «Hoy».
- Permisos: micrófono, notificaciones y, solo si lo pides, leer audio (lista completa en el `CHANGELOG.md`). Sin
  anuncios ni estadísticas; sin permiso de internet. Las grabaciones viven en Música › Grabadora: en Android 10 o
  posterior **no se borran al desinstalar** la app. Lo que no se hará (grabar llamadas, funciones del fabricante) está en [`ROADMAP.md`](ROADMAP.md).

APK: [`android/Grabadora-1.0.2.apk`](android/Grabadora-1.0.2.apk) (`com.zirakusa.grabadora`, versión 13).

## Firma (cambia en 1.0.0)

El APK está firmado con la clave de depuración de este entorno (SHA-256 `63:C0:40:4F…:86:CD`), que **no es la de 0.7.3**
(`34:B8:87:16…:82:D4`). La conexión con Arka (Gateway Hub) y el resumen de Inicio usan permisos de firma: **solo funcionan
con apps firmadas con esta misma clave**.

Si tienes 0.7.3: **desinstálala una vez** antes de instalar 1.0.2 (Android no actualiza sobre otra firma).
- **Sobreviven** las grabaciones en Android 10 o posterior (están en Música › Grabadora, fuera de la app). Para verlas
  tras reinstalar, enciende Ajustes › «Grabaciones anteriores» (leer audio); renombrarlas o borrarlas pedirá permiso.
- **Se pierden** los ajustes, las marcas, las ondas guardadas y los textos de Arka (viven dentro de la app).
- **Android 8–9:** las grabaciones están en la carpeta propia de la app y Android las borra al desinstalar. **Cópialas
  antes** (por ejemplo, compartiéndolas).

## Compilar y probar

```bash
cd android
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
```
