# HAL

Pantalla de inicio agéntica para Android: en vez de apps, una conversación. Lo que pides, hablando o
escribiendo, lo hace un agente con herramientas del propio móvil.

> **Estado: 0.1, experimental.** Compila y pasa sus pruebas, pero todavía no está probada en un móvil.

## Qué hace

- **El agente corre en el móvil.** Piensa con Claude por la API de Anthropic (con tu clave) y, para
  órdenes sencillas o sin red, con Gemini Nano. No depende de ningún servidor propio.
- **Herramientas de la 0.1**: buscar contactos y llamar por nombre, abrir apps, rutas, alarmas,
  temporizadores, controlar la música y dejar un SMS escrito.
- **Apps propias**: las que exponen una puerta `JarvisLink`
  ([droid-common](https://github.com/baltamir1978/droid-common)) aparecen solas como herramientas.
- **Pantalla de inicio y asistente del sistema**: la pulsación larga del botón de encendido la abre
  escuchando. El cajón de apps queda como salida de emergencia.
- **Privacidad**: la agenda se busca en el móvil y sólo sale quien coincide; los códigos de un solo
  uso, tarjetas y cuentas se quitan de lo que va a la nube; la clave de la API se guarda cifrada.

## Instalar

Descarga el APK de la [última versión](https://github.com/baltamir1978/HAL/releases) e instálalo.
Pide Android 12 o posterior.

1. Ajustes de HAL → pega tu clave de la API de Anthropic.
2. Ajustes de HAL → «Elegir HAL como pantalla de inicio» y «como asistente».
3. Da los permisos de micrófono, contactos y llamadas.

El modelo del móvil es opcional: las órdenes con Gemini Nano piden Gemini Nano 4, que en muchos
móviles sólo está en el programa de pruebas de AICore. Sin él, todo va por la nube.

## Compilar

Necesita droid-common clonado en la carpeta de al lado.

```bash
Tools/instalar-entorno.sh        # JDK, SDK de Android y Gradle, sin sudo (sólo la primera vez)
./gradlew testDebugUnitTest lintDebug assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Por dentro

Una frase pasa por `Talk` → `Mind` (elige modelo) → `Agent` (el bucle: el modelo pide herramientas,
`Skills` las ejecuta y se le devuelve el resultado). El núcleo (`core/`) no depende de Android y es
lo que cubren las pruebas. El detalle, y qué está probado y qué no, en [`CLAUDE.md`](CLAUDE.md).

## Lo que falta

Pantalla de llamada propia, enviar SMS, Telegram, WhatsApp, correo, calendario, Home Assistant y un
modelo y una voz locales que no dependan de Google.

## Licencia

MIT. Ver [`LICENSE`](LICENSE).
