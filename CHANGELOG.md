# Grabadora 1.0.2: por qué Arka no pudo transcribir

> **No probado en un teléfono real.** Pasa las pruebas en el ordenador, con respuestas de Arka simuladas.

- **«Arka está ocupada» y «Arka no estaba abierta»** tienen cada una su mensaje. Arka 2 solo transcribe mientras está
  abierta; antes la tarjeta pedía actualizar Arka aunque no hiciera falta.
- **«Abrir Arka»** cuando el arreglo está en Arka: cerrada, sin modelo de voz o con un modelo que falla.
- Los mensajes sobre el modelo de voz ya no nombran una página de Arka que no existe en Arka 2.
- «Abrir Arka» encuentra también Arka Prueba.
- «Reintentar» ya no se queda fuera de la tarjeta cuando el mensaje es largo.
- Sin permisos nuevos.

**MCP e intenciones:** ninguna nueva. `rec_transcript` da el mismo estado que antes; lo nuevo es el mensaje de la pantalla.

# Grabadora 1.0.1: quién inició cada grabación, y la IA solo propone

> **No probado en un teléfono real.** Pasa las pruebas en el ordenador, con datos inventados y ataques simulados.
>
> **Reduce el riesgo, no lo elimina.** Los códigos en nombres y transcripciones se reconocen por patrones: uno dicho o
> escrito de una forma no prevista puede verse. Una app con permiso de **accesibilidad** puede leer la pantalla y tocar
> por ti: contra eso esta app no puede hacer nada. Una app de inicio que muestre el widget puede pulsarlo igual que tú.

**¿Puede otra app hacer que Grabadora grabe?**
- Se probó cada puerta abierta a otras apps, con el micrófono ya permitido, y **ninguna empieza a grabar sin un toque**: la
  orden «grabar», «grabar sonido», la orden de la cámara, las de la familia y las internas copiadas. El único botón que
  graba al primer toque es el **widget**: dos toques sin querer dejan una grabación de unos segundos.
- **«¿Quién la inició?»** (Detalles de cada grabación): desde dónde se inició y se detuvo (el botón rojo, el panel listo, el
  widget, otra app y cuál, una interrupción) con la hora. Se guarda solo en el teléfono, desde esta versión: de las
  anteriores no se sabe.
- **Grabaciones de menos de 5 segundos con el widget:** se guardan, pero un aviso lo dice y Grabadora pregunta
  «Conservar» o «Descartar».

**Fallos corregidos**
- Si dos apps pedían «grabar sonido», la segunda podía recibir la grabación hecha para la primera, o una anterior. Ahora
  cada petición tiene su número y solo recibe la suya; la pantalla dice **qué app la pide**.
- La notificación de grabación tenía Pausar, Reanudar y Guardar: una app con acceso a las notificaciones podía pulsarlos.
  Ahora solo abre el panel, donde los tocas tú.
- Cualquier app de la familia podía escribir la transcripción de cualquier grabación. Ahora solo Arka, y solo la que se pidió.
- «Rellenado» de Arka recibía hasta 50 audios sin preguntar y sin mirar la conexión. Ahora deja una pregunta en el teléfono.
- El permiso de lectura que se presta a Arka para transcribir se retira al llegar el texto.
- Los toques a través de algo pintado encima no cuentan en el panel listo, en «Grabar para otra app» ni en las preguntas.

**Lo que propone la IA**
- `rec_rename` y `rec_transcribe` **solo proponen**. La notificación no lleva botones ni nombres: abre Grabadora, donde
  lees la grabación (nombre, fecha, duración, peso) y el nombre final, y decides. Si cambió o caducó, no se hace nada.
- Como mucho 3 propuestas esperando y 5 cada diez minutos (`TOO_MANY`); caducan en una hora.
- `rec_get` dice quién inició y detuvo la grabación (`origin`). *Arka: «¿Quién inició la última grabación?».* No hay
  herramienta para grabar, detener, compartir ni borrar.
