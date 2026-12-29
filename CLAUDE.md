# HAL

La pantalla de inicio agéntica de Bruno (Proyecto ET): un lanzador de Android sin apps a la vista, donde todo
se pide hablando o escribiendo y lo hace un agente con herramientas. A diferencia de JarvisDroid, **el cerebro
está en el móvil**: el bucle agéntico corre aquí, contra la API de Anthropic con la clave de Bruno y, para lo
sencillo o sin red, contra Gemini Nano. No depende del servidor de Jarvis.

## Cómo funciona

- **Una frase** (dicha o escrita) → `Talk.answer` → `Mind` elige modelo → `Agent` hace el bucle: el modelo pide
  herramientas, `Skills` las ejecuta en el móvil y se le devuelve el resultado, hasta que contesta.
- **Quién piensa** (`core/Router.kt`): con los dos modelos listos, una orden de un paso («llama a Camino», «pon
  una alarma») se queda en el móvil y lo demás va a la nube. Si el del móvil no llega a hacer nada, o falla, se
  le pasa a la nube; si la nube falla (sin red), lo intenta el del móvil.
- **Herramientas** (`data/Skills.kt`, portado de JarvisDroid, mismo JSON): apps compatibles (`JarvisLink` de
  droid-common), `musica`, `sistema` (llamar, abrir, ruta, alarma, temporizador, SMS escrito) y `contactos`
  (buscar en la agenda). `Catalog.from` convierte esa descripción en herramientas con nombre `app__orden`.
  El modelo del móvil sólo ve las de `Catalog.SIMPLE`.
- **Privacidad**: a la nube va la frase y lo que devuelven las herramientas, pasado por `Privacy.redact`
  (códigos de un solo uso, tarjetas, cuentas). La agenda se busca en el móvil: sólo sale quien coincide.
  La clave de Anthropic va en `SecureFile` (alias `hal`: no cambiarlo).
- **Voz**: reconocedor y sintetizador del sistema (`voice/Voice.kt`). En GrapheneOS sin Google no hay ninguno:
  ahí tocará Whisper y sherpa-onnx, como en JarvisDroid.
- **Roles**: la actividad atiende `HOME` (pantalla de inicio) y `ASSIST` (asistente: pulsación larga del botón
  de encendido, abre escuchando). Se eligen en los ajustes del sistema; hay botones en los de HAL.

## Dónde está cada cosa

- `core/`: lo que se prueba sin Android (`CoreTest.kt`): `Tools` (catálogo), `Agent` y `Mind` (el bucle y a
  quién se le pasa), `Router`, `Privacy`, `Claude` (el protocolo de la API), `Prompt`.
- `data/`: `Skills`, `Contacts`, `Settings`.
- `net/AnthropicWire.kt`: la conexión (OkHttp). `local/Nano.kt`: Gemini Nano (ML Kit GenAI Prompt API).
- `ui/`: `MainActivity`, `Talk` (el estado de la conversación), `HomeScreen`, `Presence` (la cara de HAL),
  `AppsScreen` (el cajón, la salida de emergencia), `SettingsScreen`.

## Cómo se compila

Igual que las demás apps, con droid-common clonado en la carpeta de al lado:
`JAVA_HOME=~/Android/jdk ./gradlew testDebugUnitTest lintDebug assembleDebug`.

## Publicar

Desde el 29-dic-2026 HAL se compila y se firma **en local** (en `plex`, en `~/Proyectos/HAL`), como las demás apps
de Bruno: lo pidió él («compilación local, subir a Play, usar las claves nuestras, lo típico»). Lo común (versiones,
APK a `~/Documentos/Software/HAL-<versión>.apk`, Play en prueba interna, releases) está en `~/Proyectos/CLAUDE.md`.

- **Clave de release**: `~/.android/claves/hal-release.jks` (alias `hal`, RSA 4096, creada el 29-dic-2026), con copia
  en `~/Documentos/Software/ClavesAndroid`. Huella SHA-256 del certificado (dato público):
  `00f9e2a7234574227f35f0bf7b89b07f492b9623f30bb44ab812e78dd83983b8`. Es la que hay que subir a Play con `pepk.jar`
  antes de la primera versión, y la que irá en `HAL_CERT` de droid-common.
