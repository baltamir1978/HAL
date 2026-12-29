package es.altamirano.hal.core

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer

/** Un parámetro de una herramienta. Todos viajan como texto: así vale el mismo esquema para Claude y para el modelo del móvil. */
data class Param(val name: String, val description: String, val required: Boolean)

/**
 * Una herramienta: algo que el modelo puede pedir que se haga en el móvil. [app] y [order] dicen a quién
 * se le manda (una app compatible, «musica», «sistema», «contactos»); [name] es como la ve el modelo.
 * [simple]: de las pocas que se le dan también al modelo del móvil, que con muchas se pierde.
 */
data class Tool(
    val name: String,
    val description: String,
    val params: List<Param>,
    val app: String,
    val order: String,
    val simple: Boolean = false,
)

/** Lo que pide el modelo y lo que se le contesta. */
data class Call(val id: String, val name: String, val args: JSONObject)
data class Result(val call: Call, val json: JSONObject)

/** Las herramientas que hay ahora mismo en el móvil. */
class Catalog(val tools: List<Tool>) {
    private val byName = tools.associateBy { it.name }

    operator fun get(name: String): Tool? = byName[name]

    /** Sólo las sencillas, para el modelo del móvil. */
    val simple: Catalog get() = Catalog(tools.filter { it.simple })

    companion object {
        /**
         * De la descripción que dan las apps (la de `JarvisLink.describe`, la misma que usa Jarvis:
         * `{app, para, ordenes: [{orden, hace, args: {nombre: explicación}}]}`) a herramientas.
         */
        fun from(apps: JSONArray, simple: Set<String> = SIMPLE): Catalog {
            val out = LinkedHashMap<String, Tool>()
            for (i in 0 until apps.length()) {
                val app = apps.optJSONObject(i) ?: continue
                val appName = app.optString("app").ifBlank { continue }
                val about = app.optString("para")
                // Por dónde se le manda: el paquete si es una app compatible, o su nombre («sistema», «musica»).
                val target = app.optString("paquete").ifBlank { appName }
                val orders = app.optJSONArray("ordenes") ?: continue
                for (j in 0 until orders.length()) {
                    val o = orders.optJSONObject(j) ?: continue
                    val order = o.optString("orden").ifBlank { continue }
                    val name = toolName(appName, order)
                    if (name in out) continue
                    val args = o.optJSONObject("args")
                    val params = args?.keys()?.asSequence()?.map { key ->
                        val text = args.optString(key)
                        Param(key, text, required = !OPTIONAL.containsMatchIn(text))
                    }?.toList().orEmpty()
                    val description = listOf(o.optString("hace"), about.takeIf { it.isNotBlank() }?.let { "($appName: $it)" })
                        .filter { !it.isNullOrBlank() }.joinToString(" ")
                    out[name] = Tool(name, description.take(MAX_DESCRIPTION), params, target, order, name in simple)
                }
            }
            return Catalog(out.values.toList())
        }

        /** El nombre que ve el modelo: «sistema__llamar». Las API sólo admiten letras, números, _ y -, hasta 64. */
        fun toolName(app: String, order: String): String = "${slug(app)}__${slug(order)}".take(64)

        private fun slug(text: String): String =
            Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
                .replace(Regex("[^a-z0-9]+"), "_").trim('_').ifEmpty { "x" }

        private val OPTIONAL = Regex("opcional|por defecto", RegexOption.IGNORE_CASE)
        private const val MAX_DESCRIPTION = 900

        /** Lo que el modelo del móvil resuelve solo: órdenes de un paso, sin redactar ni razonar. */
        val SIMPLE = setOf(
            "contactos__buscar", "sistema__llamar", "sistema__alarma", "sistema__temporizador",
            "sistema__abrir", "sistema__ruta", "musica__control",
        )
    }
}

/** El esquema de una herramienta tal como lo pide la API de Anthropic. */
fun Tool.toAnthropic(): JSONObject {
    val properties = JSONObject()
    for (p in params) properties.put(p.name, JSONObject().put("type", "string").put("description", p.description))
    return JSONObject()
        .put("name", name)
        .put("description", description)
        .put(
            "input_schema",
            JSONObject().put("type", "object").put("properties", properties)
                .put("required", JSONArray(params.filter { it.required }.map { it.name })),
        )
}
