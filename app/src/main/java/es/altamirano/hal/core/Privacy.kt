package es.altamirano.hal.core

/**
 * Lo que no sale nunca del móvil hacia la nube, aunque venga dentro del resultado de una herramienta
 * (un SMS leído, una notificación): códigos de un solo uso, números de tarjeta y cuentas bancarias.
 * Lo que dice Bruno con sus palabras no se toca: esto sólo se pasa a lo que devuelven las herramientas.
 */
object Privacy {
    const val HIDDEN = "[oculto]"

    private val CODE_WORDS = Regex(
        "c[oó]digo|clave|contrase[ñn]a|verificaci[oó]n|verification|code|otp|pin\\b|token|password|passcode|2fa",
        RegexOption.IGNORE_CASE,
    )
    private val SHORT_NUMBER = Regex("(?<![\\d+])\\d(?:[ -]?\\d){3,7}(?!\\d)")
    private val CARD = Regex("(?<!\\d)\\d(?:[ -]?\\d){12,18}(?!\\d)")
    private val IBAN = Regex("\\b[A-Z]{2}\\d{2}(?: ?[A-Z0-9]{4}){3,7}(?: ?[A-Z0-9]{1,4})?\\b")

    fun redact(text: String): String {
        var out = IBAN.replace(text, HIDDEN)
        out = CARD.replace(out, HIDDEN)
        // Un número corto sólo es un código si el texto de alrededor habla de códigos o claves:
        // si no, se llevaría por delante horas, precios y portales.
        return out.split('\n').joinToString("\n") { line ->
            if (CODE_WORDS.containsMatchIn(line)) SHORT_NUMBER.replace(line, HIDDEN) else line
        }
    }
}
