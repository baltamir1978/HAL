package es.altamirano.hal.local

import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.ExperimentalGenAiApi
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.common.FunctionArgValue
import com.google.mlkit.genai.common.FunctionCall
import com.google.mlkit.genai.prompt.Content
import com.google.mlkit.genai.prompt.FunctionCallPart
import com.google.mlkit.genai.prompt.FunctionResponsePart
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.GenerateContentResponse
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.ModelPreference
import com.google.mlkit.genai.prompt.ModelReleaseStage
import com.google.mlkit.genai.prompt.SystemInstruction
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.content
import com.google.mlkit.genai.prompt.generateContentRequest
import com.google.mlkit.genai.prompt.generationConfig
import com.google.mlkit.genai.prompt.modelConfig
import com.google.mlkit.genai.schema.tools.FunctionDeclaration
import com.google.mlkit.genai.schema.tools.FunctionSchema
import com.google.mlkit.genai.schema.tools.FunctionType
import es.altamirano.hal.core.Brain
import es.altamirano.hal.core.Call
import es.altamirano.hal.core.Catalog
import es.altamirano.hal.core.Reply
import es.altamirano.hal.core.Result
import es.altamirano.hal.core.Session
import es.altamirano.hal.core.Tool
import es.altamirano.hal.core.Turn
import org.json.JSONObject

/**
 * El modelo del móvil: Gemini Nano por la Prompt API de ML Kit (AICore). No sale nada del teléfono.
 *
 * Es una API experimental y las llamadas a funciones piden Gemini Nano 4, que en muchos móviles
 * sólo está en el programa de pruebas de AICore ([preview]). Si el modelo no está o falla, quien
 * llama ([es.altamirano.hal.core.Mind]) pasa la frase a la nube.
 *
 * Escrito contra el ejemplo oficial (googlesamples/mlkit, android/genai) y SIN probar en un móvil.
 */
@OptIn(ExperimentalGenAiApi::class)
class Nano(preview: Boolean) : Brain {
    override val name = "Gemini Nano"

    private val model: GenerativeModel = Generation.getClient(
        generationConfig {
            modelConfig = modelConfig {
                releaseStage = if (preview) ModelReleaseStage.PREVIEW else ModelReleaseStage.STABLE
                preference = ModelPreference.FAST
            }
        },
    )

    enum class State { Ready, Downloadable, Downloading, Unavailable }

    /** Por qué no hay modelo, tal como lo cuenta AICore: para enseñarlo en los ajustes en vez de callarlo. */
    var why: String? = null
        private set

    suspend fun state(): State = try {
        why = null
        when (model.checkStatus()) {
            FeatureStatus.AVAILABLE -> State.Ready
            FeatureStatus.DOWNLOADABLE -> State.Downloadable
            FeatureStatus.DOWNLOADING -> State.Downloading
            else -> State.Unavailable.also { why = "AICore contesta que este móvil no tiene ese modelo." }
        }
    } catch (e: Exception) {
        why = explain(e)
        State.Unavailable
    }

    /** Baja el modelo (varios GB, por wifi). Devuelve si ha acabado bien; [onProgress] recibe los bytes bajados. */
    suspend fun download(onProgress: (Long) -> Unit): Boolean {
        var ok = false
        model.download().collect { status ->
            when (status) {
                is DownloadStatus.DownloadProgress -> onProgress(status.totalBytesDownloaded)
                is DownloadStatus.DownloadCompleted -> ok = true
                else -> {}
            }
        }
        return ok
    }

    fun close() = model.close()

    override suspend fun open(system: String, catalog: Catalog, past: List<Turn>): Session {
        // El modelo del móvil no lleva historial de otras frases: lo último se le da escrito con las instrucciones.
        val recent = past.takeLast(2).filter { it.said.isNotBlank() && it.answer.isNotBlank() }
        val context = if (recent.isEmpty()) "" else "\n\nLo último que habéis hablado:\n" + recent.joinToString("\n") { "Bruno: ${it.said}\nHAL: ${it.answer}" }
        return NanoSession(SystemInstruction(system + context), catalog.tools.map { it.toDeclaration() })
    }