- El audio sigue saliendo solo con «Dejar que la IA escuche las grabaciones», apagado de fábrica.

**Lo que sale hacia Arka e Inicio**
- Códigos, tarjetas y cuentas en nombres y transcripciones salen como `••••••`, y no se pueden adivinar buscando. **El
  audio, si dejas que la IA lo escuche, sale entero:** ahí nada se tapa.

**Conexión con Arka**
- **Solo tú la enciendes, dentro de Grabadora** (Ajustes › Conexión IPC con Gateway Hub). Arka solo puede pedirlo con una
  notificación que abre esa pantalla.
- **Dura 1, 7 o 30 días** (7 de fábrica). **Al actualizar queda apagada** y la app lo explica una vez.
- **Toda petición va firmada**, siempre. Las versiones de Arka que no firman dejan de funcionar.

**Lo que pierdes:** pausar y guardar desde la notificación (un toque más), un toque más para lo que propone la IA y encender
de nuevo la conexión cada cierto tiempo. Si usas una app que pinta sobre la pantalla (un filtro de luz azul), esos toques
no cuentan mientras esté encima.

# Grabadora 1.0.0: interrupciones, widget, grabar para otras apps y reproducción en segundo plano

> **No probado en un teléfono real.** Todo lo nuevo de esta versión pasa las pruebas unitarias y de pantalla
> (Robolectric), pero nadie lo ha usado aún en un teléfono. Sobre todo las interrupciones (llamadas, otra app con el
> micrófono), el widget, los botones del auricular y el panel sobre la pantalla de bloqueo dependen del teléfono.

## Grabar
- **Interrupciones:** si entra o se contesta una llamada, u otra app toma el micrófono, u otra app empieza a sonar del
  todo, la grabación **se guarda y se detiene**. Un sonido corto (una alarma, una indicación del navegador) la **pausa** y
  sigue sola al terminar («Grabación reanudada»). Al apagar el teléfono o cambiar de usuario, y si se acaba el espacio,
  se guarda. Siempre se dice: un aviso en la lista (con ✕) y una notificación. No empieza ni se reanuda durante una
  llamada, ni con menos de unos 200 MB libres. Todo sin permiso de teléfono (modo de audio, foco de audio y
  micrófono silenciado). Reglas puras en `data/Interruptions.kt`.
- **Menos de un segundo no se guarda** (y se avisa). **✕ en el panel pregunta** «¿Descartar esta grabación?».
- **Formato AMR** en Ajustes › Grabación › Formato: AMR de banda ancha (16 kHz, voz), unas 6 veces más pequeño que M4A.
  M4A (AAC) sigue de fábrica, con su calidad y frecuencia.
- **Widget 2×1:** un toque empieza a grabar, el widget muestra el reloj, otro toque guarda (no en el primer segundo) y
  dice «Guardada» dos segundos. Sin micrófono permitido, abre Grabadora para pedirlo.
- **Acceso directo «Empezar a grabar»** al mantener pulsado el icono: abre el panel listo para grabar, con el botón rojo
  enfocado; empieza al tocarlo (un toque más). **Ninguna otra app puede encender el micrófono:** la orden «grabar» de la
  pantalla principal (que cualquier app puede enviar) solo abre ese panel. El widget sí graba al primer toque porque usa
  una puerta interna, no exportada, que otras apps no pueden abrir.
- **Grabar para otra app:** Grabadora atiende la petición estándar «grabar sonido». Tocas el botón rojo, grabas y, al
  guardar, el archivo vuelve a esa app (solo ese archivo) y también queda en Música › Grabadora. Respeta el tamaño
  máximo que pida la app (al llegar, guarda).
- **Pantalla de bloqueo:** tocar la notificación de grabación con el teléfono bloqueado abre solo el panel de grabación
  (pausa, marcar, guardar, descartar); «Abrir Grabadora» pide desbloquear. Sin permisos nuevos.