- **Compilar**: `JAVA_HOME=~/Android/jdk ANDROID_HOME=~/Android/Sdk ./gradlew --no-daemon -q testDebugUnitTest lintDebug
  bundleRelease assembleRelease` (hace falta `local.properties` con `sdk.dir`). La release con R8 pesa 3,5 MB; el AAB, 4,7 MB.
- **Play**: dada de alta el 29-dic-2026 (con el sí de Bruno) como «HAL», gratis, es-ES, **protección automática
  desactivada**, y con **nuestra clave como clave de firma** (subida con `pepk.jar` antes de la primera versión).
  Id en la consola: `4974832057961947198`. La 0.2 (código 2) está en **prueba interna** con la lista «Bruno»; hasta
  que Play revise la app, en la tienda sale con el nombre temporal «es.altamirano.hal (unreviewed)». Enlace para
  apuntarse: `https://play.google.com/apps/internaltest/4701403208017342567`. Falta por rellenar la ficha y el contenido de
  la aplicación (no hace falta para la prueba interna).
- **`mcp__android__publicar`** ya la conoce (`"HAL"` en `APPS` de `~/Jarvis/android/trabajo.py`): las siguientes
  versiones salen con eso. Pendiente: `HAL_CERT` en droid-common (toca a todas las apps).
- El flujo «Publicar versión» de GitHub Actions (APK de depuración) sigue ahí para cuando no haya `plex` a mano.
  La clave de depuración (`app/debug.keystore`) va en el repositorio a propósito y no sirve para Play.

## Cómo trabajar con Bruno en esto

- **No decidir el diseño a lo loco.** Con la cara de HAL se hizo un muñeco sin preguntar y lo llamó «chapuza»:
  «dame ideas pero no decidas a lo loco». En lo visual, primero bocetos u opciones y que elija él.
- Quiere las cosas concisas. Suele escribir desde el móvil.
- Las decisiones de arquitectura y la hoja de ruta están en `docs/arquitectura.md`.

## Para seguir desde otro ordenador

1. Clonar este repositorio y droid-common en carpetas hermanas; `Tools/instalar-entorno.sh` monta JDK y SDK.
2. Leer `docs/arquitectura.md` (qué se ha decidido) y el «Estado» de aquí abajo (qué está hecho y qué no).
3. Lo siguiente más útil: que Bruno cuente cómo va en el móvil (no ha dicho aún si la 0.1 respondía con su
   clave, si llamaba ni qué decía el estado de Gemini Nano) y arreglar lo que falle.
4. Sin decidir: la rama `cara-imagen` (elegir una imagen propia como cara). Se le ofreció y no contestó.

## Estado

**0.6 (29-dic-2026): por qué falla el modelo del móvil al ejecutar.** Con la 0.5, en modo avión: «¿qué hora es?» lo
contestó Gemini Nano (sin herramientas), pero «abre la cámara» acabó en «No he podido hablar con la nube»: el modelo
del móvil **lanzó una excepción** (si hubiera contestado sin hacer nada, saldría su respuesta) y `Mind` se la callaba.
Ahora, si fallan los dos, la respuesta lleva la traza del fallo del móvil (`Mind.trace`); sólo se lee en voz alta la
primera línea y el texto de las burbujas se puede seleccionar y copiar. **Causa aún sin saber**: sospecha, las
llamadas a funciones (piden Gemini Nano 4, quizá sólo en el modelo en pruebas).

**0.5 (29-dic-2026): arreglado el fallo del modelo del móvil.** La traza de la 0.4 en el Pixel de Bruno acababa en
`zzbcv.<init>` → `requireNonNull` de `MlKitContext.get(SharedPrefManager)`: ML Kit arrancaba sin componentes. Causa:
**R8 (AGP 9) quitaba el constructor de `CommonComponentRegistrar`**, que ML Kit crea por reflexión; la regla que trae
firebase-components no lleva `<init>()`. Arreglado con una regla en `proguard-rules.pro`, y comprobado con `dexdump`
que la release ya lleva `<init>`. **Lo mismo le pasará a cualquier app de Bruno que use ML Kit o Firebase con R8.**
Con la 0.5, en el Pixel 11 Pro de Bruno el estado sale **«Listo»** (modelo estable, sin descargar nada). Por ver: que el modelo conteste y ejecute una orden (las llamadas a funciones no se han probado nunca).