    private inner class NanoSession(private val instruction: SystemInstruction, private val tools: List<FunctionDeclaration>) : Session {
        private val history = ArrayList<Content>()
        private var pending: List<FunctionCall> = emptyList()

        override suspend fun say(text: String): Reply {
            val request = generateContentRequest(instruction, TextPart(text)) {
                if (tools.isNotEmpty()) setTools(tools)
                temperature = TEMPERATURE
            }
            history.clear()
            history.addAll(request.contents)
            return read(model.generateContent(request))
        }

        override suspend fun results(results: List<Result>): Reply {
            val calls = pending
            history.add(content(Content.Role.MODEL) { for (c in calls) addPart(FunctionCallPart(c)) })
            history.add(
                content(Content.Role.USER) {
                    // Los resultados llegan en el mismo orden en que se pidieron.
                    results.forEachIndexed { i, r ->
                        val native = calls.getOrNull(i) ?: return@forEachIndexed
                        addPart(FunctionResponsePart(id = native.id, name = native.name, response = r.json.toMap()))
                    }
                },
            )
            val request = GenerateContentRequest.Builder(history)
                .apply {
                    systemInstruction = instruction
                    if (tools.isNotEmpty()) setTools(tools)
                    temperature = TEMPERATURE
                }
                .build()
            return read(model.generateContent(request))
        }

        private fun read(response: GenerateContentResponse): Reply {
            val candidate = response.candidates.firstOrNull()
            pending = candidate?.functionCalls.orEmpty()
            val calls = pending.mapIndexed { i, call -> Call("nano-$i", call.name, call.arguments.toJson()) }
            return Reply(candidate?.text.orEmpty().trim(), calls)
        }
    }

    companion object {
        /** El fallo de AICore en una línea, con sus códigos: es lo que hace falta para saber qué arreglar. */
        fun explain(e: Throwable): String {
            val codes = (e as? GenAiException)?.let { " (error ${it.errorCode}, AICore ${it.aiCoreErrorCode})" } ?: ""
            // Con la traza: un «NullPointerException» a secas no dice de dónde sale.
            val where = generateSequence(e) { it.cause }.take(3).joinToString("\n") { t ->
                t.javaClass.name + (t.message?.let { ": " + it.take(200) } ?: "") + "\n" +
                    t.stackTrace.take(8).joinToString("\n") { "  " + it.className + "." + it.methodName + ":" + it.lineNumber }
            }
            return "AICore no contesta$codes:\n$where"
        }

        private const val TEMPERATURE = 0.2f

        private fun Tool.toDeclaration() = FunctionDeclaration(
            name = name,
            description = description,
            parameters = FunctionSchema(
                type = FunctionType.OBJECT,
                properties = params.associate { it.name to FunctionSchema(type = FunctionType.STRING, description = it.description) },
                required = params.filter { it.required }.map { it.name },
            ),
        )

        fun Map<String, FunctionArgValue>.toJson(): JSONObject {
            val out = JSONObject()
            for ((key, value) in this) {
                when (value) {
                    is FunctionArgValue.StringValue -> out.put(key, value.value)
                    is FunctionArgValue.IntValue -> out.put(key, value.value)
                    is FunctionArgValue.LongValue -> out.put(key, value.value)
                    else -> out.put(key, value.toString())
                }
            }
            return out
        }

        /** El resultado de una herramienta como mapa plano: lo que no es un valor suelto va como texto JSON. */
        fun JSONObject.toMap(): Map<String, Any?> = keys().asSequence().associateWith { key ->
            when (val v = get(key)) {
                is String, is Boolean, is Int, is Long, is Double -> v
                else -> v.toString()
            }
        }
    }
}
