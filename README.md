# Grabadora (grabadora de sonido MCP)

Grabadora de sonido para Android, clara u oscura con acento rojo. Parte de la familia de Stone, Luma, Calculadora,
Notas, Filem, Nivel, Reloj y las demás: tu IA (Claude, ChatGPT…) puede **ver y renombrar tus grabaciones** por MCP,
nunca grabar ni escuchar.

## Estado (1.0.0)

> Lo nuevo de 1.0.0 está probado con pruebas unitarias y de pantalla, **no en un teléfono real**.

- **Grabar:** la cápsula roja «Grabar» se abre en el panel: onda en vivo con regla y cabezal, reloj, pausa, marcas,
  Guardar y ✕ (pregunta antes de descartar). M4A (AAC) o AMR en Música/Grabadora, también con la pantalla apagada
  (notificación con Pausar y Guardar). Menos de un segundo no se guarda.
- **Interrupciones:** una llamada, otra app con el micrófono o que empieza a sonar, apagar el teléfono o quedarse sin
  espacio guardan y detienen; un sonido corto pausa y sigue. Siempre lo dice.
- **Entradas:** widget 2×1, acceso directo «Empezar a grabar», «Grabar para otra app» (con tope de tamaño) y panel sobre la
  pantalla de bloqueo. Siempre las toca la persona; la IA nunca graba.
- **Reproducir:** mini-reproductor en la fila; reproductor con onda y marcas, −10 s / +10 s, velocidad 0,5×–2×; en segundo
  plano con botones del auricular, pausa al desconectar y nunca durante una llamada.
- **Lista:** título que se encoge, búsqueda con búsquedas recientes, pestañas de origen (solo si hay más de una),
  deslizar para Renombrar/Eliminar, selección con Compartir, Renombrar, Eliminar (papelera del teléfono en Android 11+)
  y Detalles.
- **Ajustes:** formato, calidad, frecuencia, grabaciones anteriores, **Conexión IPC con Gateway Hub**, «Dejar que la IA
  escuche las grabaciones», icono, temas, privacidad y versión.
- **Herramientas para Arka (IPC firmado):** `rec_list`, `rec_get`, `rec_status`, `rec_transcript` y, con escritura,
  `rec_rename`, `rec_audio` (solo con el interruptor) y `rec_transcribe`. No hay herramienta para grabar ni para borrar.
- **Resumen para Inicio** en la pantalla «Hoy».
- Permisos: micrófono, notificaciones y, solo si lo pides, leer audio. Sin anuncios ni estadísticas; sin permiso de
  internet. Lo que no se hará (grabar llamadas, funciones del fabricante) está en [`ROADMAP.md`](ROADMAP.md).

APK: [`android/Grabadora-1.0.0.apk`](android/Grabadora-1.0.0.apk) (`com.zirakusa.grabadora`, firmado como el resto de
la familia y Gateway Hub).

## Compilar y probar

```bash
cd android
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
```