**0.4 (29-dic-2026): la traza del fallo del modelo.** En el Pixel 11 Pro de Bruno (Android de fábrica) la 0.3
enseñó «AICore no contesta: NullPointerException», sin más. Sin adb no hay traza, así que la 0.4 la enseña en los
ajustes (clase, mensaje y ocho marcos, con sus causas) y la deja copiar («Copiar el error»). Además la release va
**sin ofuscar** (`-dontobfuscate`: es código abierto y así las trazas se leen) y **conserva entero ML Kit GenAI**
(`-keep`), por si el fallo era de R8. **No se sabe aún cuál es la causa**: si con la 0.4 sigue fallando, la traza lo dirá.

**0.3 (29-dic-2026): por qué no hay modelo del móvil.** Bruno instaló la 0.2 desde Play en su **Pixel 11 Pro con
Android de fábrica** y los ajustes decían «no está en este móvil» sin más («no me pone cómo descargarlo»). La 0.2 se
tragaba el motivo (`catch` → `Unavailable`). Ahora `Nano.why` guarda lo que contesta AICore (el mensaje y los códigos de
`GenAiException`, o que `checkStatus` da `UNAVAILABLE`), `Talk.nanoWhy` lo lleva a los ajustes, y con el modelo no
disponible salen la explicación (el modelo lo pone AICore, no HAL), «AICore en Play» y «Volver a mirar».
**Sigue sin saberse por qué AICore no da el modelo en ese móvil**: hay que leer lo que enseñe la 0.3.

**0.2 (29-dic-2026; compilada, la interfaz nueva SIN VER EN EL MÓVIL; sin publicar como versión).** Pedido por
Bruno tras instalar la 0.1: «que los botones de permisos cambien si están ya concedidos» y «en vez del texto HAL
una imagen con el aspecto clásico de la película… un poco de gracia».
- **La cara** (`ui/Presence.kt`): un halo, un aro de luz sobre negro, animado según `Talk.Phase` y el nivel de voz.
  Es un dibujo PROPIO. Bruno pidió el aspecto del ordenador de la película: eso no se reproduce (es un diseño
  ajeno); se le dieron cuatro bocetos originales (onda, halo, constelación, terminal) y eligió «el halo, con
  fondo negro». No volver al muñeco con ojos de la primera 0.2 ni acercar el halo al de la película.
- **Siempre oscuro, sobre negro** (`MainActivity`, `themes.xml`): los colores salen del fondo de pantalla, con el
  fondo en negro puro, también de día.
- **Saludo** en la pantalla vacía según la hora, con una frase distinta cada vez (`HomeScreen.QUIPS`).
- **Ajustes con estado** (`StateRow`): pantalla de inicio y asistente por `RoleManager` (con respaldo: quién
  atiende HOME y el ajuste seguro `assistant`), permisos uno a uno, clave y modelo del móvil. Lo hecho sale
  marcado y sin botón que lo pida otra vez; se vuelve a mirar al volver a la pantalla.
- **Firma de depuración fija** (ver «Publicar»). La 0.1 publicada llevaba la clave efímera de GitHub: hay que
  desinstalarla una vez.
- Para publicarla: lanzar «Publicar versión» en GitHub Actions (las notas ya están en `docs/versiones/0.2.md`).

**0.1 (29-dic-2026; compilada, SIN PROBAR EN EL MÓVIL).** Compila a la primera con `testDebugUnitTest lintDebug
assembleDebug`: 30 pruebas del núcleo pasando y lint sin errores (15 avisos, todos de estilo). No se ha
ejecutado en ningún móvil ni emulador: nada de lo de Android está visto funcionando.
- **Lo más frágil**: `local/Nano.kt`. La API es experimental; está escrito contra el ejemplo oficial
  (googlesamples/mlkit, `android/genai`) y compila, pero no se ha llamado nunca al modelo. Las llamadas a
  funciones piden **Gemini Nano 4**: si el Pixel no lo trae de serie, sólo está en el programa de pruebas de
  AICore (interruptor en los ajustes de HAL). Si no está, todo va por la nube.
