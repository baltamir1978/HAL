package es.altamirano.hal.core

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** La descripción de las apps tal como la da `Skills.describe` (la de `JarvisLink`). */
private val APPS = JSONArray(
    """[
      {"app":"Tiempo","para":"El tiempo y las mareas.","paquete":"es.altamirano.tiempo",
       "ordenes":[{"orden":"pleamar","hace":"A qué hora es la pleamar.","args":{"puerto":"el puerto (por defecto el último)"}}]},
      {"app":"musica","para":"Reproductores.","ordenes":[
        {"orden":"control","hace":"Manda una tecla.","args":{"accion":"pausa | seguir | siguiente"}}]},
      {"app":"sistema","para":"El propio móvil.","ordenes":[
        {"orden":"llamar","hace":"Llama a un número.","args":{"numero":"el teléfono","nombre":"a quién (opcional)"}},
        {"orden":"alarma","hace":"Pone una alarma.","args":{"hora":"0-23","minuto":"0-59","texto":"opcional"}}]},
      {"app":"contactos","para":"La agenda.","ordenes":[
        {"orden":"buscar","hace":"Busca un contacto.","args":{"nombre":"nombre o parte"}}]}
    ]""",
)

class CatalogTest {
    private val catalog = Catalog.from(APPS)

    @Test fun `cada orden es una herramienta con nombre valido para la API`() {
        assertEquals(listOf("tiempo__pleamar", "musica__control", "sistema__llamar", "sistema__alarma", "contactos__buscar"), catalog.tools.map { it.name })
        assertTrue(catalog.tools.all { Regex("^[a-zA-Z0-9_-]{1,64}$").matches(it.name) })
    }

    @Test fun `el nombre quita tildes y simbolos`() {
        assertEquals("musica__pon_esto", Catalog.toolName("Música", "pon esto!"))
    }

    @Test fun `una app compatible se manda por su paquete y las propias por su nombre`() {
        assertEquals("es.altamirano.tiempo", catalog["tiempo__pleamar"]!!.app)
        assertEquals("sistema", catalog["sistema__llamar"]!!.app)
        assertEquals("llamar", catalog["sistema__llamar"]!!.order)
    }

    @Test fun `lo opcional y lo que tiene valor por defecto no es obligatorio`() {
        val call = catalog["sistema__llamar"]!!
        assertEquals(listOf("numero"), call.params.filter { it.required }.map { it.name })
        assertTrue(catalog["tiempo__pleamar"]!!.params.none { it.required })
    }

    @Test fun `el modelo del movil solo ve las sencillas`() {
        assertEquals(setOf("musica__control", "sistema__llamar", "sistema__alarma", "contactos__buscar"), catalog.simple.tools.map { it.name }.toSet())
    }

    @Test fun `el esquema de Anthropic lleva propiedades de texto y las obligatorias`() {
        val schema = catalog["sistema__alarma"]!!.toAnthropic()
        assertEquals("sistema__alarma", schema.getString("name"))
        val input = schema.getJSONObject("input_schema")
        assertEquals("object", input.getString("type"))
        assertEquals("string", input.getJSONObject("properties").getJSONObject("hora").getString("type"))
        assertEquals(setOf("hora", "minuto"), (0 until input.getJSONArray("required").length()).map { input.getJSONArray("required").getString(it) }.toSet())
    }

    @Test fun `una descripcion rota no tira nada`() {
        assertTrue(Catalog.from(JSONArray("""[{"para":"sin nombre"},{"app":"x"},7,{"app":"y","ordenes":[{"hace":"sin orden"}]}]""")).tools.isEmpty())
    }
}

class PrivacyTest {
    @Test fun `un codigo de un solo uso no sale`() {
        assertEquals("Tu código de verificación es ${Privacy.HIDDEN}. No lo compartas.", Privacy.redact("Tu código de verificación es 482913. No lo compartas."))
        assertEquals("BBVA: clave ${Privacy.HIDDEN} para tu compra", Privacy.redact("BBVA: clave 4829 para tu compra"))
        assertEquals("G-${Privacy.HIDDEN} is your Google verification code", Privacy.redact("G-482913 is your Google verification code"))
    }

    @Test fun `sin hablar de codigos los numeros se quedan`() {
        val text = "Quedamos a las 1830 en el portal 2456, son 1250 euros"
        assertEquals(text, Privacy.redact(text))
    }

