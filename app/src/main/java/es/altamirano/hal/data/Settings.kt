package es.altamirano.hal.data

import android.content.Context
import es.altamirano.common.secure.SecureFile

/** Los modelos de la nube que se pueden elegir. El primero es el de serie: el rápido, que es lo que pide una interfaz de voz. */
val CLOUD_MODELS = listOf(
    "claude-haiku-5-5" to "Haiku (rápido)",
    "claude-sonnet-5-6" to "Sonnet (más capaz, más lento)",
)

/**
 * Los ajustes. La clave de Anthropic va cifrada con el Keystore ([SecureFile], alias «hal»: no
 * cambiarlo) y no entra en las copias de seguridad; lo demás, en preferencias corrientes.
 */
class Settings(context: Context) {
    private val secret = SecureFile(context, "clave.bin", "hal")
    private val prefs = context.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    /** La clave de la API de Anthropic, o vacío si aún no se ha puesto. */
    var apiKey: String
        get() = secret.read().orEmpty()
        set(value) { if (value.isBlank()) secret.clear() else secret.write(value.trim()) }

    var model: String
        get() = prefs.getString("modelo", null)?.takeIf { id -> CLOUD_MODELS.any { it.first == id } } ?: CLOUD_MODELS.first().first
        set(value) = prefs.edit().putString("modelo", value).apply()

    /** Usar el modelo del móvil (Gemini Nano) para lo sencillo y cuando no hay red. */
    var local: Boolean
        get() = prefs.getBoolean("modelo_local", true)
        set(value) = prefs.edit().putBoolean("modelo_local", value).apply()

    /** Pedir el modelo en pruebas de AICore: las llamadas a funciones piden Gemini Nano 4, que en muchos móviles sólo está ahí. */
    var localPreview: Boolean
        get() = prefs.getBoolean("modelo_local_pruebas", false)
        set(value) = prefs.edit().putBoolean("modelo_local_pruebas", value).apply()

    /** Decir en voz alta las respuestas a lo que se pidió hablando. */
    var aloud: Boolean
        get() = prefs.getBoolean("en_voz_alta", true)
        set(value) = prefs.edit().putBoolean("en_voz_alta", value).apply()

    /** Los permisos se piden una vez por las buenas; después, desde los ajustes. */
    var askedPermissions: Boolean
        get() = prefs.getBoolean("permisos_pedidos", false)
        set(value) = prefs.edit().putBoolean("permisos_pedidos", value).apply()

    /** Si ya se pidió un permiso alguna vez: tras dos negativas Android deja de preguntar y hay que mandar a la ficha de la app. */
    fun wasAsked(permission: String): Boolean = prefs.getBoolean("pedido_$permission", false)

    fun markAsked(permission: String) = prefs.edit().putBoolean("pedido_$permission", true).apply()
}
