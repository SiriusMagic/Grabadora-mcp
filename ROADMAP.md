# Plan de Grabadora

Lo que falta o no se hará, con el motivo. Lo hecho está en `CHANGELOG.md`.

## Imposible para una app normal

- **Grabar llamadas.** Android no deja que una app normal grabe el audio de una llamada: solo el marcador del sistema o
  apps con privilegios del fabricante pueden. Grabadora no lo intentará (ni con trucos de accesibilidad ni con el
  altavoz). Lo que sí hace: si el marcador del teléfono guarda llamadas en la carpeta estándar «Recordings», con
  «Grabaciones anteriores» (leer audio) encendido aparecen en la pestaña «Otras grabadoras».

## Funciones del fabricante sin alternativa local (no se harán)

- **Isla o cápsula de estado del fabricante.** Es un servicio del sistema de esa marca. La alternativa ya existe: la
  notificación en curso con cronómetro, visible también en la pantalla de bloqueo.
- **Pantalla exterior de plegables.** Necesita la API privada del fabricante; no hay forma estándar.
- **Tarjeta de pantalla de bloqueo / «pantalla cero» del fabricante.** Servicio privado. Lo esencial lo cubre el panel de
  grabación sobre la pantalla de bloqueo (1.0.0).
- **Control por el asistente de voz del fabricante.** Servicio privado. Arka lo sustituye por MCP (`rec_list`,
  `rec_status`…), y por diseño nunca puede empezar a grabar.
- **Traducción del texto y resúmenes con modelo del fabricante.** Sin modelo propio ni nube: Arka puede leer
  `rec_transcript` y escribir un resumen en Notas.
- **Descarga de modelos de voz e idiomas.** Lo hace Arka (Whisper), no Grabadora.

## Ideas posibles (no hechas)

- **Reducción de ruido** con el `NoiseSuppressor` del sistema cuando el chip lo trae (apagada de fábrica). Falta probar en
  teléfonos reales si mejora o estropea la voz.
- **Silenciar el timbre mientras graba** (pasar a vibración y volver). Cambia un ajuste del teléfono; necesita un
  interruptor propio y pruebas reales antes de ofrecerlo.
- **«Elegir audio» para otras apps** (`GET_CONTENT` de audio): dar una grabación ya hecha a otra app. Hoy solo se atiende
  «grabar sonido».
- **Mini-reproductor con las marcas dibujadas sobre la barra.** Hoy la fila muestra barra, tiempos, reproducir,
  compartir y abrir; las marcas se ven en el reproductor completo.
- **Pestaña de audios de apps de mensajería.** No hay carpeta estándar fiable: no se hará sin una.
- **Recortar, dividir, unir, saltar silencios, repetir, favoritos, etiquetas, carpetas, orden elegible.** La app de
  referencia tampoco los tiene; serían diseño propio.
- **Alarma del reloj = guardar y parar.** No hay una señal estándar de «suena una alarma»: Grabadora la trata como
  cualquier sonido que toma el audio un momento (pausa y sigue sola al terminar).

## Pendiente de comprobar en un teléfono real

Todo lo nuevo de 1.0.0 está probado con pruebas unitarias y de pantalla (Robolectric), **no en un teléfono real**:
interrupciones, widget, acceso directo, grabar para otra app, reproducción en segundo plano con auriculares, panel sobre
la pantalla de bloqueo, AMR y la pestaña «Otras grabadoras».