- **Por ver en el móvil**: que HAL se deje elegir como pantalla de inicio y como asistente, el reconocedor y el
  sintetizador del sistema, la búsqueda de contactos, `placeCall`, y una conversación real con la API.
- **Apps compatibles**: hasta aplicar `docs/droid-common-hal.patch` en droid-common y recompilar las apps, sus
  puertas (`JarvisLink`) no contestan a HAL y no aparecen como herramientas. Falta además poner `HAL_CERT`
  cuando exista la clave de release de HAL.
- Las versiones de `gradle/libs.versions.toml` son las de JarvisDroid; las de ML Kit (`1.0.0`), las del ejemplo.
- El APK de depuración pesa 73 MB (ML Kit y los iconos extendidos sin reducir); la release, con R8, bastante menos.

Fuera de la 0.1: rol de teléfono con pantalla de llamada propia, rol de SMS (enviar solos), Telegram (TDLib),
WhatsApp (puente de Jarvis), correo, calendario, Home Assistant, modelo local sin Google (FunctionGemma) y voz
sin Google. Las decisiones están en `docs/arquitectura.md`.

## Lo siguiente: la 0.7 (decidido el 29-dic-2026, sin empezar)

Bruno pidió «más funciones» y «un front de lanzador real», eligió el boceto **A** («Reloj y halo») y aprobó el
orden. Se paró antes de escribir código: el repositorio está tal cual la 0.6. Los bocetos están en
https://claude.ai/artifact/6T3RNNXN9zfrUrhnH2RtKv (privado).

1. **Frente A** (`ui/Front.kt` nuevo, cambios en `HomeScreen.kt` y `MainActivity.kt`): pantalla negra con el
   reloj grande y fino (HH:mm), la fecha («martes, 29 de diciembre»), una línea de «ahora» (de momento sólo la
   próxima alarma, `AlarmManager.nextAlarmClock`; el tiempo, cuando las apps propias estén enlazadas), el halo
   `Presence` en el centro (tocarlo = micrófono, con el mismo permiso que el botón de ahora) y abajo cuatro
   apps: Teléfono (`TelecomManager.defaultDialerPackage`), Mensajes (`Telephony.Sms.getDefaultSmsPackage`),
   Cámara (`MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA`, que hay que añadir a `<queries>`) y Apps. Deslizar
   hacia arriba abre el cajón; arriba a la derecha, teclado (pasa a la conversación) y ajustes. La
   conversación de hoy queda como segunda vista: se entra al añadirse una línea o con el teclado, y «atrás» o
   el botón de inicio vuelven al frente. Sobran `greeting()` y `QUIPS`.
2. **Jarvis como herramienta** (no se convierte JarvisDroid en lanzador: HAL sigue siendo el lanzador y le
   pasa a Jarvis lo de casa, WhatsApp, correo, altavoz y Plex). `net/JarvisWire.kt`: POST `<url>/movil` con
   `{"texto": …}`, `Authorization: Bearer` y `X-Voz-Aparte: 1`; si la respuesta trae `sigue`, sondear
   `/movil/estado?desde=n`; si hay `aprobaciones`, decir que Jarvis pide confirmación (se contesta en Telegram
   o en su app). Se configura pegando en ajustes el mismo código `jarvis1:` de JarvisDroid (`core/Setup.kt`
   de allí), guardado cifrado en un fichero aparte (no tocar `clave.bin`). La herramienta `jarvis__pedir` sólo
   se describe si está configurado, sólo para la nube (no en `Catalog.SIMPLE`), con una línea en
   `Prompt.SYSTEM`; al cambiar el código, vaciar el catálogo cacheado de `Talk`. Ni la dirección ni la clave
   van al repositorio. Por saber: `/movil` comparte la conversación del móvil con Jarvis, y HAL no atiende las
   `ordenes` que Jarvis mande al móvil.
3. **Gemini Nano al ejecutar acciones sin red**: con la 0.5 en modo avión contestó la hora pero «abre la
   cámara» falló; la 0.6 enseña la traza. Bruno no ha vuelto a ver el error: esperar a que lo pegue.
