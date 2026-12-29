package es.altamirano.hal.core

import org.json.JSONObject

/** Un intercambio ya terminado: lo que dijo Bruno y lo que se le contestó. Es lo único que se recuerda entre frases. */
data class Turn(val said: String, val answer: String)

/** Lo que contesta el modelo en un paso: texto, herramientas que pide, o las dos cosas. */
data class Reply(val text: String, val calls: List<Call>)

/** Una conversación abierta con un modelo, mientras dura una frase de Bruno y las herramientas que desencadena. */
interface Session {
    suspend fun say(text: String): Reply
    suspend fun results(results: List<Result>): Reply
}

/** Un modelo: Claude por la API o el del móvil. Cada uno traduce las herramientas y el historial a su formato. */
interface Brain {
    val name: String
    suspend fun open(system: String, catalog: Catalog, past: List<Turn>): Session
}

/** Quien hace de verdad lo que pide el modelo (en el móvil, `Skills`). Devuelve siempre JSON, con «error» si no se pudo. */
fun interface Hands {
    suspend fun run(tool: Tool, args: JSONObject): JSONObject
}

/**
 * El bucle: se le pasa la frase al modelo y, mientras pida herramientas, se ejecutan y se le devuelve
 * el resultado. Acaba cuando contesta sin pedir nada o al pasar de [maxSteps] vueltas.
 */
class Agent(private val hands: Hands, private val maxSteps: Int = 8) {
    /** [steps]: cuántas veces pidió herramientas. [gaveUp]: se cortó por pasarse de vueltas. */
    data class Outcome(val text: String, val brain: String, val steps: Int, val gaveUp: Boolean = false)

    suspend fun run(
        brain: Brain,
        system: String,
        catalog: Catalog,
        past: List<Turn>,
        text: String,
        onStep: (Tool) -> Unit = {},
    ): Outcome {
        val session = brain.open(system, catalog, past)
        var reply = session.say(text)
        var steps = 0
        while (reply.calls.isNotEmpty()) {
            if (steps >= maxSteps) {
                return Outcome(reply.text.ifBlank { "Me he liado dando vueltas y lo he dejado. Dímelo de otra manera." }, brain.name, steps, gaveUp = true)
            }
            val results = reply.calls.map { call ->
                val tool = catalog[call.name]
                val json = if (tool == null) {
                    JSONObject().put("error", "no existe la herramienta «${call.name}»")
                } else {
                    onStep(tool)
                    try {
                        hands.run(tool, call.args)
                    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        JSONObject().put("error", e.message ?: e.javaClass.simpleName)
                    }
                }
                Result(call, json)
            }
            reply = session.results(results)
            steps++
        }
        return Outcome(reply.text, brain.name, steps)
    }
}

/**
 * Quién contesta cada frase y qué pasa si falla. Lo sencillo lo intenta el modelo del móvil con sus
 * pocas herramientas; si no llega a hacer nada (no era tan sencillo, o no lo entendió) y hay nube, se
 * le pasa a la nube. Si la nube falla (sin red) y el móvil puede, lo intenta él.
 */
class Mind(private val agent: Agent, private val local: Brain?, private val cloud: Brain?) {
    suspend fun answer(
        system: String,
        catalog: Catalog,
        past: List<Turn>,
        text: String,
        localReady: Boolean,
        cloudReady: Boolean,
        onStep: (Tool) -> Unit = {},
    ): Agent.Outcome {
        val hasLocal = localReady && local != null
        val hasCloud = cloudReady && cloud != null
        return when (Router.route(text, hasLocal, hasCloud)) {
            Route.NONE -> Agent.Outcome(NOT_READY, "", 0)
            Route.LOCAL -> {
                val mine = try {
                    agent.run(local!!, system, catalog.simple, past, text, onStep)
                } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                when {
                    mine != null && mine.steps > 0 -> mine
                    hasCloud -> cloudOr(system, catalog, past, text, onStep) { mine }
                    mine != null -> mine
                    else -> Agent.Outcome("El modelo del móvil ha fallado y no hay conexión con la nube.", local!!.name, 0)
                }
            }
            Route.CLOUD -> cloudOr(system, catalog, past, text, onStep) {
                if (hasLocal) runCatching { agent.run(local!!, system, catalog.simple, past, text, onStep) }.getOrNull() else null
            }
        }
    }

    private suspend fun cloudOr(
        system: String,
        catalog: Catalog,
        past: List<Turn>,
        text: String,
        onStep: (Tool) -> Unit,
        fallback: suspend () -> Agent.Outcome?,
    ): Agent.Outcome = try {
        agent.run(cloud!!, system, catalog, past, text, onStep)
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (e: Exception) {
        fallback() ?: Agent.Outcome("No he podido hablar con la nube: ${e.message ?: e.javaClass.simpleName}", cloud!!.name, 0)
    }

    companion object {
        const val NOT_READY = "Aún no puedo pensar: pon tu clave de Anthropic en los ajustes o activa el modelo del móvil."
    }
}
