# Sin publicar

- **Nuevo: Transcripción con Arka.** En el reproductor, «Transcribir con Arka»: Grabadora ya sabe a dónde mandar el
  audio. Arka lo escribe con Whisper en el teléfono (sin internet), con el avance a la vista; si sales, sigue con una
  notificación. Al terminar: el texto (con desplazamiento), **Copiar**, **Enviar a Notas** y **Borrar y enviar a Notas**
  (pregunta antes; la nota se crea primero y solo entonces se borra, que en Android 11+ va a su papelera). Avisa si
  Arka no está instalado o aún no tiene modelo Whisper. Con «Rellenado» de Arka, las grabaciones sin texto se escriben
  solas mientras el teléfono carga.
- **MCP:** `rec_transcript` (estado y texto) y `rec_transcribe` (pedirlo, lectura y escritura). El texto solo sale con
  «Dejar que la IA escuche las grabaciones» encendido, igual que el audio. Lucía: «qué dice la grabación reunión» y
  «transcribe la grabación reunión».

# Grabadora 0.5.0

- **Ajustes de Stone, compartidos por toda la familia** (módulo `familia`, el mismo código en todas las apps): Ajustes
  suma **Personalización** (Temas y personalización, **Pantalla inmersiva**, Idioma), **Sistema** (Modo MCP, que abre Arka) y **Ayuda y
  acerca de Grabadora** (**Opiniones y sugerencias**, **Sobre Grabadora**).
- **Temas y personalización** en su propia página, como en Stone: vista previa en vivo, tema, color de acento con la
  paleta y el mezclador **«Mío»** (cualquier color), **tamaño de letra**, icono de la app y «Restablecer personalización».
- **Nueva: Pantalla inmersiva**: oculta las barras del sistema en toda la app (apagada de fábrica). Android las muestra
  un instante al deslizar desde el borde.
- **Nuevo: Idioma** dentro de la app (Español o English); se abre de nuevo en el elegido.
- **Nueva: Opiniones y sugerencias** (de Stone): reportar error (con categoría), sugerir función o enviar opinión, hasta
  4 capturas y, si quieres, versión, Android y pantalla. Nada se envía solo: eliges la app para compartirlo.
- **Nuevo: Agitar para reportar** (encendido de fábrica, se apaga en Opiniones y sugerencias): una sacudida deliberada
  abre «Reportar error» con la captura de lo que estabas viendo ya adjunta (queda en la memoria temporal de la app).
- **Nueva: Sobre Grabadora**: icono, versión, Calificarnos (GitHub), Política de privacidad, Términos de servicio y Licencias
  de código abierto.