    @Test fun `solo se limpia la linea que habla del codigo`() {
        assertEquals("Mesa para 2030\nTu PIN es ${Privacy.HIDDEN}", Privacy.redact("Mesa para 2030\nTu PIN es 9911"))
    }

    @Test fun `tarjetas y cuentas no salen`() {
        assertEquals("Pago con ${Privacy.HIDDEN} hecho", Privacy.redact("Pago con 4111 1111 1111 1111 hecho"))
        assertEquals("Ingresa en ${Privacy.HIDDEN} hoy", Privacy.redact("Ingresa en ES91 2100 0418 4502 0005 1332 hoy"))
    }

    @Test fun `un telefono no es una tarjeta`() {
        assertEquals("Llama al +34 612 345 678", Privacy.redact("Llama al +34 612 345 678"))
    }
}

class RouterTest {
    @Test fun `una orden de un paso se queda en el movil`() {
        for (t in listOf("Llama a Camino", "pon una alarma a las siete", "Abre la cámara", "siguiente", "pausa la música", "llévame a casa", "temporizador de diez minutos")) {
            assertTrue(t, Router.looksSimple(t))
        }
    }

    @Test fun `lo que hay que pensar o redactar va a la nube`() {
        for (t in listOf(
            "¿Qué tiempo hará mañana en Segovia?", "Resume los mensajes de hoy", "Escribe a Marta que llego tarde",
            "Llama a Camino y luego pon una alarma", "Abre la app que uso para las fotos de pájaros cuando salgo al campo los domingos",
            "", "hola",
        )) assertFalse(t, Router.looksSimple(t))
    }

    @Test fun `con uno solo listo no hay eleccion`() {
        assertEquals(Route.CLOUD, Router.route("llama a Camino", localReady = false, cloudReady = true))
        assertEquals(Route.LOCAL, Router.route("resume mis mensajes", localReady = true, cloudReady = false))
        assertEquals(Route.NONE, Router.route("llama a Camino", localReady = false, cloudReady = false))
        assertEquals(Route.LOCAL, Router.route("llama a Camino", localReady = true, cloudReady = true))
        assertEquals(Route.CLOUD, Router.route("resume mis mensajes", localReady = true, cloudReady = true))
    }
}

/** Un modelo de mentira: contesta lo que se le deja en la cola y apunta lo que recibe. */
private class FakeBrain(override val name: String, private val replies: MutableList<Reply>, private val fail: Boolean = false) : Brain {
    val said = ArrayList<String>()
    val got = ArrayList<List<Result>>()
    var tools: List<String> = emptyList()

    override suspend fun open(system: String, catalog: Catalog, past: List<Turn>): Session {
        tools = catalog.tools.map { it.name }
        return object : Session {
            override suspend fun say(text: String): Reply {
                if (fail) throw java.io.IOException("sin red")
                said += text
                return replies.removeAt(0)
            }

            override suspend fun results(results: List<Result>): Reply {
                got += results
                return replies.removeAt(0)
            }
        }
    }
}

private fun call(name: String, vararg args: Pair<String, String>) = Call("id-$name", name, JSONObject(args.toMap()))

class AgentTest {
    private val catalog = Catalog.from(APPS)
    private val done = ArrayList<String>()
    private val agent = Agent(Hands { tool, args ->
        done += "${tool.app}/${tool.order}/${args.optString("numero")}${args.optString("nombre")}"
        when (tool.order) {
            "buscar" -> JSONObject().put("contactos", JSONArray().put(JSONObject().put("nombre", "Camino").put("numero", "+34600111222")))
            "alarma" -> throw IllegalStateException("no hay reloj")
            else -> JSONObject().put("ok", true)
        }
    })

    @Test fun `sin herramientas contesta a la primera`() = runBlocking {
        val brain = FakeBrain("m", mutableListOf(Reply("Hola, Bruno.", emptyList())))
        val out = agent.run(brain, "s", catalog, emptyList(), "hola")
        assertEquals(Agent.Outcome("Hola, Bruno.", "m", 0), out)
        assertTrue(done.isEmpty())
    }

    @Test fun `llamar por nombre encadena buscar y llamar`() = runBlocking {
        val brain = FakeBrain(
            "m",
            mutableListOf(
                Reply("", listOf(call("contactos__buscar", "nombre" to "Camino"))),
                Reply("", listOf(call("sistema__llamar", "numero" to "+34600111222"))),
                Reply("Llamando a Camino.", emptyList()),
            ),
        )
        val seen = ArrayList<String>()
        val out = agent.run(brain, "s", catalog, emptyList(), "llama a Camino") { seen += it.name }
        assertEquals("Llamando a Camino.", out.text)
        assertEquals(2, out.steps)
        assertEquals(listOf("contactos/buscar/Camino", "sistema/llamar/+34600111222"), done)
        assertEquals(listOf("contactos__buscar", "sistema__llamar"), seen)
        assertEquals("+34600111222", brain.got[0][0].json.getJSONArray("contactos").getJSONObject(0).getString("numero"))
    }