## Reproducir
- **En segundo plano:** sigue sonando con la pantalla apagada o fuera de la app, con su notificación (Reproducir/Pausar,
  Detener). **Botones del auricular:** reproducir/pausar, siguiente y anterior grabación.
- **Pausa al desconectar los auriculares** y cuando otro sonido toma el audio. **No reproduce durante una llamada** (lo dice).
- **Marcas en el reproductor:** «Añadir marca» pone una donde va sonando (nunca dos en el mismo segundo) y ✕ en cada
  marca la borra. Se guardan con la grabación.
- Se mantienen la velocidad 0,5×–2×, ±10 s y la transcripción con Arka.

## Pantalla principal
- Título grande que se encoge al desplazar, con Buscar y Ajustes; **un solo botón flotante** (la cápsula roja «Grabar»)
  que crece hasta el panel de grabación.
- **Mini-reproductor en la fila:** un toque abre en la fila la barra, los tiempos, reproducir, compartir y «Abrir
  reproductor»; un segundo toque abre el reproductor completo.
- **Deslizar una fila a la izquierda:** Renombrar y Eliminar (también como acciones del lector de pantalla). Eliminar
  siempre pregunta y va a la papelera del teléfono en Android 11+.
- **Búsquedas recientes** (hasta 10, solo en el teléfono) con «Borrar historial».
- **Pestañas de origen:** «Grabaciones» y, si con «Grabaciones anteriores» (leer audio) hay audios en la carpeta estándar
  «Recordings» del teléfono, «Otras grabadoras». Con una sola, no hay barra de pestañas.

## Otros
- La política de privacidad de la app ya no habla de relay ni tokens (Grabadora solo habla con Arka por IPC firmado) y
  las páginas legales compartidas ya no muestran las líneas del Modo MCP con relay ni OkHttp, que Grabadora no tiene.
- El README decía 0.7.2: ahora dice la versión real.
- **Permisos, todos** (los que Android pregunta van en negrita):
  - **`RECORD_AUDIO`**: el micrófono, solo mientras grabas.
  - **`POST_NOTIFICATIONS`** (Android 13+): la notificación de grabación y de reproducción, y los avisos de interrupción.
  - **`READ_MEDIA_AUDIO`** (Android 13+) y **`READ_EXTERNAL_STORAGE`** (solo hasta Android 12, `maxSdkVersion` 32): solo si
    enciendes «Grabaciones anteriores».
  - `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE` y `FOREGROUND_SERVICE_MEDIA_PLAYBACK` (nuevo en 1.0.0): seguir
    grabando y reproduciendo con la pantalla apagada; Android los concede al instalar.
  - `com.zirakusa.family.permission.ACT` (se declara y se pide): permiso de firma de la familia, solo apps con la misma
    firma (Arka, Inicio).
  - Se **declaran** (no se piden) dos permisos de firma que protegen las puertas de Grabadora: `com.zirakusa.gatewayhub.permission.LINK`
    (la conexión IPC con Arka) y `com.zirakusa.family.permission.SUMMARY` (el resumen para Inicio). Solo los obtienen
    apps firmadas con la misma clave.
  - `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`: lo añade Android solo, para que nadie más reciba los avisos internos.
  - Ninguno de internet, contactos, teléfono, ubicación ni almacenamiento completo.
- **Desinstalar no borra las grabaciones** en Android 10 o posterior (están en Música › Grabadora). La página de
  privacidad de la app lo dice; la línea común de la familia («se borran al desinstalar») se corrige en Grabadora con su
  propia copia.
- Firma: **distinta de 0.7.3** (ver «Firma» abajo).

## MCP e intenciones en Arka
- **Nueva `rec_status`** (solo lectura): si está grabando ahora (estado, nombre, segundos, marcas, pausa por otro
  sonido), el formato de Ajustes y las últimas interrupciones con su fecha. Nunca empieza ni para nada.
  Arka: «¿Está grabando Grabadora?», «¿Por qué se cortó mi grabación?», «¿En qué formato graba Grabadora?».
