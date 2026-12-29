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

Subir `versionName`/`versionCode` en `app/build.gradle.kts`, escribir `docs/versiones/<versión>.md` y lanzar a mano
el flujo «Publicar versión» en GitHub Actions: crea la etiqueta, la versión y adjunta el APK de depuración. Las
sesiones de Claude en la nube no pueden crear versiones ni etiquetas: lo lanza Bruno.
La clave de depuración (`app/debug.keystore`) va en el repositorio a propósito, para que cada APK se instale
encima del anterior. No es un secreto ni sirve para Play: la de release vive en `~/.android/claves/`.

## Estado

**0.2 (29-dic-2026; compilada, la interfaz nueva SIN VER EN EL MÓVIL).** Pedido por Bruno tras instalar la 0.1:
«que los botones de permisos cambien si están ya concedidos» y «en vez del texto HAL una imagen… un poco de gracia».
- `Presence`: la cara de HAL, dibujada con `Canvas` y animada según `Talk.Phase` y el nivel de voz. Es un dibujo
  PROPIO: no reproducir el aspecto del ordenador de la película (pidió ese; se le dio uno original).
- Ajustes: cada cosa enseña su estado (`StateRow`); papeles por `RoleManager` (con respaldo: quién atiende HOME y
  el ajuste seguro `assistant`), permisos uno a uno; se vuelven a mirar al volver a la pantalla.
- Firma de depuración fija (ver «Publicar»). La 0.1 publicada llevaba la clave efímera de GitHub: hay que
  desinstalarla una vez.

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
sin Google. Las decisiones están en el documento de arquitectura del proyecto «Proyecto ET» de claude.ai.
