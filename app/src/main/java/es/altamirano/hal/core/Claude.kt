package es.altamirano.hal.core

import org.json.JSONArray
import org.json.JSONObject

/** Manda el cuerpo a la API y devuelve la respuesta. Lanza si no hay red. Aparte, para poder probar [Claude] sin red. */
fun interface Wire {
    suspend fun post(body: String): String
}

/**
 * Claude por la API de Anthropic (Messages, con herramientas). Las instrucciones y el catálogo, que
 * se repiten en cada llamada, van marcados para la caché de prompts. Lo que devuelven las herramientas
 * pasa por [Privacy.redact] antes de salir del móvil.
 */
class Claude(private val wire: Wire, private val model: String, private val maxTokens: Int = 1024) : Brain {
    override val name: String get() = model

    override suspend fun open(system: String, catalog: Catalog, past: List<Turn>): Session {
        val tools = JSONArray(catalog.tools.map { it.toAnthropic() })
        if (tools.length() > 0) tools.getJSONObject(tools.length() - 1).put("cache_control", EPHEMERAL)
        val messages = JSONArray()
        for (turn in past) {
            if (turn.said.isBlank() || turn.answer.isBlank()) continue
            messages.put(message("user", turn.said)).put(message("assistant", turn.answer))
        }
        val head = JSONObject()
            .put("model", model)
            .put("max_tokens", maxTokens)
            .put("system", JSONArray().put(JSONObject().put("type", "text").put("text", system).put("cache_control", EPHEMERAL)))
        if (tools.length() > 0) head.put("tools", tools)
        return ClaudeSession(wire, head, messages)
    }

    private class ClaudeSession(private val wire: Wire, private val head: JSONObject, private val messages: JSONArray) : Session {
        override suspend fun say(text: String): Reply {
            messages.put(message("user", text))
            return send()
        }

        override suspend fun results(results: List<Result>): Reply {
            val content = JSONArray()
            for (r in results) {
                val block = JSONObject().put("type", "tool_result").put("tool_use_id", r.call.id)
                    .put("content", Privacy.redact(r.json.toString()))
                if (r.json.has("error")) block.put("is_error", true)
                content.put(block)
            }
            messages.put(JSONObject().put("role", "user").put("content", content))
            return send()
        }

        private suspend fun send(): Reply {
            val body = JSONObject(head.toString()).put("messages", messages).toString()
            val answer = JSONObject(wire.post(body))
            if (answer.optString("type") == "error" || answer.has("error")) {
                throw IllegalStateException(answer.optJSONObject("error")?.optString("message").orEmpty().ifBlank { "la API ha devuelto un error" })
            }
            val content = answer.optJSONArray("content") ?: JSONArray()
            // Lo que contestó se guarda tal cual: los bloques tool_use tienen que volver idénticos.
            messages.put(JSONObject().put("role", "assistant").put("content", content))
            val text = StringBuilder()
            val calls = ArrayList<Call>()
            for (i in 0 until content.length()) {
                val block = content.optJSONObject(i) ?: continue
                when (block.optString("type")) {
                    "text" -> text.append(block.optString("text"))
                    "tool_use" -> calls += Call(block.optString("id"), block.optString("name"), block.optJSONObject("input") ?: JSONObject())
                }
            }
            return Reply(text.toString().trim(), calls)
        }
    }

    companion object {
        const val URL = "https://api.anthropic.com/v1/messages"
        const val VERSION = "2023-06-01"
        private val EPHEMERAL: JSONObject get() = JSONObject().put("type", "ephemeral")

        private fun message(role: String, text: String) = JSONObject().put("role", role).put("content", text)
    }
}