    @Test fun `una herramienta que no existe o que falla vuelve como error al modelo`() = runBlocking {
        val brain = FakeBrain(
            "m",
            mutableListOf(
                Reply("", listOf(call("inventada__cosa"), call("sistema__alarma", "hora" to "7"))),
                Reply("No he podido.", emptyList()),
            ),
        )
        val out = agent.run(brain, "s", catalog, emptyList(), "x")
        assertEquals("No he podido.", out.text)
        assertTrue(brain.got[0][0].json.getString("error").contains("inventada__cosa"))
        assertEquals("no hay reloj", brain.got[0][1].json.getString("error"))
    }

    @Test fun `si no para de pedir herramientas se corta`() = runBlocking {
        val loop = MutableList(20) { Reply("", listOf(call("musica__control", "accion" to "pausa"))) }
        val out = Agent(Hands { _, _ -> JSONObject().put("ok", true) }, maxSteps = 3).run(FakeBrain("m", loop), "s", catalog, emptyList(), "x")
        assertTrue(out.gaveUp)
        assertEquals(3, out.steps)
        assertTrue(out.text.isNotBlank())
    }
}

class MindTest {
    private val catalog = Catalog.from(APPS)
    private val agent = Agent(Hands { _, _ -> JSONObject().put("ok", true) })
    private fun acts() = mutableListOf(Reply("", listOf(call("sistema__llamar", "numero" to "1"))), Reply("Hecho.", emptyList()))

    @Test fun `lo sencillo lo hace el movil con sus pocas herramientas`() = runBlocking {
        val local = FakeBrain("nano", acts())
        val cloud = FakeBrain("claude", mutableListOf())
        val out = Mind(agent, local, cloud).answer("s", catalog, emptyList(), "llama a Camino", localReady = true, cloudReady = true)
        assertEquals("nano", out.brain)
        assertFalse("tiempo__pleamar" in local.tools)
        assertTrue(cloud.said.isEmpty())
    }

    @Test fun `si el movil no hace nada se le pasa a la nube con todo el catalogo`() = runBlocking {
        val local = FakeBrain("nano", mutableListOf(Reply("No sé.", emptyList())))
        val cloud = FakeBrain("claude", acts())
        val out = Mind(agent, local, cloud).answer("s", catalog, emptyList(), "llama a Camino", localReady = true, cloudReady = true)
        assertEquals("claude", out.brain)
        assertEquals("Hecho.", out.text)
        assertTrue("tiempo__pleamar" in cloud.tools)
    }

    @Test fun `si el movil falla tambien se pasa a la nube`() = runBlocking {
        val out = Mind(agent, FakeBrain("nano", mutableListOf(), fail = true), FakeBrain("claude", acts()))
            .answer("s", catalog, emptyList(), "llama a Camino", localReady = true, cloudReady = true)
        assertEquals("claude", out.brain)
    }

    @Test fun `sin red lo intenta el movil aunque no sea sencillo`() = runBlocking {
        val local = FakeBrain("nano", mutableListOf(Reply("Sin conexión no puedo resumir.", emptyList())))
        val out = Mind(agent, local, FakeBrain("claude", mutableListOf(), fail = true))
            .answer("s", catalog, emptyList(), "resume mis mensajes", localReady = true, cloudReady = true)
        assertEquals("nano", out.brain)
        assertEquals("Sin conexión no puedo resumir.", out.text)
    }

    @Test fun `la nube caida y sin modelo en el movil se dice`() = runBlocking {
        val out = Mind(agent, null, FakeBrain("claude", mutableListOf(), fail = true))
            .answer("s", catalog, emptyList(), "hola", localReady = true, cloudReady = true)
        assertTrue(out.text.contains("sin red"))
    }

    @Test fun `sin ningun modelo listo lo explica`() = runBlocking {
        val out = Mind(agent, null, null).answer("s", catalog, emptyList(), "hola", localReady = true, cloudReady = true)
        assertEquals(Mind.NOT_READY, out.text)
    }
}

