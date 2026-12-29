package es.altamirano.hal.net

import es.altamirano.hal.core.Claude
import es.altamirano.hal.core.Wire
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * La conexión con la API de Anthropic, directa desde el móvil con la clave de Bruno. Devuelve el
 * cuerpo también cuando la API contesta con un error (clave mala, saldo): [Claude] lo lee y lo dice.
 * Sin red lanza `IOException`.
 */
class AnthropicWire(private val key: String) : Wire {
    override suspend fun post(body: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(Claude.URL)
            .header("x-api-key", key)
            .header("anthropic-version", Claude.VERSION)
            .post(body.toRequestBody(JSON))
            .build()
        client.newCall(request).execute().use { it.body.string() }
    }

    private companion object {
        val JSON = "application/json".toMediaType()
        val client: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).callTimeout(120, TimeUnit.SECONDS)
            .build()
    }
}
