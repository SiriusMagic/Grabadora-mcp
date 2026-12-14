## Sin publicar

- **Silueta de carga:** al abrir Grabadora se ve la forma de la lista mientras lee las grabaciones (antes salía «Sin grabaciones» un instante aunque las hubiera).
- **Lista que no se puede leer:** «No se pudieron leer las grabaciones» con «Reintentar» y «Volver» (antes, «Sin grabaciones» sin más).
- **Grabación que no se puede reproducir:** el reproductor lo dice con «Volver» y «Reintentar» (antes, un aviso que se iba solo y un reproductor que no sonaba).
- **Micrófono negado o grabación fallida:** el motivo queda en la lista, sobre el botón rojo, hasta el siguiente intento o hasta cerrarlo con ✕ (antes, un aviso que se iba solo).
- **Renombrar:** «Escribe un nombre con letras o números.» sale bajo el campo en cuanto el nombre no sirve, y Renombrar no hace nada hasta corregirlo (antes, un aviso al final).
- «Sin resultados» al buscar ahora dice qué probar.
- Sin herramienta MCP ni intención en Arka: son estados de la pantalla.

# Grabadora (sin publicar): Arka contesta al momento

- Al tocar «Transcribir con Arka», la tarjeta pasa enseguida a «Arka está preparando el modelo de voz…» con una barra en
  movimiento, y luego muestra el porcentaje. Antes se quedaba en «Esperando a Arka…» hasta que Arka terminaba el primer
  bloque de 30 s, lo que con un modelo grande tardaba minutos y parecía que no había respuesta. Necesita la próxima Arka
  (rama `feat/arka-asistente-grabadora`); con una Arka anterior todo sigue igual que antes.

# Grabadora 0.7.2: ya no se queda «Esperando a Arka…»

- Si Arka se cierra mientras transcribe, la tarjeta lo dice al momento («Arka se cerró mientras transcribía») y deja
  reintentar, en vez de esperar media hora. Si Arka pasa 20 minutos sin dar señales (también si Grabadora se cerró
  mientras tanto), la tarjeta pasa a «Arka dejó de responder» con «Reintentar». Arka 0.10.4 corrige el cierre.

# Grabadora 0.7.1: por qué no se pudo transcribir

- Cuando Arka no puede escribir una grabación, Grabadora ahora dice **en qué paso falló** y qué hacer: no pudo abrir el
  modelo de voz, no tuvo permiso para leer el audio, no pudo leerlo, formato desconocido, Whisper falló o Arka rechazó la
  petición. Antes solo decía «No se pudo transcribir esta grabación». Necesita Arka 0.10.2.

# Grabadora 0.7.0: conexión IPC con Gateway Hub

- **Sin Modo MCP, relay ni tokens:** las herramientas de Grabadora solo llegan a **Arka (Gateway Hub)** por IPC nativo de
  Android firmado (`FAMILIA.md` §3): solo el paquete oficial de Arka con la misma firma, cada petición firmada con
  HMAC-SHA256 por sesión y sin puertos ni enlace público.
- **Ajustes › «Conexión IPC con Gateway Hub»:** un interruptor (apagado de fábrica), «Ir al Hub» y las últimas llamadas
  (cuándo, qué herramienta, resultado; nunca argumentos ni respuestas). Si Arka deja de llegar a Grabadora, enciéndelo.
- Se borran del teléfono el token y la clave del relay que guardaba la versión anterior.
- **Sin permiso de internet:** Grabadora ya no lo necesita.

# Grabadora 0.6.0

- **Nuevo: Transcripción con Arka.** En el reproductor, «Transcribir con Arka»: Grabadora ya sabe a dónde mandar el
  audio. Arka lo escribe con Whisper en el teléfono (sin internet), con el avance a la vista; si sales, sigue con una
  notificación. Al terminar: el texto (con desplazamiento), **Copiar**, **Enviar a Notas** y **Borrar y enviar a Notas**
  (pregunta antes; la nota se crea primero y solo entonces se borra, que en Android 11+ va a su papelera). Avisa si
  Arka no está instalado o aún no tiene modelo Whisper. Con «Rellenado» de Arka, las grabaciones sin texto se escriben
  solas mientras el teléfono carga.
- **MCP:** `rec_transcript` (estado y texto) y `rec_transcribe` (pedirlo, lectura y escritura). El texto solo sale con
  «Dejar que la IA escuche las grabaciones» encendido, igual que el audio. Lucía: «qué dice la grabación reunión» y
  «transcribe la grabación reunión».
- **Historial de accesos del Modo MCP:** cada petición que llega por el enlace público, o desde otra app del
  teléfono, queda anotada: cuándo, desde qué dirección, la respuesta (401 token equivocado, 429 demasiadas…) y qué
  herramienta se pidió; nunca el token ni los argumentos. Las últimas 200, solo en el teléfono y fuera de copias.
  Solo Arka (misma firma) lo lee y lo muestra en MCP › Puertos, con aviso si alguien insiste. Esta app no abre
  ningún puerto: solo el hub, con su token, llega a ella por el relay.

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