class ClaudeTest {
    private val catalog = Catalog.from(APPS)
    private val sent = ArrayList<JSONObject>()
    private fun wire(vararg answers: String): Wire {
        val queue = answers.toMutableList()
        return Wire { body -> sent += JSONObject(body); queue.removeAt(0) }
    }

    private val toolUse = """{"type":"message","role":"assistant","stop_reason":"tool_use","content":[
        {"type":"text","text":"Voy."},
        {"type":"tool_use","id":"toolu_1","name":"sistema__llamar","input":{"numero":"+34600111222"}}]}"""
    private val final = """{"type":"message","role":"assistant","stop_reason":"end_turn","content":[{"type":"text","text":"Llamando."}]}"""

    @Test fun `la peticion lleva modelo, instrucciones y herramientas con cache, y el pasado`() = runBlocking {
        val session = Claude(wire(final), "claude-haiku-5-5").open("Eres HAL", catalog, listOf(Turn("hola", "Hola."), Turn("", "se ignora")))
        val reply = session.say("llama a Camino")
        assertEquals(Reply("Llamando.", emptyList()), reply)
        val body = sent.single()
        assertEquals("claude-haiku-5-5", body.getString("model"))
        assertTrue(body.getInt("max_tokens") > 0)
        val system = body.getJSONArray("system").getJSONObject(0)
        assertEquals("Eres HAL", system.getString("text"))
        assertEquals("ephemeral", system.getJSONObject("cache_control").getString("type"))
        val tools = body.getJSONArray("tools")
        assertEquals(5, tools.length())
        assertNotNull(tools.getJSONObject(4).optJSONObject("cache_control"))
        assertNull(tools.getJSONObject(0).optJSONObject("cache_control"))
        val messages = body.getJSONArray("messages")
        assertEquals(listOf("user", "assistant", "user"), (0 until messages.length()).map { messages.getJSONObject(it).getString("role") })
        assertEquals("llama a Camino", messages.getJSONObject(2).getString("content"))
    }

    @Test fun `una herramienta pedida se devuelve con su id y el resultado limpio`() = runBlocking {
        val session = Claude(wire(toolUse, final), "m").open("s", catalog, emptyList())
        val first = session.say("llama a Camino")
        assertEquals("Voy.", first.text)
        assertEquals("sistema__llamar", first.calls.single().name)
        assertEquals("+34600111222", first.calls.single().args.getString("numero"))

        val reply = session.results(
            listOf(
                Result(first.calls.single(), JSONObject().put("ok", true).put("sms", "Tu código de verificación es 482913")),
                Result(Call("toolu_2", "x", JSONObject()), JSONObject().put("error", "no se pudo")),
            ),
        )
        assertEquals("Llamando.", reply.text)
        val messages = sent[1].getJSONArray("messages")
        assertEquals(3, messages.length())
        // Lo que contestó el modelo vuelve tal cual, con su bloque tool_use.
        assertEquals("tool_use", messages.getJSONObject(1).getJSONArray("content").getJSONObject(1).getString("type"))
        val results = messages.getJSONObject(2).getJSONArray("content")
        assertEquals("tool_result", results.getJSONObject(0).getString("type"))
        assertEquals("toolu_1", results.getJSONObject(0).getString("tool_use_id"))
        assertFalse(results.getJSONObject(0).getString("content").contains("482913"))
        assertFalse(results.getJSONObject(0).has("is_error"))
        assertTrue(results.getJSONObject(1).getBoolean("is_error"))
    }

    @Test fun `un error de la API se lanza con su mensaje`() {
        val session = runBlocking { Claude(wire("""{"type":"error","error":{"type":"authentication_error","message":"invalid x-api-key"}}"""), "m").open("s", catalog, emptyList()) }
        val error = runCatching { runBlocking { session.say("hola") } }.exceptionOrNull()
        assertEquals("invalid x-api-key", error?.message)
    }

    @Test fun `sin herramientas no se manda la lista`() = runBlocking {
        Claude(wire(final), "m").open("s", Catalog(emptyList()), emptyList()).say("hola")
        assertFalse(sent.single().has("tools"))
    }
}

class PromptTest {
    @Test fun `la hora va con la frase y no en las instrucciones`() {
        assertEquals("[martes 29-dic-2026, 08:40] hola", Prompt.withNow("hola", "martes 29-dic-2026, 08:40"))
        assertFalse(Regex("\\d{4}").containsMatchIn(Prompt.SYSTEM))
    }
}