- **La IA solo escucha con el interruptor encendido, o cuando tocas «Transcribir con Arka» en una grabación.** Ese botón
  es la única excepción: le presta esa grabación a Arka para que la escriba en el teléfono, sin el interruptor, porque lo
  pides tú con un toque. Aun así, por MCP el texto solo se enseña con el interruptor encendido.
- **`rec_transcribe` necesita el interruptor** «Dejar que la IA escuche las grabaciones», como `rec_audio` (le presta el
  audio a Arka); apagado responde `NOT_ALLOWED`. «Rellenado» tampoco recibe audios con el interruptor apagado.
- **`rec_get` y `rec_rename` ya no dicen la carpeta** (`location`): ninguna herramienta da rutas, carpetas ni uris.
- Por dentro: el código de servidor HTTP, tokens y relevo que quedaba de 0.6 se quitó; las respuestas MCP solo salen por
  el IPC firmado.
- `rec_audio` y `rec_rename` entienden `.amr` (`mime_type` `audio/amr`; el nombre conserva su terminación).
- **Sin herramienta, a propósito:** añadir y borrar marcas en el reproductor (las pone la persona mientras escucha; la
  IA las lee en `rec_get`), widget, acceso directo, grabar para otra app y pantalla de bloqueo (la IA nunca
  graba: solo la persona); descartar y eliminar (la IA nunca borra); reproducción, mini-reproductor y auricular (reproducir
  en el teléfono no se expone); búsquedas recientes y pestañas (estado de la pantalla; las otras carpetas son de otras
  apps y Arka no las ve).

## Firma
Este APK está firmado con la clave de depuración de este entorno (SHA-256 `63:C0:40:4F…:86:CD`), que **no es la de 0.7.3**
(`34:B8:87:16…:82:D4`); esa clave no estaba disponible. Por eso **hay que desinstalar Grabadora 0.7.3 una vez** antes de
instalar 1.0.0 (Android no deja actualizar con otra firma).
- **Las grabaciones sobreviven** en Android 10 o posterior: están en Música/Grabadora del teléfono, no dentro de la app.
  Tras reinstalar, Android las cuenta como «de antes»: enciende Ajustes › «Grabaciones anteriores» (leer audio) para
  verlas; renombrarlas o borrarlas pedirá permiso a Android.
- **Se pierden** los ajustes, las marcas, las ondas guardadas y los textos de Arka (viven dentro de la app). Las ondas se
  vuelven a calcular al abrir cada grabación.
- **Android 8–9:** ahí las grabaciones están en la carpeta propia de la app, que Android borra al desinstalar. Cópialas
  antes (por ejemplo, compartiéndolas) si usas esas versiones.
- La conexión con Arka y el resumen de Inicio usan permisos de firma: solo funcionan si Arka e Inicio están firmados con
  la misma clave que este APK.

# Grabadora 0.7.3: estados y errores

- **Silueta de carga:** al abrir Grabadora se ve la forma de la lista mientras lee las grabaciones (antes salía «Sin grabaciones» un instante aunque las hubiera).
- **Lista que no se puede leer:** «No se pudieron leer las grabaciones» con «Reintentar» y «Volver» (antes, «Sin grabaciones» sin más).
- **Grabación que no se puede reproducir:** el reproductor lo dice con «Volver» y «Reintentar» (antes, un aviso que se iba solo y un reproductor que no sonaba).
- **Micrófono negado o grabación fallida:** el motivo queda en la lista, sobre el botón rojo, hasta el siguiente intento o hasta cerrarlo con ✕ (antes, un aviso que se iba solo).
- **Renombrar:** «Escribe un nombre con letras o números.» sale bajo el campo en cuanto el nombre no sirve, y Renombrar no hace nada hasta corregirlo (antes, un aviso al final).
- «Sin resultados» al buscar ahora dice qué probar.
- Sin herramienta MCP ni intención en Arka: son estados de la pantalla.

## Arka contesta al momento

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

