# HAL

Pantalla de inicio agéntica para Android: en vez de apps, una conversación. Lo que pides, hablando o
escribiendo, lo hace un agente con herramientas del propio móvil.

- El agente corre **en el móvil**: Claude por la API de Anthropic (con tu clave) y, para órdenes
  sencillas o sin red, Gemini Nano.
- Herramientas de la 0.1: buscar contactos y llamar por nombre, abrir apps, rutas, alarmas,
  temporizadores, música y las apps propias que exponen una puerta `JarvisLink` (droid-common).
- Hace de pantalla de inicio y de asistente del sistema. El cajón de apps queda como salida de emergencia.

## Compilar

Necesita [droid-common](https://github.com/baltamir1978/droid-common) clonado en la carpeta de al lado.

```bash
Tools/instalar-entorno.sh        # JDK, SDK de Android y Gradle, sin sudo (sólo la primera vez)
./gradlew testDebugUnitTest lintDebug assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Puesta en marcha

1. Ajustes de HAL → pega tu clave de la API de Anthropic.
2. Ajustes de HAL → «Elegir HAL como pantalla de inicio» y «como asistente».
3. Da los permisos de micrófono, contactos y llamadas.

El estado real de cada parte (qué está probado y qué no) está en `CLAUDE.md`.
