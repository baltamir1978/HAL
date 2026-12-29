package es.altamirano.hal.core

import java.text.Normalizer

/** Quién piensa una frase: el modelo del móvil, la nube o nadie (no hay ninguno listo). */
enum class Route { LOCAL, CLOUD, NONE }

object Router {
    /**
     * Con los dos listos, lo sencillo (una orden de un paso) se queda en el móvil y lo demás va a la
     * nube. Si sólo hay uno, ese. La duda se resuelve hacia la nube: equivocarse de modelo hacia arriba
     * cuesta unos céntimos; hacia abajo, una orden mal hecha.
     */
    fun route(text: String, localReady: Boolean, cloudReady: Boolean): Route = when {
        localReady && cloudReady -> if (looksSimple(text)) Route.LOCAL else Route.CLOUD
        cloudReady -> Route.CLOUD
        localReady -> Route.LOCAL
        else -> Route.NONE
    }

    fun looksSimple(text: String): Boolean {
        val plain = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
        val words = plain.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
        if (words.isEmpty() || words.size > MAX_WORDS) return false
        if ('?' in text || HARD.any { it in words } || HARD_PHRASES.any { it in plain }) return false
        return EASY.any { it in words }
    }

    private const val MAX_WORDS = 10

    private val EASY = setOf(
        "llama", "llamar", "llamame", "telefonea", "marca",
        "alarma", "despiertame", "temporizador", "cronometro", "avisame",
        "abre", "abrir", "abreme",
        "pausa", "pausar", "para", "sigue", "continua", "siguiente", "anterior", "salta",
        "llevame", "ruta", "navega",
    )

    /** Con esto dentro ya no es una orden de un paso: hay que redactar, leer, buscar o encadenar. */
    private val HARD = setOf(
        "resume", "resumen", "redacta", "escribe", "escribele", "explica", "explicame", "busca", "buscame",
        "mensaje", "whatsapp", "telegram", "correo", "email", "sms", "dile", "contesta", "responde",
        "que", "cual", "cuando", "cuanto", "cuanta", "donde", "como", "quien", "porque", "si",
        "luego", "despues", "tambien", "ademas", "mientras",
    )
    private val HARD_PHRASES = listOf(" y luego ", " y despues ", " por que ")
}
