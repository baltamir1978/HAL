package es.altamirano.hal.ui

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.net.NetworkCapabilities
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import es.altamirano.hal.core.Agent
import es.altamirano.hal.core.Catalog
import es.altamirano.hal.core.Claude
import es.altamirano.hal.core.Hands
import es.altamirano.hal.core.Mind
import es.altamirano.hal.core.Prompt
import es.altamirano.hal.core.Turn
import es.altamirano.hal.data.Settings
import es.altamirano.hal.data.Skills
import es.altamirano.hal.local.Nano
import es.altamirano.hal.net.AnthropicWire
import es.altamirano.hal.voice.Ears
import es.altamirano.hal.voice.Mouth
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Un renglón de la conversación. [note]: quién lo pensó («Gemini Nano», «claude-haiku-5-5»), en pequeño. */
data class Line(val mine: Boolean, val text: String, val note: String = "")

/**
 * La conversación: oír o leer la frase, pensarla (el modelo del móvil o la nube, con las herramientas
 * del móvil) y contestar, por escrito y, si se pidió hablando, en voz alta.
 */
class Talk(private val context: Context, private val scope: CoroutineScope) {
    enum class Phase { Idle, Listening, Thinking, Speaking }

    val settings = Settings(context)
    val lines = mutableStateListOf<Line>()
    var phase by mutableStateOf(Phase.Idle)
        private set
    /** Lo que está haciendo ahora mismo («sistema: llamar»), para enseñarlo mientras piensa. */
    var doing by mutableStateOf("")
        private set
    var level by mutableFloatStateOf(0f)
        private set
    var nanoState by mutableStateOf(Nano.State.Unavailable)
        private set
    /** La imagen elegida como cara de HAL; null = el dibujo animado de serie. */
    var face by mutableStateOf<ImageBitmap?>(null)
        private set

    private val mouth = Mouth(context)
    private val file = File(context.filesDir, "conversacion.json")
    private var job: Job? = null
    private var stop = false
    private var nano: Nano? = null
    private var catalog: Catalog? = null
    private var catalogAt = 0L

    init {
        load()
        refreshNano()
        scope.launch { face = withContext(Dispatchers.IO) { FaceStore.load(context) } }
    }

    /** Pone como cara la imagen elegida. [onDone] recibe si se ha podido leer. */
    fun pickFace(uri: Uri, onDone: (Boolean) -> Unit) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) { FaceStore.save(context, uri) }
            if (ok) face = withContext(Dispatchers.IO) { FaceStore.load(context) }
            onDone(ok)
        }
    }

    fun clearFace() {
        FaceStore.clear(context)
        face = null
    }

    /** Vuelve a mirar el modelo del móvil: al arrancar y al tocar sus ajustes. */
    fun refreshNano() {
        scope.launch {
            nano?.close()
            nano = null
            nanoState = Nano.State.Unavailable
            if (!settings.local) return@launch
            // Crear el cliente falla en móviles sin AICore: entonces, sencillamente, no hay modelo local.
            val fresh = runCatching { Nano(settings.localPreview) }.getOrNull() ?: return@launch
            nano = fresh
            nanoState = fresh.state()
        }
    }

    fun downloadNano(onProgress: (Long) -> Unit) {
        val model = nano ?: return
        scope.launch {
            nanoState = Nano.State.Downloading
            runCatching { model.download(onProgress) }
            nanoState = model.state()
        }
    }

    /** El botón del micrófono: escucha, o corta lo que esté haciendo. */
    fun mic() {
        when (phase) {
            Phase.Idle -> listen()
            Phase.Listening -> stop = true
            Phase.Thinking, Phase.Speaking -> cancel()
        }
    }

    fun listen() {
        if (phase != Phase.Idle) return
        if (!Ears.available(context)) {
            lines += Line(false, "Este móvil no tiene reconocedor de voz. Escríbemelo.")
            return
        }
        stop = false
        phase = Phase.Listening
        job = scope.launch {
            val heard = try {
                Ears.listen(context, { stop }) { level = it }
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            level = 0f
            if (heard.isNullOrBlank()) phase = Phase.Idle else answer(heard, aloud = settings.aloud)
        }
    }

    fun send(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || phase == Phase.Thinking) return
        cancel()
        job = scope.launch { answer(clean, aloud = false) }
    }

    fun cancel() {
        job?.cancel()
        mouth.hush()
        stop = true
        level = 0f
        doing = ""
        phase = Phase.Idle
    }

    fun clear() {
        cancel()
        lines.clear()
        save()
    }

    fun close() {
        cancel()
        mouth.close()
        nano?.close()
    }

    private suspend fun answer(text: String, aloud: Boolean) {
        val past = past()
        lines += Line(true, text)
        save()
        phase = Phase.Thinking
        val outcome = try {
            val key = settings.apiKey
            val cloud = if (key.isNotBlank()) Claude(AnthropicWire(key), settings.model) else null
            val local = nano.takeIf { nanoState == Nano.State.Ready }
            val hands = Hands { tool, args -> Skills.run(context, tool, args) }
            Mind(Agent(hands), local, cloud).answer(
                system = Prompt.SYSTEM,
                catalog = catalog(),
                past = past,
                text = Prompt.withNow(text, NOW.format(Date())),
                localReady = local != null,
                cloudReady = cloud != null && online(),
                onStep = { tool -> doing = "${tool.app.substringAfterLast('.')}: ${tool.order}" },
            )
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            Agent.Outcome("Algo ha fallado: ${e.message ?: e.javaClass.simpleName}", "", 0)
        }
        doing = ""
        val said = outcome.text.ifBlank { "Hecho." }
        lines += Line(false, said, outcome.brain)
        save()
        if (aloud) {
            phase = Phase.Speaking
            mouth.say(said)
        }
        phase = Phase.Idle
    }

    /** Las herramientas del móvil. Preguntar a cada app qué sabe hacer cuesta (las arranca): vale unos minutos. */
    private suspend fun catalog(): Catalog {
        val now = System.currentTimeMillis()
        catalog?.takeIf { now - catalogAt < CATALOG_MS }?.let { return it }
        return Catalog.from(Skills.describe(context)).also { catalog = it; catalogAt = now }
    }

    /** Los últimos intercambios completos (frase y respuesta), que es lo que recuerda el modelo. */
    private fun past(): List<Turn> {
        val turns = ArrayList<Turn>()
        var said: String? = null
        for (line in lines) {
            if (line.mine) said = line.text
            else if (said != null) { turns += Turn(said, line.text); said = null }
        }
        return turns.takeLast(MEMORY_TURNS)
    }

    private fun online(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        return cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    private fun load() {
        runCatching {
            val saved = JSONArray(file.readText())
            for (i in 0 until saved.length()) {
                val o = saved.getJSONObject(i)
                lines += Line(o.optBoolean("yo"), o.optString("texto"), o.optString("nota"))
            }
        }
    }

    private fun save() {
        val keep = lines.takeLast(MAX_LINES)
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    file.writeText(JSONArray(keep.map { JSONObject().put("yo", it.mine).put("texto", it.text).put("nota", it.note) }).toString())
                }
            }
        }
    }

    private companion object {
        const val MAX_LINES = 200
        const val MEMORY_TURNS = 6
        const val CATALOG_MS = 5 * 60_000L
        val NOW = SimpleDateFormat("EEEE d 'de' MMMM 'de' yyyy, HH:mm", Locale.forLanguageTag("es-ES"))
    }
}
