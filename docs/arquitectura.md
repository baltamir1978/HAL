# Proyecto ET — Arquitectura y decisiones

Copia en el repositorio del documento de arquitectura del proyecto «Proyecto ET» de claude.ai, para poder
seguir desde cualquier ordenador. Última actualización: 2026-12-29.

## La visión

Una interfaz de móvil casi inexistente salvo para configurar: sin apps de mensajería, teléfono, calendario,
contactos, reloj, Home Assistant ni correo a la vista. Todo se pide a uno o más agentes. Ejemplo: para llamar lo
dices o pulsas «llamar»; no hay pantalla de teléfono, HAL pregunta a quién y, si no tiene el número, lo busca.

## Decidido (por Bruno)

- **Forma**: lanzador de Android con los papeles del sistema (inicio, asistente; más adelante teléfono y SMS).
  Sin fork de Android por ahora.
- **Dónde corre**: el agente vive en el teléfono. Jarvis (el asistente del servidor de casa) no es el cerebro.
- **Canales que debe cubrir**: teléfono, SMS, Telegram y WhatsApp.
- **WhatsApp**: a través de Jarvis, que ya lo tiene como dispositivo vinculado, por Tailscale. Es la única
  dependencia externa admitida, «y poco más».
- **Modelo**: híbrido. Modelo del móvil para lo sencillo y nube para lo complejo.
- **Nube**: la API de Anthropic con la clave de Bruno, llamada directamente desde el teléfono.
- **Modelo del móvil, por ahora**: Gemini Nano (ML Kit Prompt API). El Pixel 11 Pro está en Android de serie;
  lo de GrapheneOS «ya se verá».
- **Nombre**: la app se llama HAL (`es.altamirano.hal`) y es una app nueva, no una evolución de JarvisDroid.
- **Privacidad al ir a la nube** (aceptada «por ahora»): sólo lo necesario para la tarea; los contactos se
  resuelven en el móvil; credenciales y códigos de un solo uso no salen nunca.
- **Aspecto**: siempre oscuro, sobre negro, con un halo de luz como cara de HAL (elegido entre cuatro bocetos).

## Propuesto (sin validar todavía)

- **Canales en el móvil**: TDLib para Telegram, IMAP/SMTP para el correo, la API de Home Assistant directa por
  Tailscale, y los proveedores del sistema para contactos y calendario.
- **WhatsApp sin Jarvis**: caída a notificaciones y accesibilidad, con la app oculta.
- **Una sola capa de mensajería**: un adaptador por canal; el agente sólo ve conversaciones y contactos.
- **Si se pasa a GrapheneOS**: cambiar Gemini Nano por FunctionGemma afinado sobre LiteRT-LM, y la voz del
  sistema por Whisper y síntesis con sherpa-onnx (ya en JarvisDroid). El modelo y la voz van detrás de interfaces
  (`Brain`, `Ears`, `Mouth`) para que el cambio no toque el resto.
- **Segundo plano**: un servicio en primer plano y la exención de optimización de batería, cuando haya canales
  que tengan que estar siempre vivos.

## Por qué un lanzador y no un fork

Una app normal puede asumir los papeles del sistema y sustituir a las apps de serie. Un fork (o una app
privilegiada en una compilación propia de AOSP) sólo añade la pantalla de bloqueo, la barra de estado, permisos
privilegiados y la palabra de activación eficiente, a cambio de mantener parches mensuales por dispositivo. El
mayor obstáculo, la mensajería cerrada (WhatsApp), no lo resuelve un fork.

Límites conocidos del lanzador: la pantalla de bloqueo, la barra de estado y los ajustes rápidos no se pueden
sustituir; RCS está cerrado a terceros; las apps de banco y de autenticación siguen siendo apps.

## Lo que ya existía y se reutiliza

- **JarvisDroid**: asistente del sistema, bucle de voz, Whisper en el móvil, llamadas con `placeCall`. Pero el
  cerebro está en el servidor: la app graba, envía y ejecuta órdenes.
- **`Skills`** (JarvisDroid): despachador de órdenes `app / orden / args` en JSON. Portado a HAL: es su catálogo
  de herramientas.
- **`JarvisLink`** (droid-common): la puerta por la que cada app propia expone sus órdenes. Sólo acepta al
  paquete de Jarvis con su firma; `docs/droid-common-hal.patch` añade a HAL.
- No está en GitHub el código del servidor de Jarvis (ni su puente de WhatsApp): el adaptador de WhatsApp habrá
  que definirlo con Bruno.

## Hoja de ruta

Hecho (ver `CLAUDE.md` para el estado exacto de cada versión): pantalla de inicio y asistente, bucle agéntico
con Claude y Gemini Nano, herramientas del móvil, contactos y llamada por nombre, ajustes con estado, el halo.

Pendiente, sin orden decidido:

- Papel de teléfono con pantalla de llamada propia; papel de SMS (enviarlos solos).
- Telegram, WhatsApp (por Jarvis), correo, calendario, Home Assistant.
- Las apps propias como herramientas (el parche de droid-common).
- Play: clave de release y prueba interna.
- Modelo y voz que no dependan de Google.

## Abierto

- Qué más no debe salir nunca del teléfono (algún chat o contacto concreto).
- El diseño de las respuestas más allá del texto (tarjetas).
- Si la cara de HAL podrá ser también una imagen elegida por Bruno (rama `cara-imagen`).
