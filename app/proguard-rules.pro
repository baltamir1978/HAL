# OkHttp y ML Kit traen sus reglas.

# Código abierto: sin ofuscar, para que las trazas que enseña la app se lean tal cual.
-dontobfuscate
# ML Kit GenAI (API experimental): entero, por si R8 le quita algo que usa por reflexión. El 29-dic-2026 la 0.3
# daba NullPointerException al mirar el modelo en un Pixel 11 Pro y no se sabía de dónde.
-keep class com.google.mlkit.genai.** { *; }
-keep class com.google.android.gms.internal.mlkit_genai_prompt.** { *; }
-keep class com.google.android.gms.internal.mlkit_genai_common.** { *; }
-keep class com.google.android.gms.internal.mlkit_genai_schema.** { *; }

# La causa del NullPointerException de la 0.3 y la 0.4: ML Kit crea sus registradores por reflexión con el
# constructor sin argumentos, y la regla que trae firebase-components (`-keep class * implements ComponentRegistrar`,
# sin miembros) ya no lo conserva con el R8 de AGP 9. Sin él no se registra ningún componente y
# `MlKitContext.get(SharedPrefManager)` da null.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
